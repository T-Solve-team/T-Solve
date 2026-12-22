# T-Solve - Ticket Solution Repository Application

Knowledge layer that sits next to a ticket tracker (Jira, ...): it imports **resolved tickets**, turns valuable resolutions into
**reviewed solutions**, and lets handlers **search and reuse** them. T-Solve owns the *solution* lifecycle; the source tracker owns the *ticket* lifecycle.

```
Resolved Ticket -> Knowledge Candidate -> Review -> Published Solution -> Search / Reuse -> Feedback
```

## Repository layout

```
t-solve/
├── backend/               Spring Boot 3 (Java 21, Maven) - modular monolith; conventions in backend/AGENTS.md
│   └── src/main/java/vn/tsolve/
│       ├── ticket/        ticket imports and previews
│       ├── identity/      sign-in and roles
│       ├── workspace/     workspace settings and departments
│       ├── search/        keyword and semantic search
│       ├── analytics/     dashboard, reuse metrics, audit
│       └── common/        config, error handling
│   └── src/main/resources/db/changelog/   Liquibase changelog (schema owner): master XML + SQL changesets
├── frontend/              React 19 + TypeScript + Vite + Ant Design 6 (see frontend/README.md)
├── jira-app/              T-Solve Jira App on Atlassian Forge, UI Kit (see jira-app/AGENTS.md)
├── docs/bug-log.md        every bug found, its fix and its test (source of the test report's defect list)
├── infra/                 server compose files, main Caddyfile, monitoring, runbook
├── .github/               CI/CD workflows, CODEOWNERS, PR template, Dependabot
├── docker-compose.yml     local dev services: PostgreSQL 16 + pgvector, Redis, Garage, Keycloak and others
├── .editorconfig          editor defaults (LF, UTF-8, indentation)
└── .env.example           names of the backend settings (copy to .env and fill in)
```

Backend conventions (layered, one folder per module, MapStruct, Liquibase, env-only config):
[`backend/AGENTS.md`](backend/AGENTS.md) — the team's rules, read by people and every AI tool, like
[`frontend/AGENTS.md`](frontend/AGENTS.md) for the frontend. Bugs are logged in [`docs/bug-log.md`](docs/bug-log.md).

The repo includes ADRs in `docs/adr/` and baseline documents, designs and reports in `harnessclaude/artifacts/`.

## Prerequisites

New to T-Solve? Follow the [Windows developer checklist](docs/runbooks/onboard-developer.md).

JDK 21, Maven 3.9+, Node 24 LTS (24.15.0 or later in that series), Docker Desktop.

## Git hooks (one-time setup)

Local hooks check staged changes and commit messages. GitHub checks the PR title and scans the PR's commits.

```bash
# In Git Bash at the repo root, once after cloning
winget install --id Gitleaks.Gitleaks   # secret scanner; open a new terminal afterwards
npm ci                                  # installs husky, lint-staged, commitlint and turns the hooks on
cd frontend && npm ci                   # the hook uses the frontend's own Prettier and ESLint
```

| Hook | What it does |
|---|---|
| pre-commit | gitleaks scans the staged changes for secrets; ESLint `--fix` and Prettier fix the staged `frontend/` files (generated API code is skipped) and add the fixes to the commit |
| commit-msg | the message must be `type(scope): summary (KAN-123)`, e.g. `feat(review): add the reject popup (KAN-42)` |

If a hook stops your commit, read the message, fix the cause and commit again.
Team rules prohibit skipping hooks. See `commitlint.config.mjs`, `lint-staged.config.mjs` and `.husky/`.

On GitHub, the **PR checks** workflow re-checks the PR title (it becomes the commit on `main`) and scans every
commit of the PR for secrets. A gitleaks false alarm: add its `Fingerprint:` line to `.gitleaksignore`.
The **CI** workflow runs `frontend` (format, lint, typecheck, tests, `generate:api` diff, build) when `frontend/`
changed and `backend` (`mvn -B verify`: unit tests, Testcontainers integration tests, Spotless) when `backend/`
changed. A job skipped this way reports success, so all of them can be required checks.

## Run locally

```bash
# 0. In Git Bash, copy the template once. Fill in the backend and Compose settings before starting services.
#    Keep COMPOSE_FILE and COMPOSE_PATH_SEPARATOR. Leave REGISTRY_DB_URL empty for the seeded dev workspaces.
cp .env.example .env
#    Also required, even to start db alone (docker compose reads the whole file): the six Garage / file storage values.
#    Run each command once and paste its output into .env:
openssl rand -hex 32                # GARAGE_RPC_SECRET
openssl rand -hex 32                # GARAGE_ADMIN_TOKEN
openssl rand -hex 32                # GARAGE_METRICS_TOKEN
echo "GK$(openssl rand -hex 12)"    # FILE_STORAGE_ACCESS_KEY
openssl rand -hex 32                # FILE_STORAGE_SECRET_KEY
#    FILE_STORAGE_BUCKET is a name you pick, e.g. tsolve-files

# 1. Start the local services. Wait for Keycloak to become healthy.
docker compose up -d db db-init redis garage garage-init keycloak fake-google
docker compose ps -a

# 2. backend  (health: /actuator/health on SERVER_PORT; Liquibase applies the changelog on start)
cd backend
SPRING_PROFILES_ACTIVE=dev mvn spring-boot:run

# 3. In a new Git Bash terminal at the repo root, set VITE_API_MOCKING=false in frontend/.env.local.
cd frontend
npm ci
npm run dev
```

