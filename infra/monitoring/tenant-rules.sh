#!/bin/sh
# Writes the Workspace alert thresholds of the env file into the recording rules (platform AC-016.12, AC-016.13, AC-016.17).
# Usage: sh tenant-rules.sh <committed rules> <output rules>. Runs in the Prometheus image before Prometheus starts, so
# a bad value only warns and falls back to the default.

# number NAME DEFAULT: the value of NAME if it is a whole number of at most 6 digits (leading zeros stripped), otherwise DEFAULT with a warning.
# 6 digits keeps the shell arithmetic and the Prometheus durations in range.
number() {
  eval "value=\${$1-}"
  case "$value" in
    '' | *[!0-9]* | ???????*)
      echo "warning: $1='$value' is not a whole number of at most 6 digits, using $2" >&2
      value=$2
      ;;
  esac
  # read as decimal: PromQL takes a leading zero as octal
  value=${value#"${value%%[!0]*}"}
  echo "${value:-0}"
}

hours=$(number ALERT_STALE_SYNC_HOURS 24)
# Prometheus rejects [0h]. Keep the threshold itself unchanged.
window=$hours
[ "$window" -ge 1 ] || window=1
jobs=$(number ALERT_JOBS_WAITING 100)
minutes=$(number ALERT_JOBS_WAITING_MINUTES 15)

# The backend measures the gauges every TENANT_METRICS_INTERVAL_MINUTES (empty = 15): a shorter wait would fire on one
# reading.
TENANT_METRICS_INTERVAL_MINUTES=${TENANT_METRICS_INTERVAL_MINUTES:-15}
interval=$(number TENANT_METRICS_INTERVAL_MINUTES 15)
[ "$interval" -ge 1 ] || interval=15
if [ "$minutes" -lt "$interval" ]; then
  echo "warning: ALERT_JOBS_WAITING_MINUTES=$minutes is shorter than the metrics interval, using $interval" >&2
  minutes=$interval
fi

sed -e "/# ALERT_STALE_SYNC_HOURS/s/3600 \* [0-9]*/3600 * $hours/" \
  -e "/# ALERT_STALE_SYNC_HOURS/s/\[24h\]/[${window}h]/" \
  -e "/# ALERT_STALE_SYNC_HOURS/s/offset [0-9]*h/offset ${window}h/" \
  -e "/# ALERT_JOBS_WAITING\$/s/> [0-9]*/> $jobs/" \
  -e "/# ALERT_JOBS_WAITING_MINUTES/s/\[[0-9]*m\]/[${minutes}m]/" \
  -e "/# ALERT_JOBS_WAITING_MINUTES/s/offset [0-9]*m/offset ${minutes}m/" \
  "$1" >"$2"
