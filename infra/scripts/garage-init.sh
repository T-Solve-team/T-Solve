#!/bin/sh
# Brings Garage to the state T-Solve needs, through its Admin API v2: a node layout, the private bucket
# FILE_STORAGE_BUCKET, and the key FILE_STORAGE_ACCESS_KEY with exactly read and write on that bucket. Run by the
# one-shot `garage-init` service; each step checks first, so a second run changes nothing. Needs sh, curl and awk.
# Never prints a secret: no `set -x`, and a secret reaches curl on stdin or from a file, never as an argument.
set -eu

URL="http://garage:3903"
STEP="settings"
say() { echo "garage-init: $*"; }
fail() {
  echo "garage-init: FAILED at step '$STEP': $*" >&2
  exit 1
}

for name in GARAGE_ADMIN_TOKEN FILE_STORAGE_ACCESS_KEY FILE_STORAGE_SECRET_KEY FILE_STORAGE_BUCKET; do
  eval "value=\${$name:-}"
  [ -n "$value" ] || fail "$name is empty"
done
# These go into URLs and JSON as they are
for name in FILE_STORAGE_ACCESS_KEY FILE_STORAGE_SECRET_KEY FILE_STORAGE_BUCKET; do
  eval "value=\$$name"
  case "$value" in
    *[!A-Za-z0-9._-]*) fail "$name may hold only letters, digits, '.', '_' and '-'" ;;
  esac
done
KEY="$FILE_STORAGE_ACCESS_KEY"
BUCKET="$FILE_STORAGE_BUCKET"

AUTH="$(mktemp)"
trap 'rm -f "$AUTH"' EXIT
printf 'Authorization: Bearer %s\n' "$GARAGE_ADMIN_TOKEN" >"$AUTH"

# JSON on stdin -> one "path<TAB>value" line per scalar, e.g. ".buckets.0.permissions.read<TAB>true" (no jq here).
flatten() {
  awk '
    { text = text $0 " " }
    END {
      while (match(text, /"([^"\\]|\\.)*"|[][{}:,]|[^][{}:, \t\r"]+/)) {
        tok = substr(text, RSTART, RLENGTH)
        text = substr(text, RSTART + RLENGTH)
        if (tok == "{" || tok == "[") {
          depth++
          list[depth] = (tok == "[")
          key[depth] = list[depth] ? 0 : ""
          wantkey = !list[depth]
        } else if (tok == "}" || tok == "]") {
          depth--
          wantkey = 0
        } else if (tok == ":") {
          wantkey = 0
        } else if (tok == ",") {
          if (list[depth]) key[depth]++
          else wantkey = 1
        } else {
          if (substr(tok, 1, 1) == "\"") tok = substr(tok, 2, length(tok) - 2)
          if (wantkey) {
            key[depth] = tok
          } else {
            path = ""
            for (i = 1; i <= depth; i++) path = path "." key[i]
            printf "%s\t%s\n", path, tok
          }
        }
      }
    }'
}

# field <flattened> <path>: the value at that path, or nothing
field() { printf '%s\n' "$1" | awk -F'\t' -v p="$2" '$1 == p { print $2 }'; }

# api <method> <path> [json body]: sets OUT to the flattened answer; anything but 2xx stops the run
api() {
  method="$1"
  path="$2"
  body="${3:-}"
  set -- -sS --max-time 10 --retry 5 --retry-connrefused --retry-delay 1 -X "$method" -H "@$AUTH" -w '\n%{http_code}'
  if [ -n "$body" ]; then set -- "$@" -H 'Content-Type: application/json' --data-binary @-; fi
  res="$(printf '%s' "$body" | curl "$@" "$URL$path")" || fail "$method $path: no answer from Garage"
  status="$(printf '%s\n' "$res" | tail -n 1)"
  OUT="$(printf '%s\n' "$res" | sed '$d' | flatten)"
  case "$status" in
    2??) ;;
    *) fail "$method $path answered $status $(field "$OUT" .code)" ;;
  esac
}

# --- 1. layout: only when this node has no role ------------------------------------------------------------------------
STEP="cluster layout"
api GET '/v2/GetNodeInfo?node=self'
node="$(printf '%s\n' "$OUT" | awk -F'\t' '$1 ~ /^\.success\..*\.nodeId$/ { print $2 }')"
[ -n "$node" ] || fail "Garage did not name its node"
api GET /v2/GetClusterLayout
if ! printf '%s\n' "$OUT" |
  awk -F'\t' -v n="$node" '$1 ~ /^\.roles\.[0-9]+\.id$/ && $2 == n { found = 1 } END { exit !found }'; then
  # Read as the Garage CLI reads it: 1G = 10^9, 1GiB = 2^30
  capacity="$(printf '%s\n' "${GARAGE_CAPACITY:-1G}" | awk '
    match($0, /^[0-9]+(\.[0-9]+)?/) {
      number = substr($0, 1, RLENGTH)
      unit = toupper(substr($0, RLENGTH + 1))
      sub(/B$/, "", unit)
      base = sub(/I$/, "", unit) ? 1024 : 1000
      power = 0
      if (unit != "") {
        power = index("KMGT", unit)
        if (length(unit) != 1 || power == 0) exit
      }
      printf "%.0f", number * base ^ power
    }')"
  [ -n "$capacity" ] || fail "GARAGE_CAPACITY is not a size (for example 1G or 500M)"
  version="$(field "$OUT" .version)"
  api POST /v2/UpdateClusterLayout "{\"roles\":[{\"id\":\"$node\",\"zone\":\"dc1\",\"capacity\":$capacity,\"tags\":[]}]}"
  api POST /v2/ApplyClusterLayout "{\"version\":$((version + 1))}"
  say "assigned the node layout, capacity $capacity bytes"
