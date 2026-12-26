# Review instructions

Failure in this repo means wrong or stuck scores, lost game stats, a broken deploy, or an API change the frontend doesn't know about. That's always Important.

- Any change to an endpoint's params or response shape updates `openapi.yaml` in the same PR.
- Saving a game without its summary orphan-deletes its stats. Check any change to what `GameWriter`, `LiveGameService`, `ScheduleRefreshService` and `GameRepairService` save or skip.
- The `/mcp/**` token chain and the `x-api-key` chain must not overlap, and CORS stays locked to `https://tallyo.us`.
- Schema changes Hibernate won't make need a new Liquibase file that is guarded with `IF EXISTS`, works with the previous app version, and doesn't edit a deployed file.
- Per-league logic comes from `League` flags, and code that lists leagues uses `League.active()`.
- The repo is public: no production logs, hostnames beyond *.tallyo.us, or secrets in code, tests or PR text.
- A claim about behavior needs a file and a line as evidence.
- If a bug is part of a pattern, say so, so every case gets fixed.
- Skip lockfiles, generated code, and anything `scripts/check.sh` or CI already checks.
- Style and naming are a Nit. Report five of those at most.
