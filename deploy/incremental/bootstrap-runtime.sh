#!/usr/bin/env bash
set -euo pipefail

version="${1:-}"
if [[ ! "$version" =~ ^[0-9]{8}-[0-9]{2}$ ]]; then
  echo 'Usage: bootstrap-runtime.sh YYYYMMDD-NN' >&2
  exit 1
fi

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
CRM_HOME="${CRM_HOME:-/home/crm}"
FAT_JAR="${FAT_JAR:-$CRM_HOME/backend/ruoyi-admin.jar}"
SERVICE_FILE="${SERVICE_FILE:-/etc/systemd/system/crm-backend.service}"
SERVICE="${CRM_SERVICE:-crm-backend}"
TOOL="${MANIFEST_TOOL:-$SCRIPT_DIR/manifest_tool.py}"
PYTHON="${PYTHON:-python}"
JAVA="${JAVA:-java}"
SYSTEMCTL="${SYSTEMCTL:-systemctl}"
CURL="${CURL:-curl}"
MYSQL="${MYSQL:-mysql}"
MYSQLDUMP="${MYSQLDUMP:-mysqldump}"
MYSQL_CNF="${MYSQL_CNF:-/root/.my.cnf}"
DB_NAME="${CRM_DB_NAME:-crm_db}"
HEALTH_URL="${HEALTH_URL:-http://127.0.0.1:8080/captchaImage}"
HEALTH_ATTEMPTS="${HEALTH_ATTEMPTS:-30}"
HEALTH_INTERVAL="${HEALTH_INTERVAL:-2}"

RUNTIME="$CRM_HOME/backend/runtime"
RUNTIME_NEW="$CRM_HOME/backend/runtime.new"
UPDATE_HOME="$CRM_HOME/update"
BACKUP_HOME="$CRM_HOME/backups"
CANDIDATE="$BACKUP_HOME/.candidate-bootstrap"
PREVIOUS="$BACKUP_HOME/previous"
OLD="$BACKUP_HOME/.old"
STATE_FILE="$UPDATE_HOME/state/current.json"
SQL_DIR="${SQL_DIR:-$CRM_HOME/sql}"
SCHEMA_SQL="$SQL_DIR/02_crm_schema.sql"
INIT_SQL="$SQL_DIR/03_crm_init_data.sql"
service_changed=0
service_stopped=0

log() {
  printf '[%s] %s\n' "$(date '+%F %T')" "$*"
}

die() {
  echo "ERROR: $*" >&2
  return 1
}

require_command() {
  command -v "$1" >/dev/null 2>&1 || die "Required command is missing: $1"
}

wait_for_health() {
  local attempt
  for ((attempt = 1; attempt <= HEALTH_ATTEMPTS; attempt++)); do
    if "$SYSTEMCTL" is-active --quiet "$SERVICE" >/dev/null 2>&1 && \
       "$CURL" -fsS --max-time 5 "$HEALTH_URL" >/dev/null 2>&1; then
      return 0
    fi
    sleep "$HEALTH_INTERVAL"
  done
  return 1
}

ensure_mysql_credentials() {
  if [[ ! -f "$MYSQL_CNF" ]]; then
    [[ -t 0 ]] || die "MySQL credential file is missing: $MYSQL_CNF"
    local password tmp
    read -r -s -p 'MySQL root password: ' password
    echo
    tmp="${MYSQL_CNF}.tmp.$$"
    umask 077
    {
      echo '[client]'
      echo 'host=127.0.0.1'
      echo 'user=root'
      printf 'password=%s\n' "$password"
      echo 'default-character-set=utf8mb4'
    } > "$tmp"
    chmod 600 "$tmp"
    mv "$tmp" "$MYSQL_CNF"
    unset password
  fi
  [[ "$(stat -c '%a' "$MYSQL_CNF")" == '600' ]] || chmod 600 "$MYSQL_CNF"
  "$MYSQL" --defaults-extra-file="$MYSQL_CNF" "$DB_NAME" -e 'SELECT 1' >/dev/null
}

rollback() {
  local exit_code="$1"
  trap - ERR
  set +e
  log 'Bootstrap failed; restoring the original backend startup.'
  if ((service_changed)) && [[ -f "$CANDIDATE/service/crm-backend.service" ]]; then
    cp -p "$CANDIDATE/service/crm-backend.service" "$SERVICE_FILE"
    "$SYSTEMCTL" daemon-reload
  fi
  rm -rf "$RUNTIME_NEW" "$RUNTIME"
  if ((service_stopped)); then
    "$SYSTEMCTL" start "$SERVICE"
    if wait_for_health; then
      rm -rf "$CANDIDATE"
      log 'Original backend recovered successfully.'
    else
      log "Original backend health check failed. Recovery files retained at: $CANDIDATE"
    fi
  fi
  exit "$exit_code"
}