fi

# --- 2. an existing key must hold the secret of the env file, checked before anything is changed ------------------------
STEP="key"
api GET /v2/ListKeys
key_exists="$(printf '%s\n' "$OUT" | awk -F'\t' -v k="$KEY" '$1 ~ /^\.[0-9]+\.id$/ && $2 == k { print "yes" }')"
if [ -n "$key_exists" ]; then
  api GET "/v2/GetKeyInfo?id=$KEY&showSecretKey=true"
  [ "$(field "$OUT" .secretAccessKey)" = "$FILE_STORAGE_SECRET_KEY" ] ||
    fail "FILE_STORAGE_SECRET_KEY is not the secret Garage holds for key $KEY; nothing was changed"
fi

# --- 3. the private bucket ---------------------------------------------------------------------------------------------
STEP="bucket"
api GET /v2/ListBuckets
bucket_id="$(printf '%s\n' "$OUT" | awk -F'\t' -v b="$BUCKET" '
  $1 ~ /^\.[0-9]+\.id$/ { split($1, p, "."); id[p[2]] = $2 }
  $1 ~ /^\.[0-9]+\.globalAliases\.[0-9]+$/ && $2 == b { split($1, p, "."); n = p[2] }
  END { if (n != "") print id[n] }')"
if [ -z "$bucket_id" ]; then
  api POST /v2/CreateBucket "{\"globalAlias\":\"$BUCKET\"}"
  bucket_id="$(field "$OUT" .id)"
  say "created the private bucket $BUCKET"
fi
api GET "/v2/GetBucketInfo?id=$bucket_id"
if [ "$(field "$OUT" .websiteAccess)" = true ]; then
  api POST "/v2/UpdateBucket?id=$bucket_id" '{"websiteAccess":{"enabled":false}}'
  say "turned website access off on bucket $BUCKET"
fi

# --- 4. the key, with read and write on that bucket and nothing else ---------------------------------------------------
STEP="key"
if [ -z "$key_exists" ]; then
  api POST /v2/ImportKey \
    "{\"accessKeyId\":\"$KEY\",\"secretAccessKey\":\"$FILE_STORAGE_SECRET_KEY\",\"name\":\"tsolve-files\"}"
  say "imported key $KEY"
fi

STEP="key rights"
api GET "/v2/GetKeyInfo?id=$KEY"
info="$OUT"
if [ "$(field "$info" .permissions.createBucket)" = true ]; then
  api POST "/v2/UpdateKey?id=$KEY" '{"deny":{"createBucket":true}}'
  say "removed createBucket from key $KEY"
fi
has_read=""
has_write=""
i=0
while other="$(field "$info" ".buckets.$i.id")" && [ -n "$other" ]; do
  read="$(field "$info" ".buckets.$i.permissions.read")"
  write="$(field "$info" ".buckets.$i.permissions.write")"
  owner="$(field "$info" ".buckets.$i.permissions.owner")"
  if [ "$other" = "$bucket_id" ]; then
    has_read="$read"
    has_write="$write"
    if [ "$owner" = true ]; then
      api POST /v2/DenyBucketKey "{\"bucketId\":\"$other\",\"accessKeyId\":\"$KEY\",\"permissions\":{\"owner\":true}}"
      say "removed owner on bucket $BUCKET from key $KEY"
    fi
  elif [ "$read" = true ] || [ "$write" = true ] || [ "$owner" = true ]; then
    api POST /v2/DenyBucketKey \
      "{\"bucketId\":\"$other\",\"accessKeyId\":\"$KEY\",\"permissions\":{\"read\":true,\"write\":true,\"owner\":true}}"
    alias="$(field "$info" ".buckets.$i.globalAliases.0")"
    say "removed read=$read write=$write owner=$owner on bucket ${alias:-$other} from key $KEY"
  fi
  i=$((i + 1))
done
if [ "$has_read" != true ] || [ "$has_write" != true ]; then
  api POST /v2/AllowBucketKey \
    "{\"bucketId\":\"$bucket_id\",\"accessKeyId\":\"$KEY\",\"permissions\":{\"read\":true,\"write\":true}}"
  say "allowed key $KEY to read and write bucket $BUCKET"
fi

say "done: bucket $BUCKET is private and key $KEY reads and writes it"
