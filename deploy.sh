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

# Maven build
echo -e "${YELLOW}Building with Maven...${NC}"
./mvnw clean package

# Check if build was successful
if [ $? -ne 0 ]; then
    echo -e "${RED}Maven build failed!${NC}"
    exit 1
fi

echo -e "${GREEN}Maven build successful!${NC}"

# Apply new database migrations (db/migrations) while the current app is still up, so a
# failure leaves it running. Already-applied ones are skipped.
echo -e "${YELLOW}Running database migrations...${NC}"
docker compose run --rm migrate

if [ $? -ne 0 ]; then
    echo -e "${RED}Database migration failed! The running app was left as is.${NC}"
    exit 1
fi

# From here on the running app keeps serving until the new one answers:
#   1. a stand-in (app-next in docker-compose.yml) starts from the new image, without the background jobs
#   2. once it is healthy, it joins the app under the name nginx uses
#   3. the app is replaced, while the stand-in answers
#   4. once the app is healthy, the stand-in goes
# If the new version doesn't start, the deploy stops at 1 with the running app untouched.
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

wait_healthy() {
    local tries
    for tries in $(seq 1 60); do  # 2 minutes; it usually takes about 10 seconds
        healthy "$1" && return 0
        # A container that crashed or restarts in a loop won't get better by waiting
        [ "$(docker inspect -f '{{.State.Status}} {{.RestartCount}}' "$1" 2>/dev/null)" = "running 0" ] || return 1
        sleep 2
    done
    return 1
}

# nginx remembers container addresses for up to 30 seconds. A reload makes it look them up again, without dropping
# requests. The pause is for its old workers, which still know only the old address.
refresh_nginx() {
    docker exec myapp-nginx nginx -s reload >/dev/null 2>&1 || echo "nginx was not reloaded (it isn't running here)"
    sleep 2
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

# The build moves the image's name to the new version. Give it back when the deploy stops, or the next
# `docker compose up` would replace the running app with the version that didn't start. The second name also keeps
# Docker from deleting the old image.
running=
if docker tag "$(docker inspect -f '{{.Image}}' "$APP" 2>/dev/null)" "$IMAGE:previous" 2>/dev/null; then
    running=yes
fi
keep_old() {
    docker rm -f "$STAND_IN" >/dev/null 2>&1
    [ -n "$running" ] && docker tag "$IMAGE:previous" "$IMAGE:latest"
}

echo -e "${YELLOW}Building the app image...${NC}"
if ! docker compose build app; then
    keep_old
    echo -e "${RED}Image build failed! The running app was left as is.${NC}"
    exit 1
fi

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

echo -e "${YELLOW}Replacing the app...${NC}"
[ -n "$running" ] && retire "$APP"
docker compose up -d --no-deps app
if ! wait_healthy "$APP"; then
    docker logs --tail=80 "$APP"
    echo -e "${RED}The app did not start (its log is above). $STAND_IN is still answering requests, but nothing updates${NC}"
    echo -e "${RED}the scores until the app runs again.${NC}"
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
