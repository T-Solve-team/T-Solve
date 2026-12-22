# Set up T-Solve on Windows

Use PowerShell for step 1 and Git Bash for the remaining shell commands.
Start each new terminal in the repository root after cloning.
This setup uses the `dev` profile, one local database for both demo workspaces and fake Google.

## Install and clone

1. [ ] Install Git with Git Bash, OpenSSL, curl, JDK 21, Maven 3.9+ and Docker Desktop with Compose.
   Install Node 24 LTS with npm. Choose 24.15.0 or later in the 24 series.
   Start Docker Desktop. Install Gitleaks and [Bun](../../harnessclaude/README.md#setup-once-per-machine) in PowerShell.

   ```powershell
   winget install --id Gitleaks.Gitleaks
   powershell -c "irm bun.sh/install.ps1 | iex"
   ```

   **Expect** both installers to finish. Open a new Git Bash terminal.

2. [ ] Check the tools and the running Docker server.

   ```bash
   git --version
   openssl version
   curl --version
   java -version
   mvn -version
   node --version
   npm --version
   docker version
   docker compose version
   gitleaks version
   bun --version
   ```

   **Expect** version output for each tool and both Docker client and server details.
   Maven should report Java 21. The [root](../../package.json) and [frontend](../../frontend/package.json) packages accept `^22.22.2 || >=24.15.0`.
   The build images use [Maven 3.9.9](../../backend/Dockerfile) and [Node 24.21.0](../../frontend/Dockerfile).
   [PR checks](../../.github/workflows/pr-checks.yml) use Gitleaks 8.30.1.

3. [ ] Clone the [repository](../../harnessclaude/manifest.yaml) and enter it.

   ```bash
   git clone https://github.com/T-Solve-team/T-Solve.git
   cd T-Solve
   git status --short --branch
   ```

   **Expect** `main` tracking `origin/main` and no changed files.

4. [ ] Install the [Git hooks](../../README.md#git-hooks-one-time-setup) and frontend tools.

   ```bash
   npm ci
   (cd frontend && npm ci)
   git config --get core.hooksPath
   ```

   **Expect** the root `prepare` script to run Husky. The hooks path should point into `.husky`.
   If pre-commit reports missing Gitleaks, repeat its installation and reopen Git Bash.

## Configure the local services

5. [ ] Copy both templates once. Open the copies in your editor.

   ```bash
   cp .env.example .env
   cp frontend/.env.example frontend/.env.local
   git status --short
   ```

   **Expect** no tracked changes. Never commit either copy or put secrets in `VITE_*` settings.
   Set `VITE_API_MOCKING=false` in `frontend/.env.local` for the [real backend](../../frontend/README.md#run-against-the-real-backend).

6. [ ] Fill the root `.env` using the [local variable table](../../infra/README.md#local-data-plane-variables-env).
   Keep `COMPOSE_FILE` and `COMPOSE_PATH_SEPARATOR` from [the template](../../.env.example).
   They load [compose.host-dev.yml](../../compose.host-dev.yml) and expose local ports on `127.0.0.1`.

   ```bash
   openssl rand -hex 32
   openssl rand -base64 32
   echo "GK$(openssl rand -hex 12)"
   ```

   **Expect** a hex value, a Base64 key and a Garage access key starting with `GK`.
   Run the hex command separately for each password, token and client secret below.
   Paste each result into its own field.

   | Fields | Local settings |
   |---|---|
   | `DB_NAME` | Choose a local application database name. |
   | `DB_MIGRATION_USER`, `DB_USER`, `JOBS_DB_USER`, `REGISTRY_DB_USER` | Choose distinct role names. Reserve `postgres` for the superuser and `keycloak` for Keycloak. |
   | `POSTGRES_PASSWORD`, `DB_MIGRATION_PASSWORD`, `DB_PASSWORD`, `JOBS_DB_PASSWORD`, `REGISTRY_DB_PASSWORD`, `KEYCLOAK_DB_PASSWORD`, `REDIS_PASSWORD` | Use separate hex values. |
   | `KEYCLOAK_WEB_CLIENT_SECRET`, `KEYCLOAK_CONSOLE_CLIENT_SECRET`, `KEYCLOAK_ADMIN_CLIENT_SECRET`, `GRAFANA_OIDC_CLIENT_SECRET` | Use separate hex values before Keycloak imports the realms. |
   | `WORKSPACE_SECRET_KEY` | Use the Base64 result. |
   | `GARAGE_RPC_SECRET`, `GARAGE_ADMIN_TOKEN`, `GARAGE_METRICS_TOKEN`, `FILE_STORAGE_SECRET_KEY` | Use separate hex values. |
   | `FILE_STORAGE_ACCESS_KEY`, `FILE_STORAGE_BUCKET` | Use the `GK` result and choose a private bucket name. |

7. [ ] Finish the host settings in the root `.env`.
   Keep `{slug}` and `{site}` literal.

   ```dotenv
   DB_HOST=localhost
   DB_PORT=5432
   REDIS_HOST=localhost
   REDIS_PORT=6379
   SERVER_PORT=8080
   CORS_ALLOWED_ORIGINS=http://acme.localhost:5173
   TSOLVE_LOGIN_ORIGIN=http://localhost:8180
   TSOLVE_ADMIN_ORIGIN=http://admin.localhost:8080
   TSOLVE_SITE_ORIGIN_TEMPLATE=http://{slug}.localhost:8080
   PLATFORM_OPERATOR_EMAILS=ops@example.test
   FILE_STORAGE_ENDPOINT=http://localhost:3900
   FILE_STORAGE_PUBLIC_URL_PATTERN=http://{site}.localhost
   ```

   Use these four placeholders from [backend test settings](../../backend/src/test/resources/config/application.yml) for this sign-in check.

   ```dotenv
   TSOLVE_JIRA_APP_ID=test-jira-app
   FORGE_JWKS_URI=https://jwks.example.test/keys
   OLLAMA_BASE_URL=http://127.0.0.1:9
   OLLAMA_CHAT_MODEL=test-chat-model
   ```

   These settings do not connect a real Jira app or AI server.
   Leave `REGISTRY_DB_URL` and `JOBS_DB_URL` empty. Keep `TSOLVE_WORKER_ENABLED=false`.

   ```bash
   docker compose config -q
   ```

   **Expect** no errors. Compose checks the entire file even for `db` alone.
   If Compose names a missing variable, fill it and repeat this check.

## Start and sign in

8. [ ] Start the [local services](../../infra/README.md#local-development-data-plane) in terminal A.

   ```bash
   docker compose up -d db db-init redis garage garage-init keycloak fake-google
   docker compose ps -a
   docker compose exec -T redis redis-cli ping
   ```

   **Expect** healthy PostgreSQL 16 with pgvector, Redis 7.4, Garage 2.5.0 and Keycloak 26.4.7.
   The [Compose file](../../docker-compose.yml) defines these images. Both `db-init` and `garage-init` should exit with code 0.
   Fake Google should be running. Redis should reply `PONG`.
   Repeat `docker compose ps -a` until startup finishes.
   If Garage initialization fails, run `docker compose logs garage-init`. Correct the named setting and repeat this step.

9. [ ] Start Spring Boot in terminal B. Leave it running.

   ```bash
   cd backend
   SPRING_PROFILES_ACTIVE=dev mvn spring-boot:run
   ```

   **Expect** Liquibase to apply migrations and the [dev seeder](../../backend/src/main/java/vn/tsolve/identity/dev/DevAccountSeeder.java) to add Alice and Bob.
   If the issuer differs, correct `TSOLVE_LOGIN_ORIGIN` in step 7 and repeat steps 8 and 9.

10. [ ] Check the backend in terminal A.

    ```bash
    curl -fsS http://localhost:8080/actuator/health
    ```

    **Expect** `"status":"UP"`.

11. [ ] Start Vite in terminal C. Leave it running.

    ```bash
    cd frontend
    npm run dev
    ```

    **Expect** Vite on port 5173. Its [proxy](../../frontend/vite.config.ts) forwards `/api` to port 8080 and preserves the workspace host.

12. [ ] In terminal A, check both Keycloak realms before signing in.

    ```bash
    curl -fsS http://localhost:8180/realms/tsolve/.well-known/openid-configuration | grep -o '"issuer":"[^"]*"'
    curl -fsS http://localhost:8180/realms/tsolve-ops/.well-known/openid-configuration | grep -o '"issuer":"[^"]*"'
    ```

    **Expect** each issuer to match `http://localhost:8180/realms/` followed by its realm name.
    In a browser, open [http://acme.localhost:8080/api/v1/auth/sign-in?returnTo=/api/v1/me](http://acme.localhost:8080/api/v1/auth/sign-in?returnTo=/api/v1/me).
    Choose `alice@acme.test` on fake Google. No password is needed.

    **Expect** `GET http://acme.localhost:8080/api/v1/me` to return HTTP 200 with Alice's email and the `ADMIN` role.
    If Keycloak rejects the callback, start again on port 8080. The [local realm](../../infra/keycloak/realm-tsolve.json) registers that port.
    For `404 MSG151`, check that `REGISTRY_DB_URL` is empty for this setup. Restart the backend after changing it.

13. [ ] Check Vite in terminal A. Then open [http://acme.localhost:5173/](http://acme.localhost:5173/) in the same browser.

    ```bash
    curl -s -o /dev/null -w '%{http_code}\n' http://localhost:5173/
    ```

    **Expect** HTTP 200 from Vite and **Workspace Setup** in the browser on a fresh database.
    The [E2E guide](../../e2e/README.md#start-the-stack) covers setup before browser tests.
    If you see the mock role switcher, check `VITE_API_MOCKING=false` and restart Vite.

## Check your work

14. [ ] Run the backend checks in terminal A. Keep Docker Desktop running.

    ```bash
    (cd backend && mvn verify)
    ```

    **Expect** `BUILD SUCCESS` after unit tests, Docker integration tests and Spotless.
    For formatting failures, run `(cd backend && mvn spotless:apply)` and repeat verification.

15. [ ] Run the frontend checks in terminal A.

    ```bash
    (cd frontend && npm run format:check && npm run lint && npm run typecheck && npm run test)
    (cd frontend && npm run generate:api && git diff --exit-code -- src/shared/api/generated &&
      git status --porcelain -- src/shared/api/generated)
    (cd frontend && npm run build)
    ```

    **Expect** passing checks and tests, no generated file changes and a build in `frontend/dist/`.
    If formatting fails, run `(cd frontend && npm run format)` and repeat the checks.
    If the generated client changed, review the [API rules](../../frontend/AGENTS.md) before committing.

## Make your first change

16. [ ] Read the [backend rules](../../backend/AGENTS.md), [frontend rules](../../frontend/AGENTS.md) and [bug log instructions](../bug-log.md#how-to-log-a-bug).

    ```bash
    git status --short --branch
    ```

    **Expect** a clean `main`. Log every bug, even if you leave it open.
    Before fixing a bug, write a failing test named with its ID. Update its row in the fix commit.

17. [ ] Create one [branch per Jira issue](../../README.md#branching-and-conventions). Replace the example branch and issue throughout.
    Use `<type>/KAN-<n>-<module>-<desc>`. The [team rules](../../AGENTS.md) override the HarnessClaude branch name.

    ```bash
    git switch main
    git pull --ff-only origin main
    git switch -c feature/KAN-42-solution-draft-endpoint
    ```

    **Expect** your issue branch to start at the updated `main`.

18. [ ] Before AI-assisted edits, check [HarnessClaude](../../harnessclaude/README.md#the-code-gate).
    Start each session by reading `skill.md`, `manifest.yaml` and `progress.json` in `harnessclaude/`.

    ```bash
    bun harnessclaude/hooks/sdd.ts audit
    ```

    **Expect** `audit: OK`. Read any reported failures. Follow [the manual](../../harnessclaude/skill.md) and never bypass a blocked edit.
    Choose the applicable path below.

    - **Module work.** Replace `MODULE` with the module name. Run `bun harnessclaude/hooks/sdd.ts check MODULE`.
      After human review, run `bun harnessclaude/hooks/sdd.ts approve MODULE`.
      Approval unlocks code only during `planned`, `implementing` or `evaluating`. Spec edits require fresh approval.
    - **Quick change.** Keep all acceptance criteria unchanged. Replace the description and exact paths in this example.
      Run `bun harnessclaude/hooks/sdd.ts quick "Fix a typo" README.md` on its own.
      Human approval opens up to five listed files for 24 hours.

19. [ ] Make the change and repeat the relevant checks in steps 14 and 15.
    Stage only its files. Replace `FILE` with each path.
    For AI-assisted work, review the files, results and proposed message before approving the commit.

    ```bash
    git add -- FILE
    git diff --cached
    git commit
    ```

    Use `type(scope): summary (KAN-<n>)` as the header, like `feat(solution): add draft creation endpoint (KAN-42)`.
    Add the `STORY-…` or `Quick change: …` line in the body. Include a `Co-Authored-By:` trailer for AI help.
    **Expect** Gitleaks, lint-staged and commitlint to pass. Fix any reported failure and retry through the hooks.
    Commit one feature at a time, then its harness files separately.
    After a quick change commit, run `bun harnessclaude/hooks/sdd.ts quick done` to close it.

20. [ ] Push only your current issue branch. Never force-push.

    ```bash
    git push -u origin HEAD
    ```

    Open a GitHub pull request into `main`. Complete the [PR template](../../.github/PULL_REQUEST_TEMPLATE.md).
    Use the commit header format for the title.
    **Expect** title and secret checks plus CI for affected paths.
    Wait for green checks and [owner approval](../../.github/CODEOWNERS) for every changed area before squash merging.
