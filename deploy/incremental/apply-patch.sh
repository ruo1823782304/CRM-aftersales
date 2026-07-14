#!/usr/bin/env bash
set -euo pipefail

ARCHIVE="${1:-}"
[[ -n "$ARCHIVE" ]] || { echo 'Usage: apply-patch.sh /path/to/patch-YYYYMMDD-NN.tar.gz' >&2; exit 1; }

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
CRM_HOME="${CRM_HOME:-/home/crm}"
SERVICE="${CRM_SERVICE:-crm-backend}"
TOOL="${MANIFEST_TOOL:-$SCRIPT_DIR/manifest_tool.py}"
PYTHON="${PYTHON:-python}"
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
FRONTEND_HOME="$CRM_HOME/frontend"
DIST="$FRONTEND_HOME/dist"
SQL_DIR="${SQL_DIR:-$CRM_HOME/sql}"
UPDATE_HOME="$CRM_HOME/update"
BACKUP_HOME="$CRM_HOME/backups"
PREVIOUS="$BACKUP_HOME/previous"
PROMOTION_OLD="$BACKUP_HOME/.old"
STATE_FILE="$UPDATE_HOME/state/current.json"
STAGE=''
CANDIDATE=''
DIST_NEW=''
DIST_OLD=''
RUNTIME_NEW=''
RUNTIME_OLD=''
version='unknown'
patch_type=''
schema_changed=0
init_changed=0
sql_started=0
mutation_started=0
service_stopped=0
success=0
promoted=0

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

json_get() {
  "$PYTHON" "$TOOL" get "$1" "$2"
}

