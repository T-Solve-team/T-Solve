#!/bin/sh
# Builds Grafana's role_attribute_path from GRAFANA_ADMIN_EMAILS and PLATFORM_OPERATOR_EMAILS, then runs the command
# (platform AC-016.10, AC-016.11, AC-016.18). Usage: sh grafana-oauth.sh <command...>. A verified email of the admin
# list is GrafanaAdmin, else one of the Operator list is Viewer; anyone else gets no role, which role_attribute_strict
# refuses. Items are read like the backend's OperatorAllowList (trimmed, empty ones dropped, any case: Keycloak gives
# the email claim in lower case). An item that is not a plain email is left out with a warning, so nothing in a list can
# change the expression.

set -f # an item such as * stays as written

# emails NAME VALUE: the list's addresses, quoted for the expression; call it as $(...), which keeps IFS local
emails() {
  list=
  IFS=,
  for item in $2; do
    item=${item#"${item%%[![:space:]]*}"}
    item=${item%"${item##*[![:space:]]}"}
    [ -n "$item" ] || continue
    email=$(printf '%s' "$item" | tr 'A-Z' 'a-z')
    case $email in
      *[!a-z0-9._%+@-]* | *@*@* | @* | *@) ;;
      *@*)
        list="$list${list:+,}'$email'"
        continue
        ;;
    esac
    printf "warning: %s: '%s' is not an email address and is ignored\n" "$1" "$item" >&2
  done
  printf '%s' "$list"
}
admins=$(emails GRAFANA_ADMIN_EMAILS "${GRAFANA_ADMIN_EMAILS-}")
operators=$(emails PLATFORM_OPERATOR_EMAILS "${PLATFORM_OPERATOR_EMAILS-}")

# the admin list first: an email in both is GrafanaAdmin. An empty list adds nothing: `[]` is not an empty list in
# JMESPath
verified='email_verified == `true`'
path=
[ -z "$admins" ] || path="$verified && contains([$admins], email) && 'GrafanaAdmin'"
[ -z "$operators" ] || path="$path${path:+ || }$verified && contains([$operators], email) && 'Viewer'"
[ -n "$path" ] || path='`false`' # nobody
export GF_AUTH_GENERIC_OAUTH_ROLE_ATTRIBUTE_PATH="$path"
exec "$@"