[[ "${CRM_BOOTSTRAP_TEST:-0}" == 1 || "$(id -u)" == 0 ]] || die 'Run this script as root.'
for command_name in "$PYTHON" "$JAVA" "$SYSTEMCTL" "$CURL" "$MYSQL" "$MYSQLDUMP" sha256sum tar gzip flock; do
  require_command "$command_name"
done
[[ -f "$TOOL" ]] || die "Manifest tool not found: $TOOL"
[[ -f "$FAT_JAR" ]] || die "Fat JAR not found: $FAT_JAR"
[[ -f "$SERVICE_FILE" ]] || die "Service unit not found: $SERVICE_FILE"
grep -Fq -- "$FAT_JAR" "$SERVICE_FILE" || die "Service unit does not reference the expected fat JAR: $FAT_JAR"
[[ -f "$SCHEMA_SQL" ]] || die "SQL file not found: $SCHEMA_SQL"
[[ -f "$INIT_SQL" ]] || die "SQL file not found: $INIT_SQL"
[[ ! -e "$RUNTIME" && ! -e "$RUNTIME_NEW" ]] || die 'Extracted runtime already exists; bootstrap can only run once.'

mkdir -p "$UPDATE_HOME/inbox" "$UPDATE_HOME/staging" "$UPDATE_HOME/logs" "$UPDATE_HOME/state" "$BACKUP_HOME"
exec 9>"$UPDATE_HOME/bootstrap.lock"
flock -n 9 || die 'Another bootstrap or update process is running.'

required_kb=$(( ($(stat -c '%s' "$FAT_JAR") * 3 + 1023) / 1024 + 10240 ))
available_kb="$(df -Pk "$CRM_HOME" | awk 'NR==2 {print $4}')"
[[ "$available_kb" =~ ^[0-9]+$ && "$available_kb" -ge "$required_kb" ]] || die 'Insufficient free disk space for conversion and rollback backup.'
ensure_mysql_credentials

rm -rf "$CANDIDATE"
mkdir -p "$CANDIDATE/backend" "$CANDIDATE/service" "$CANDIDATE/sql"
cp -p "$FAT_JAR" "$CANDIDATE/backend/ruoyi-admin.jar"
cp -p "$SERVICE_FILE" "$CANDIDATE/service/crm-backend.service"
cp -p "$SCHEMA_SQL" "$CANDIDATE/sql/02_crm_schema.sql"
cp -p "$INIT_SQL" "$CANDIDATE/sql/03_crm_init_data.sql"
if [[ -d "$CRM_HOME/frontend/dist" ]]; then
  mkdir -p "$CANDIDATE/frontend"
  cp -a "$CRM_HOME/frontend/dist" "$CANDIDATE/frontend/dist"
fi

trap 'rollback $?' ERR
log "Stopping only $SERVICE for runtime conversion."
"$SYSTEMCTL" stop "$SERVICE"
service_stopped=1

rm -rf "$RUNTIME_NEW"
"$JAVA" -Djarmode=tools -jar "$FAT_JAR" extract --destination "$RUNTIME_NEW"
[[ -f "$RUNTIME_NEW/ruoyi-admin.jar" && -d "$RUNTIME_NEW/lib" ]] || die 'Spring Boot extraction did not create the expected runtime.'
fingerprint="$("$PYTHON" "$TOOL" fingerprint "$RUNTIME_NEW/lib")"

mv "$RUNTIME_NEW" "$RUNTIME"
escaped_old="${FAT_JAR//|/\\|}"
escaped_new="${RUNTIME//|/\\|}/ruoyi-admin.jar"
sed -i "s|$escaped_old|$escaped_new|" "$SERVICE_FILE"
service_changed=1
grep -Fq -- "$RUNTIME/ruoyi-admin.jar" "$SERVICE_FILE" || die 'Service unit update failed.'
"$SYSTEMCTL" daemon-reload
"$SYSTEMCTL" start "$SERVICE"
wait_for_health || die 'New extracted runtime failed its health check.'

schema_hash="$(sha256sum "$SCHEMA_SQL" | awk '{print $1}')"
init_hash="$(sha256sum "$INIT_SQL" | awk '{print $1}')"
installed_at="$(date -u '+%Y-%m-%dT%H:%M:%SZ')"
"$PYTHON" "$TOOL" write-state "$STATE_FILE" "$version" "$fingerprint" "$schema_hash" "$init_hash" "$installed_at"

rm -rf "$OLD"
if [[ -d "$PREVIOUS" ]]; then
  mv "$PREVIOUS" "$OLD"
fi
if ! mv "$CANDIDATE" "$PREVIOUS"; then
  [[ ! -d "$OLD" ]] || mv "$OLD" "$PREVIOUS"
  die 'Failed to promote the bootstrap backup.'
fi
rm -rf "$OLD"
trap - ERR
log "Bootstrap complete. One rollback backup is retained at: $PREVIOUS"
log 'No server reboot was performed; MySQL, Redis, and Nginx were not restarted.'