sha256_file() {
  sha256sum "$1" | awk '{print $1}'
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

restore_files() {
  if [[ "$patch_type" == 'dependency-update' && -d "$CANDIDATE/runtime" ]]; then
    rm -rf "$RUNTIME" "$RUNTIME_NEW" "$RUNTIME_OLD"
    cp -a "$CANDIDATE/runtime" "$RUNTIME"
  elif [[ -d "$CANDIDATE/backend" ]]; then
    rm -f "$RUNTIME/lib/ruoyi-"*.jar
    cp -p "$CANDIDATE/backend/ruoyi-admin.jar" "$RUNTIME/ruoyi-admin.jar"
    if compgen -G "$CANDIDATE/backend/lib/ruoyi-*.jar" >/dev/null; then
      cp -p "$CANDIDATE/backend/lib/ruoyi-"*.jar "$RUNTIME/lib/"
    fi
  fi

  rm -rf "$DIST_NEW"
  if [[ -d "$DIST_OLD" ]]; then
    rm -rf "$DIST"
    mv "$DIST_OLD" "$DIST"
  elif [[ -d "$CANDIDATE/frontend/dist" ]]; then
    rm -rf "$DIST"
    mkdir -p "$FRONTEND_HOME"
    cp -a "$CANDIDATE/frontend/dist" "$DIST"
  fi

  if [[ -f "$CANDIDATE/sql/02_crm_schema.sql" ]]; then
    cp -p "$CANDIDATE/sql/02_crm_schema.sql" "$SQL_DIR/02_crm_schema.sql"
  fi
  if [[ -f "$CANDIDATE/sql/03_crm_init_data.sql" ]]; then
    cp -p "$CANDIDATE/sql/03_crm_init_data.sql" "$SQL_DIR/03_crm_init_data.sql"
  fi
  if [[ -f "$CANDIDATE/state/current.json" ]]; then
    cp -p "$CANDIDATE/state/current.json" "$STATE_FILE"
  fi
}

rollback() {
  local exit_code="$1"
  trap - ERR
  set +e
  if (( ! mutation_started )); then
    exit "$exit_code"
  fi

  log "Patch $version failed; rolling back."
  "$SYSTEMCTL" stop "$SERVICE" >/dev/null 2>&1
  local recovery_ok=1

  if ((sql_started)) && [[ -s "$CANDIDATE/database.sql.gz" ]]; then
    log 'Restoring the database backup.'
    if ! gzip -dc "$CANDIDATE/database.sql.gz" | "$MYSQL" --defaults-extra-file="$MYSQL_CNF" "$DB_NAME"; then
      recovery_ok=0
      log 'Database restore failed.'
    fi
  fi

  restore_files || recovery_ok=0
  rm -rf "$RUNTIME_NEW" "$RUNTIME_OLD" "$DIST_NEW" "$DIST_OLD"

  if ((service_stopped)); then
    "$SYSTEMCTL" start "$SERVICE" >/dev/null 2>&1 || recovery_ok=0
    if ((recovery_ok)) && wait_for_health; then
      log 'Previous version recovered successfully.'
    else
      recovery_ok=0
      log 'Previous version health check failed.'
    fi
  fi

  if ((recovery_ok)); then
    rm -rf "$CANDIDATE"
    if ((promoted)) && [[ -d "$PROMOTION_OLD" ]]; then
      mv "$PROMOTION_OLD" "$PREVIOUS"
    fi
  else
    log "Recovery files retained at: $CANDIDATE"
  fi
  exit "$exit_code"
}

cleanup() {
  [[ -z "$STAGE" ]] || rm -rf "$STAGE"
}
trap cleanup EXIT

[[ "${CRM_PATCH_TEST:-0}" == 1 || "$(id -u)" == 0 ]] || die 'Run this script as root.'
[[ -f "$ARCHIVE" ]] || die "Patch archive not found: $ARCHIVE"
for command_name in "$PYTHON" "$SYSTEMCTL" "$CURL" sha256sum tar gzip flock df du awk sed find stat tee mktemp; do
  require_command "$command_name"
done
[[ -f "$TOOL" ]] || die "Manifest tool not found: $TOOL"
[[ -f "$STATE_FILE" ]] || die "Current release state not found; run bootstrap-runtime.sh first: $STATE_FILE"
[[ -f "$RUNTIME/ruoyi-admin.jar" && -d "$RUNTIME/lib" ]] || die "Extracted backend runtime is incomplete: $RUNTIME"
[[ -d "$DIST" ]] || die "Frontend directory not found: $DIST"
[[ -f "$SQL_DIR/02_crm_schema.sql" && -f "$SQL_DIR/03_crm_init_data.sql" ]] || die "Current 02/03 SQL files are missing: $SQL_DIR"

mkdir -p "$UPDATE_HOME/inbox" "$UPDATE_HOME/staging" "$UPDATE_HOME/logs" "$UPDATE_HOME/state" "$BACKUP_HOME"
exec 9>"$UPDATE_HOME/update.lock"
flock -n 9 || die 'Another patch installation is already running.'

"$PYTHON" "$TOOL" validate-archive "$ARCHIVE"
STAGE="$(mktemp -d "$UPDATE_HOME/staging/incoming.XXXXXX")"
tar -xzf "$ARCHIVE" -C "$STAGE"
for required_file in manifest.json checksums.sha256 backend/ruoyi-admin.jar frontend/dist.tar.gz sql/02_crm_schema.sql sql/03_crm_init_data.sql; do
  [[ -f "$STAGE/$required_file" ]] || die "Required patch file is missing: $required_file"
done

while IFS= read -r checksum_row || [[ -n "$checksum_row" ]]; do
  checksum_row="${checksum_row%$'\r'}"
  [[ "$checksum_row" =~ ^([0-9a-f]{64})\ \ (.+)$ ]] || die "Invalid checksum row: $checksum_row"
  relative="${BASH_REMATCH[2]}"
  [[ "$relative" != /* && "$relative" != *\\* && "$relative" != *:* ]] || die "Unsafe checksum path: $relative"
  [[ ! "/$relative/" =~ /\.\./ ]] || die "Unsafe checksum path: $relative"
  [[ -f "$STAGE/$relative" ]] || die "Checksummed file is missing: $relative"
done < "$STAGE/checksums.sha256"
sed -i 's/\r$//' "$STAGE/checksums.sha256"
(cd "$STAGE" && sha256sum -c checksums.sha256)
"$PYTHON" "$TOOL" validate-archive "$STAGE/frontend/dist.tar.gz"

version="$(json_get "$STAGE/manifest.json" patchVersion)"
patch_type="$(json_get "$STAGE/manifest.json" patchType)"
new_fingerprint="$(json_get "$STAGE/manifest.json" dependencyFingerprint)"
new_schema="$(json_get "$STAGE/manifest.json" database.schemaSha256)"
new_init="$(json_get "$STAGE/manifest.json" database.initDataSha256)"
summary="$(json_get "$STAGE/manifest.json" summary)"
[[ "$version" =~ ^[0-9]{8}-[0-9]{2}$ ]] || die "Invalid patch version: $version"
[[ "$patch_type" == 'normal' || "$patch_type" == 'dependency-update' ]] || die "Unknown patch type: $patch_type"
[[ "$new_fingerprint" =~ ^[0-9a-f]{64}$ && "$new_schema" =~ ^[0-9a-f]{64}$ && "$new_init" =~ ^[0-9a-f]{64}$ ]] || die 'Manifest contains an invalid SHA-256 value.'
[[ "$new_schema" == "$(sha256_file "$STAGE/sql/02_crm_schema.sql")" ]] || die 'Manifest schema hash does not match 02_crm_schema.sql.'
[[ "$new_init" == "$(sha256_file "$STAGE/sql/03_crm_init_data.sql")" ]] || die 'Manifest init-data hash does not match 03_crm_init_data.sql.'

current_version="$(json_get "$STATE_FILE" patchVersion)"
current_fingerprint="$(json_get "$STATE_FILE" dependencyFingerprint)"
old_schema="$(json_get "$STATE_FILE" database.schemaSha256)"
old_init="$(json_get "$STATE_FILE" database.initDataSha256)"
[[ "$current_version" =~ ^[0-9]{8}-[0-9]{2}$ ]] || die "Current state has an invalid version: $current_version"
[[ "$version" > "$current_version" ]] || die "Patch version $version is not newer than installed version $current_version."

if [[ "$patch_type" == 'normal' ]]; then
  [[ "$new_fingerprint" == "$current_fingerprint" ]] || die 'Third-party dependency baseline does not match; use the correct patch or a dependency-update patch.'
  compgen -G "$STAGE/backend/lib/ruoyi-*.jar" >/dev/null || die 'Normal patch contains no internal ruoyi module JARs.'
else
  compgen -G "$STAGE/backend/lib/*.jar" >/dev/null || die 'Dependency-update patch contains no library JARs.'
  actual_fingerprint="$("$PYTHON" "$TOOL" fingerprint "$STAGE/backend/lib")"
  [[ "$actual_fingerprint" == "$new_fingerprint" ]] || die 'Dependency-update library fingerprint does not match the manifest.'
fi

[[ "$new_schema" == "$old_schema" ]] || schema_changed=1
[[ "$new_init" == "$old_init" ]] || init_changed=1
if ((schema_changed || init_changed)); then
  require_command "$MYSQL"
  require_command "$MYSQLDUMP"
  [[ -f "$MYSQL_CNF" ]] || die "MySQL credential file not found: $MYSQL_CNF"
  [[ "$(stat -c '%a' "$MYSQL_CNF")" == '600' ]] || die "MySQL credential file must have mode 600: $MYSQL_CNF"
  "$MYSQL" --defaults-extra-file="$MYSQL_CNF" "$DB_NAME" -e 'SELECT 1' >/dev/null
fi

stage_kb="$(du -sk "$STAGE" | awk '{print $1}')"
runtime_kb="$(du -sk "$RUNTIME" | awk '{print $1}')"
frontend_kb="$(du -sk "$DIST" | awk '{print $1}')"
database_kb=0
MYSQL_DATA_DIR="${MYSQL_DATA_DIR:-/var/lib/mysql/$DB_NAME}"
if ((schema_changed || init_changed)) && [[ -d "$MYSQL_DATA_DIR" ]]; then
  database_kb="$(du -sk "$MYSQL_DATA_DIR" | awk '{print $1}')"
fi
required_kb=$((stage_kb + runtime_kb + frontend_kb + database_kb + 51200))
available_kb="$(df -Pk "$CRM_HOME" | awk 'NR==2 {print $4}')"
[[ "$available_kb" =~ ^[0-9]+$ && "$available_kb" -ge "$required_kb" ]] || die "Insufficient free space: need at least ${required_kb} KB for update and rollback."

LOG_FILE="$UPDATE_HOME/logs/$version.log"
exec > >(tee -a "$LOG_FILE") 2>&1
log "Patch validated: $version ($patch_type)"
log "Summary: $summary"
if ((schema_changed || init_changed)); then
  log "SQL changes: 02=$schema_changed, 03=$init_changed"
else
  log 'SQL hashes are unchanged; database tools will not run.'
fi

if [[ "${CRM_PATCH_ASSUME_YES:-0}" != 1 ]]; then
  read -r -p "Install patch $version? Only $SERVICE will be restarted. [y/N] " answer
  [[ "$answer" == 'y' || "$answer" == 'Y' ]] || die 'Installation cancelled.'
fi

CANDIDATE="$BACKUP_HOME/.candidate-$version"
[[ ! -e "$CANDIDATE" ]] || die "An unfinished recovery backup already exists: $CANDIDATE"
DIST_NEW="$FRONTEND_HOME/.dist-new-$version"
DIST_OLD="$FRONTEND_HOME/.dist-old-$version"
RUNTIME_NEW="$CRM_HOME/backend/.runtime-new-$version"
RUNTIME_OLD="$CRM_HOME/backend/.runtime-old-$version"
[[ ! -e "$DIST_NEW" && ! -e "$DIST_OLD" && ! -e "$RUNTIME_NEW" && ! -e "$RUNTIME_OLD" ]] || die 'Transient update directories already exist; inspect and remove them before retrying.'

trap 'rollback $?' ERR
mutation_started=1
log "Stopping only $SERVICE."
"$SYSTEMCTL" stop "$SERVICE"
service_stopped=1

mkdir -p "$CANDIDATE/state" "$CANDIDATE/sql"
cp -p "$STATE_FILE" "$CANDIDATE/state/current.json"
cp -p "$SQL_DIR/02_crm_schema.sql" "$CANDIDATE/sql/02_crm_schema.sql"
cp -p "$SQL_DIR/03_crm_init_data.sql" "$CANDIDATE/sql/03_crm_init_data.sql"
if [[ "$patch_type" == 'dependency-update' ]]; then
  cp -a "$RUNTIME" "$CANDIDATE/runtime"
else
  mkdir -p "$CANDIDATE/backend/lib"
  cp -p "$RUNTIME/ruoyi-admin.jar" "$CANDIDATE/backend/ruoyi-admin.jar"
  if compgen -G "$RUNTIME/lib/ruoyi-*.jar" >/dev/null; then
    cp -p "$RUNTIME/lib/ruoyi-"*.jar "$CANDIDATE/backend/lib/"
  fi
fi
mkdir -p "$CANDIDATE/frontend"
cp -a "$DIST" "$CANDIDATE/frontend/dist"

if ((schema_changed || init_changed)); then
  log 'Creating one compressed database rollback backup.'
  "$MYSQLDUMP" --defaults-extra-file="$MYSQL_CNF" --single-transaction --routines --triggers --events "$DB_NAME" | gzip -c > "$CANDIDATE/database.sql.gz"
  gzip -t "$CANDIDATE/database.sql.gz"
fi
if ((schema_changed)); then
  sql_started=1
  log 'Applying 02_crm_schema.sql.'
  "$MYSQL" --defaults-extra-file="$MYSQL_CNF" "$DB_NAME" < "$STAGE/sql/02_crm_schema.sql"
fi
if ((init_changed)); then
  sql_started=1
  log 'Applying 03_crm_init_data.sql.'
  "$MYSQL" --defaults-extra-file="$MYSQL_CNF" "$DB_NAME" < "$STAGE/sql/03_crm_init_data.sql"
fi

if [[ "$patch_type" == 'dependency-update' ]]; then
  mkdir -p "$RUNTIME_NEW/lib"
  cp -p "$STAGE/backend/ruoyi-admin.jar" "$RUNTIME_NEW/ruoyi-admin.jar"
  cp -p "$STAGE/backend/lib/"*.jar "$RUNTIME_NEW/lib/"
  mv "$RUNTIME" "$RUNTIME_OLD"
  mv "$RUNTIME_NEW" "$RUNTIME"
else
  cp -p "$STAGE/backend/ruoyi-admin.jar" "$RUNTIME/.ruoyi-admin.jar.new"
  mv "$RUNTIME/.ruoyi-admin.jar.new" "$RUNTIME/ruoyi-admin.jar"
  rm -f "$RUNTIME/lib/ruoyi-"*.jar
  cp -p "$STAGE/backend/lib/ruoyi-"*.jar "$RUNTIME/lib/"
fi

mkdir -p "$DIST_NEW"
tar -xzf "$STAGE/frontend/dist.tar.gz" -C "$DIST_NEW"
mv "$DIST" "$DIST_OLD"
mv "$DIST_NEW" "$DIST"
cp -p "$STAGE/sql/02_crm_schema.sql" "$SQL_DIR/02_crm_schema.sql"
cp -p "$STAGE/sql/03_crm_init_data.sql" "$SQL_DIR/03_crm_init_data.sql"

"$SYSTEMCTL" start "$SERVICE"
wait_for_health || die "New backend failed health checks: $HEALTH_URL"

installed_at="$(date -u '+%Y-%m-%dT%H:%M:%SZ')"
"$PYTHON" "$TOOL" write-state "$STATE_FILE" "$version" "$new_fingerprint" "$new_schema" "$new_init" "$installed_at"

rm -rf "$PROMOTION_OLD"
if [[ -d "$PREVIOUS" ]]; then
  mv "$PREVIOUS" "$PROMOTION_OLD"
fi
if ! mv "$CANDIDATE" "$PREVIOUS"; then
  [[ ! -d "$PROMOTION_OLD" ]] || mv "$PROMOTION_OLD" "$PREVIOUS"
  die 'Failed to promote the new rollback backup.'
fi
CANDIDATE="$PREVIOUS"
promoted=1
rm -rf "$PROMOTION_OLD" "$DIST_OLD" "$RUNTIME_OLD"
trap - ERR
success=1
log "Patch $version installed successfully."
log "Exactly one previous-version backup is retained at: $PREVIOUS"
log 'No server reboot was performed; MySQL, Redis, and Nginx were not restarted.'
