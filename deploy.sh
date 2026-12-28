#!/bin/bash

# Colors for output
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
RED='\033[0;31m'
NC='\033[0m' # No Color

echo -e "${GREEN}Starting deployment...${NC}"

# Check if .env exists
if [ ! -f .env ]; then
    echo -e "${RED}Error: .env file not found!${NC}"
    exit 1
fi

APP=myapp-spring
IMAGE=tallyo-backend-app  # as in docker-compose.yml
STAND_IN=myapp-spring-next
NETWORK=app-network

address() {
    docker inspect -f "{{with index .NetworkSettings.Networks \"$NETWORK\"}}{{.IPAddress}}{{end}}" "$1" 2>/dev/null
}

# Asks the container itself, by its address: during a deploy two containers answer to the app's name. Through the
# Postgres container, because the app's image has no wget or curl.
healthy() {
    local ip
    ip=$(address "$1")
    [ -n "$ip" ] && docker exec myapp-postgres wget -q -T 5 -O - "http://$ip:8080/actuator/health" 2>/dev/null | grep -q '"UP"'
}

# wait_healthy CONTAINER [TRIES], 2 seconds apart. A start usually takes about 10 seconds.
wait_healthy() {
    local try restarts
    restarts=$(docker inspect -f '{{.RestartCount}}' "$1" 2>/dev/null)
    for try in $(seq 1 "${2:-60}"); do
        healthy "$1" && return 0
        # A container that crashed or restarts in a loop won't get better by waiting
        [ "$(docker inspect -f '{{.State.Status}} {{.RestartCount}}' "$1" 2>/dev/null)" = "running $restarts" ] || return 1
        sleep 2
    done
    return 1
}

# nginx remembers container addresses for up to 30 seconds. A reload makes it look them up again, without dropping
# requests. The pause is for its old workers, which still know only the old address.
refresh_nginx() {
    if docker exec myapp-nginx nginx -s reload >/dev/null 2>&1; then
        sleep 2
    elif [ -n "$(docker ps -q -f name=^myapp-nginx$)" ]; then
        echo "nginx did not reload (see nginx -t); waiting until it forgets the old address"
        sleep 35
    fi
}

# Stops a container while the other one answers. Until its address is gone, nginx gets a quick refusal and asks the other
# one. After that a request to it would hang, so nginx is reloaded the moment Docker's DNS drops the address.
retire() {
    local ip watcher
    ip=$(address "$1")
    docker exec myapp-nginx sh -c "for i in \$(seq 1 600); do
        nslookup $APP 127.0.0.11 2>/dev/null | grep -q ' $ip\$' || break
        sleep 0.05
    done; nginx -s reload" >/dev/null 2>&1 &
    watcher=$!
    docker stop "$1" >/dev/null
    wait "$watcher"
    docker rm "$1" >/dev/null
}

# What answers requests now: the app, the stand-in of a deploy that failed halfway, or nothing
serving=
if [ "$(docker inspect -f '{{.State.Status}}' "$APP" 2>/dev/null)" = running ] && wait_healthy "$APP" 5; then
    serving=$APP
    # The build moves the image's name to the new version. The second name keeps the old image.
    docker tag "$(docker inspect -f '{{.Image}}' "$APP")" "$IMAGE:previous"
elif healthy "$STAND_IN"; then
    serving=$STAND_IN
fi

# Undoes a deploy that stops before the new version took over. Besides the image's name, the old version gets its jar in
# target/ back: a later `docker compose up` or image rebuild on the server would otherwise start the failed version.
keep_old() {
    [ "$serving" = "$STAND_IN" ] && return
    docker rm -f "$STAND_IN" >/dev/null 2>&1
    rm -f target/*.jar
    if [ -n "$serving" ]; then
        docker tag "$IMAGE:previous" "$IMAGE:latest"
        docker cp "$APP:/app/app.jar" target/tallyo-backend.jar
    fi
}

# Maven build
echo -e "${YELLOW}Building with Maven...${NC}"
./mvnw clean package

# Check if build was successful
if [ $? -ne 0 ]; then
    mkdir -p target
    keep_old
    echo -e "${RED}Maven build failed! The running app was left as is.${NC}"
    exit 1
fi

echo -e "${GREEN}Maven build successful!${NC}"

# Apply new database migrations (db/migrations) while the current app is still up, so a
# failure leaves it running. Already-applied ones are skipped.
echo -e "${YELLOW}Running database migrations...${NC}"
docker compose run --rm migrate

if [ $? -ne 0 ]; then
    keep_old
    echo -e "${RED}Database migration failed! The running app was left as is.${NC}"
    exit 1
fi

# From here on the running app keeps serving until the new one answers:
#   1. a stand-in (app-next in docker-compose.yml) starts from the new image, without the background jobs
#   2. once it is healthy, it joins the app under the name nginx uses
#   3. the app is replaced, while the stand-in answers
#   4. once the app is healthy, the stand-in goes
# If the new version doesn't start, the deploy stops at 1 with the running app untouched. If only 3 fails, the stand-in keeps
# answering, and the next deploy starts at 3.
echo -e "${YELLOW}Building the app image...${NC}"
if ! docker compose build app; then
    keep_old
    echo -e "${RED}Image build failed! The running app was left as is.${NC}"
    exit 1
fi

if [ "$serving" != "$STAND_IN" ]; then
    echo -e "${YELLOW}Starting the new version beside the running app...${NC}"
    docker rm -f "$STAND_IN" >/dev/null 2>&1
    if ! docker compose up -d --no-deps app-next || ! wait_healthy "$STAND_IN"; then
        docker logs --tail=80 "$STAND_IN"
        keep_old
        echo -e "${RED}The new version did not start (its log is above). The running app was left as is.${NC}"
        exit 1
    fi

    # Only now does it get the app's name, so nginx never sends requests to an app that isn't ready
    docker network disconnect "$NETWORK" "$STAND_IN"
    if ! docker network connect --alias "$APP" "$NETWORK" "$STAND_IN" || ! wait_healthy "$STAND_IN"; then
        keep_old
        refresh_nginx
        echo -e "${RED}The new version lost its network. The running app was left as is.${NC}"
        exit 1
    fi
    refresh_nginx
fi

echo -e "${YELLOW}Replacing the app...${NC}"
if [ "$serving" = "$APP" ]; then
    retire "$APP"
else
    docker rm -f "$APP" >/dev/null 2>&1
fi
docker compose up -d --no-deps app
if ! wait_healthy "$APP"; then
    docker logs --tail=80 "$APP"
    echo -e "${RED}The app did not start (its log is above). $STAND_IN is still answering requests, but scores,${NC}"
    echo -e "${RED}standings and dates stand still until the app runs again. The next deploy keeps it until then.${NC}"
    exit 1
fi

refresh_nginx
retire "$STAND_IN"

# The other services, if their settings changed
docker compose up -d
if [ $? -ne 0 ]; then
    echo -e "${RED}The app runs, but another container failed to start!${NC}"
    exit 1
fi

# Show container status
echo -e "${GREEN}The new version is running.${NC}"
docker compose ps

# Show recent logs
echo -e "${YELLOW}Recent logs:${NC}"
docker compose logs --tail=50
