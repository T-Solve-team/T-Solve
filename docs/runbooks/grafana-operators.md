# Runbook: Operator sign-in to Grafana

For the Platform Operator on staging. `https://grafana.<domain>` signs in with Google through the Keycloak realm
`tsolve-ops` (TOTP included). Only an email that
Keycloak holds as verified gets in: one of `GRAFANA_ADMIN_EMAILS` as Grafana server administrator, else one of
`PLATFORM_OPERATOR_EMAILS` with the role Viewer; every other account is refused.
The dashboard "Tenant load" (`/d/tenant-load?var-workspace=<site name>`) is what the Console's link opens.
The dashboard "Workspace creation log" (`/d/tsolve-provisioning-log?var-ref=<reference id>`) shows the Console's log lines
of one attempt to create a Workspace, oldest first, for as long as Loki keeps them (15 days). Without the address, open it
under Dashboards and type the whole reference id in "Reference id".

Run the commands on the VPS in `/srv/tsolve/src`. Never paste a secret into a ticket or a chat.

```bash
dc() { docker compose -f infra/compose.staging.yml --env-file "${TSOLVE_ENV_FILE:-/srv/tsolve/staging/.env}" "$@"; }
mon() { dc -f infra/compose.monitoring.yml "$@"; }
```

## Add or remove an Operator

1. Edit `PLATFORM_OPERATOR_EMAILS` (comma-separated) in `/srv/tsolve/staging/.env`. The Console reads the same list.
2. Recreate all readers (`restart` does not read `.env` again). `console` serves `admin.` and reads the list only at
   start-up:

   ```bash
   dc up -d --no-deps --force-recreate --wait backend console
   mon up -d --no-deps --force-recreate --wait grafana
   ```

3. When you removed someone: their open Grafana session stays valid for up to 1 day after they signed in. To remove
   them immediately, sign in as the Grafana admin (break-glass, below) and delete the user under Administration >
   Users and access > Users.

An entry that is not a plain email address is ignored; `mon logs grafana | grep PLATFORM_OPERATOR_EMAILS` names it.

## Add or remove a Grafana server administrator

`GRAFANA_ADMIN_EMAILS` counts in Grafana only: it gives no access to the Platform Console, and its emails need not be in
`PLATFORM_OPERATOR_EMAILS`. Sign-in settings cannot be changed on Grafana's screen, by a server administrator either.

1. Edit `GRAFANA_ADMIN_EMAILS` (comma-separated; add the line if it is not there) in `/srv/tsolve/staging/.env`.
2. Recreate Grafana:

   ```bash
   mon up -d --no-deps --force-recreate --wait grafana
   ```

3. It takes effect at that person's next sign-in: an added email sees Administration (server administration); a removed
   one is Viewer if it is an Operator, else refused. An open session lasts up to 1 day, so to remove someone immediately
   delete the user as in step 3 above. After a rollback, a former administrator who is still an Operator keeps server
   administration until their next sign-in: empty `GRAFANA_ADMIN_EMAILS`, recreate Grafana and let them sign in first, or
   delete the user.

`mon logs grafana | grep GRAFANA_ADMIN_EMAILS` names the ignored entries.

## Do not publish a dashboard

**Never use "Share externally" (public dashboard) on any dashboard.** Its link is readable by anyone who has it, without
signing in. Public dashboards are turned on only so that dashboard pages open without a "Not found" popup (BUG-831); the
list under Dashboards > Shared dashboards must stay empty. If a link is there, revoke it.

## Break-glass: the Grafana admin

For when `tsolve-ops` sign-in is down, or to manage Grafana users. It brings the username and password form back:

```bash
GRAFANA_DISABLE_LOGIN_FORM=false mon up -d --no-deps --force-recreate --wait grafana
```

Open `https://grafana.<domain>`, then sign in with `GRAFANA_ADMIN_USER` and
`GRAFANA_ADMIN_PASSWORD`. The password is read on Grafana's first start only; if the `.env` one is refused, set a new one:
`mon exec grafana grafana cli admin reset-admin-password --password-from-stdin` (type it, then Enter).

**Turn the form off again** as soon as you are done:

```bash
mon up -d --no-deps --force-recreate --wait grafana
```

## The Keycloak client `grafana`

The realm import runs once and then skips an existing realm, so a realm created before the client was added to
`infra/keycloak/staging/realm-tsolve-ops.json` does not have it. **Never delete the realm**: every Operator would have to
set up TOTP again.

Check it (replace `<domain>`; 302 or 303 to `.../broker/google-operators/login` = present, 400 = missing or wrong
redirect URI):

```bash
curl -s -o /dev/null -w '%{http_code} %{redirect_url}\n' "https://login.<domain>/realms/tsolve-ops/protocol/openid-connect/auth?client_id=grafana&response_type=code&scope=openid%20email&redirect_uri=https%3A%2F%2Fgrafana.<domain>%2Flogin%2Fgeneric_oauth&code_challenge=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA&code_challenge_method=S256"
```

Open the Admin Console through the SSH tunnel (`infra/README.md` section 9) and choose the realm `tsolve-ops`.

- **Missing:** Clients > Import client. Paste the `"clientId": "grafana"` object of
  `infra/keycloak/staging/realm-tsolve-ops.json`, with `${TSOLVE_DOMAIN}` replaced by the domain and
  `${GRAFANA_OIDC_CLIENT_SECRET}` by the value of that name in `.env`. Save.
- **Present:** Clients > `grafana` > Credentials > Regenerate (the old value may be the literal placeholder, which is
  public in git).

Then, in both cases: Clients > `grafana` > Credentials must show the same value as `GRAFANA_OIDC_CLIENT_SECRET` in
`.env`. If it differs, copy Keycloak's value into `.env` and recreate Grafana (the second command of "Add or remove an
Operator", once the monitoring stack of this version is running).
