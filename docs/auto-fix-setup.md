# Auto-fix setup (one time, on the Mac)

The jack-server watchdog files issues labeled `from-server`. The label starts `.github/workflows/claude-fix.yml`.
Claude fixes the bug on GitHub's runners and opens a PR that says "Fixes #N". You merge it, the merge deploys,
and the issue closes. Three setup steps are needed before the first run.

## 1. Install the Claude GitHub App

Open https://github.com/apps/claude, click **Install** (or **Configure**), choose **Only select repositories**,
and pick **tallyo-backend**.

The app is what lets the bot's PRs trigger CI. `/install-github-app` in Claude Code works too, but it also offers
to add its own workflow files; decline those, because `claude-fix.yml` is the only one we need.

## 2. Add the Claude token secret

```bash
claude setup-token
```

Copy the token it prints, then:

```bash
gh secret set CLAUDE_CODE_OAUTH_TOKEN -R jpotter185/tallyo-backend
```

Paste the token when prompted. Or use the web UI: Settings → Secrets and variables → Actions → New repository
secret, with the name `CLAUDE_CODE_OAUTH_TOKEN`.

Runs use your Claude plan's usage. If the token ever leaks, revoke it and run `claude setup-token` again.

## 3. Protect main (the bot must not push to it)

Settings → Rules → Rulesets → **New ruleset** → **New branch ruleset**:

- Name: `protect-main`. Enforcement status: **Active**.
- Bypass list: **Add bypass** → **Repository admin** → Always allow. This lets you push to main directly.
- Target branches: **Add target** → **Include default branch**.
- Rules: check **Restrict deletions**, **Block force pushes** and **Require a pull request before merging** with
  required approvals set to 0. Don't use **Restrict updates**: it blocks PR merges too, so every merge would need
  the bypass box. The bot can open PRs but its tools don't include merging, so nothing lands without you.
- Save.

Then make the protected-paths check required, so a bad auto-fix PR can't be merged by accident. In the same ruleset,
check **Require status checks to pass**, click **Add checks**, and add `auto-fix-paths`. GitHub only offers checks it has
seen, so do this after a PR has been opened with `auto-fix-paths.yml` on main. Other PRs skip that job, which counts as passing.

### What the auto-fix may do

Two lists in `.github/auto-fix/` hold the limits, for fixes and for follow-ups (next section):

- `allowed-tools.txt`: the commands Claude may run. Anything else is denied. `./mvnw` and `psql` can run any code, so
  this keeps Claude on track but isn't a sandbox. The network allowlist in the workflow, the `protect-main` ruleset, the
  protected paths and your review are what limit a bad run.
- `protected-paths.txt`: the files it may not change. `check-protected-paths.sh` enforces it twice, on the pushed branch
  (the run fails and comments on the issue) and on the PR (the `auto-fix-paths` check).

### Changing a fix: comment on its PR

Mention `@claude` in a comment on the auto-fix's PR, in a review comment on a line, or in a review. An eyes reaction shows
that it was picked up (reviews don't get one). Claude then adds commits to the same branch and replies on the PR.

- Requests are your comments that mention `@claude`. In a review, one mention anywhere covers all of its line comments.
  Your other comments are passed on as background. A run does every request that no earlier run has answered.
- Only your account starts it. Anything posted from your account counts, so a Claude session that comments as you with
  `@claude` starts it too. Other people's comments on the PR are ignored and not passed on to Claude.
- It works only on open PRs that the auto-fix opened. The workflow is `claude-fix-followup.yml`.
- If the PR has merge conflicts, use a comment in the conversation: GitHub doesn't run workflows for reviews then.

## 4. First run: issue #4 (varchar overflow)

Re-adding the label starts the workflow:

```bash
gh issue edit 4 -R jpotter185/tallyo-backend --remove-label from-server
gh issue edit 4 -R jpotter185/tallyo-backend --add-label from-server
gh run list -R jpotter185/tallyo-backend --workflow claude-fix.yml
gh run watch -R jpotter185/tallyo-backend    # pick the run
```

Expect a branch `claude/issue-4-<run>` and a PR containing:

- "Fixes #4"
- the root cause, the change and a risk level
- the `./mvnw test` results
- verify output: the app booted against Postgres 15, plus the curl results
- for schema changes, a new Liquibase file in `db/migrations/` (Hibernate's `ddl-auto: update` never widens an
  existing column). Deploys apply it; see `db/README.md`.

CI (Backend OpenAPI Check) should run on the PR, and nothing should land on main until you merge.

If no PR appears, open the run's log in the Actions tab. The step `verify-app.sh` had not run before this,
so check it first. If Claude was unsure of the cause, it comments on the issue instead of opening a PR.

## 5. After you merge #4's PR

Merging deploys and closes #4. The column widening is `db/migrations/001-widen-games-text-columns.sql`, which
`deploy.sh` applies before restarting the app, so there is no manual SQL. To check it ran, on jack-server:

```bash
sudo docker exec myapp-postgres sh -c 'psql -U "$POSTGRES_USER" -d "${POSTGRES_DB:-$POSTGRES_USER}" -c "SELECT id, dateexecuted FROM databasechangelog"'
```

If the error comes back on the next CFB/NFL night, the watchdog files a new issue that links to #4.

## Retrying or stopping

- Retry a run: remove and re-add the `from-server` label.
- Stop a run: Actions tab → the run → Cancel workflow.
- Turn it all off: Actions tab → "Claude fix for server issues" → ⋯ → Disable workflow. The same for "Claude follow-up on
  a fix PR".
