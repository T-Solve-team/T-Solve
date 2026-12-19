#!/bin/sh
# Builds Grafana's role_attribute_path from PLATFORM_OPERATOR_EMAILS, then runs the command (platform AC-016.10,
# AC-016.11). Usage: sh grafana-oauth.sh <command...>. A listed, verified email is Viewer; anyone else gets no role,
# which role_attribute_strict refuses. Items are read like the backend's OperatorAllowList (trimmed, empty ones
# dropped, any case: Keycloak gives the email claim in lower case). An item that is not a plain email is left out with a
# warning, so nothing in the list can change the expression.

set -f # an item such as * stays as written
list=
IFS=,
for item in ${PLATFORM_OPERATOR_EMAILS-}; do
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
  printf "warning: PLATFORM_OPERATOR_EMAILS: '%s' is not an email address and is ignored\n" "$item" >&2
done

if [ -n "$list" ]; then
  GF_AUTH_GENERIC_OAUTH_ROLE_ATTRIBUTE_PATH="email_verified == \`true\` && contains([$list], email) && 'Viewer'"
else
  # nobody: `[]` is not an empty list in JMESPath
  GF_AUTH_GENERIC_OAUTH_ROLE_ATTRIBUTE_PATH='`false`'
fi
export GF_AUTH_GENERIC_OAUTH_ROLE_ATTRIBUTE_PATH
exec "$@"