See `infra/README.md` under "Local development (data plane)" for variables and loopback ports.
That section also explains the one-time reset for local volumes from before KAN-249 or KAN-255.

The frontend also runs without the backend (mock mode); see `frontend/README.md`.

With `REGISTRY_DB_URL` set, the backend resolves the workspace from `Host` and requires `TSOLVE_SITE_ORIGIN_TEMPLATE`.
Workspaces without a Registry row, such as the seeded `acme` and `beta`, return 404 `MSG151`.

Sign-in uses Keycloak and Redis. Set `REDIS_PASSWORD` and `KEYCLOAK_DB_PASSWORD` in `.env`.
Compose requires `KEYCLOAK_WEB_CLIENT_SECRET`, `KEYCLOAK_CONSOLE_CLIENT_SECRET`, `KEYCLOAK_ADMIN_CLIENT_SECRET` and `GRAFANA_OIDC_CLIENT_SECRET`.
Set `TSOLVE_LOGIN_ORIGIN` to `http://localhost:8180` locally.
The backend also requires `TSOLVE_ADMIN_ORIGIN` and `PLATFORM_OPERATOR_EMAILS`.
It checks both `tsolve` and `tsolve-ops` at startup. A missing realm or wrong issuer stops startup.
An unreachable Keycloak produces a warning.

Start sign-in at `http://acme.localhost:8080/api/v1/auth/sign-in?returnTo=/api/v1/me` and choose Alice on fake Google.
Then open `http://acme.localhost:5173/` in the same browser.

## AI context (Claude Code)

`/tsolve-context [topic]` loads the requirements and design (SRS, reports, plan) into Claude Code, e.g.
`/tsolve-context UC-30`. It converts your local copy of the Google Drive docs folder to Markdown in `<docs>/_context/`
(`scripts/build_context.py`) and reads the project summary in `.claude/tsolve-project.md`. One-time setup:

```bash
pip install "markitdown[docx,pdf,xlsx]"
```

Then create `.claude/settings.local.json` (git-ignored) with the path of your docs folder and restart Claude Code:

```json
{
  "env": { "TSOLVE_DOCS": "C:/path/to/SEP490_G89" },
  "permissions": { "additionalDirectories": ["C:/path/to/SEP490_G89"] }
}
```

## AI workflow (HarnessClaude)

AI-assisted work follows **HarnessClaude** (`harnessclaude/`): requirements → spec → design → tasks → code →
independent review. Hooks require an approved spec or an approved quick change for the listed files. Needs [Bun](https://bun.sh).
Read [harnessclaude/README.md](harnessclaude/README.md) before your first session.

## Tests

```bash
(cd backend && mvn verify)          # tests + Spotless format check (mvn spotless:apply fixes formatting)
(cd frontend && npm run format:check && npm run lint && npm run typecheck && npm run test && npm run build)
```

### Local code coverage (not a CI gate)

Coverage is opt-in and does not enforce thresholds:

```bash
(cd backend && mvn verify -Pcoverage)    # needs Docker for integration tests
(cd frontend && npm run test:coverage)
```

Backend HTML: `backend/target/site/jacoco-merged/index.html`; XML:
`backend/target/site/jacoco-merged/jacoco.xml` (merged unit and integration test coverage).
Frontend HTML: `frontend/coverage/index.html`.

### Code quality (SonarQube Cloud)

The **Sonar** workflow analyses every pull request into `main` and every push to `main`. It is advisory: never make it a
required check. Settings: `sonar-project.properties`. Coverage is not uploaded. Until it is set up it skips with a notice.

Set up, once (a GitHub organisation owner):

1. On sonarcloud.io, sign in with GitHub, import the organisation `T-Solve-team` (free for a public repository) and the
   repository `T-Solve`. Compare the organisation and project keys with `sonar-project.properties`.
2. In the project, Administration, Analysis Method: turn off Automatic Analysis (it cannot run beside the workflow).
3. Under your account, Security: create a token. Then run `gh secret set SONAR_TOKEN --repo T-Solve-team/T-Solve` and paste
   it when asked.

## API examples

| Method | Path | Description |
|---|---|---|
| POST | `/api/v1/imports/csv` | Upload a CSV file for preview |
| GET | `/api/v1/tickets`, `/api/v1/tickets/{ticketId}` | List or read tickets |

## Branching and conventions

Trunk-based: `main` is always deployable and protected; every change goes through a short-lived branch and a pull request.

- **Branch:** `<type>/<JIRA-KEY>-<module>-<short-description>`, e.g. `feature/KAN-42-solution-draft-endpoint`.
  Types: `feature/`, `fix/`, `hotfix/`, `chore/`, `test/`.
- **Commit and PR title:** Conventional Commits with the Jira key, e.g. `feat(solution): add draft creation endpoint (KAN-42)`
  (checked by the commit-msg hook and in CI).
- **Merge:** squash and merge after CI is green and a CODEOWNER approves; the branch is deleted after merge.
- Sync your branch with `main` at least daily. Keep PRs under ~400 changed lines.
- Schema changes only through a new Liquibase changeset (`db/changelog/changes/NNN-<slug>.sql`, included in
  `db.changelog-master.xml`); never edit an applied changeset.
- Config files hold only `${VAR}` placeholders, never real values or defaults; values live in `.env` or the server environment.
- Never commit secrets: `.env` files are git-ignored, only `.env.example` files are committed.
- Only `PUBLISHED` solutions appear in default reuse results.

The Jira project key is `KAN` (older commits use the placeholder `TS-0`).
