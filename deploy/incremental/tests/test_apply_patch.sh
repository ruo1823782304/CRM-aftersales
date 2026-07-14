#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
SCRIPT="$ROOT/deploy/incremental/apply-patch.sh"
TOOL="$ROOT/deploy/incremental/manifest_tool.py"
SCENARIO="${1:-all}"

fail() {
  echo "FAIL: $*" >&2
  exit 1
}

make_fixture() {
  CASE_DIR="$(mktemp -d)"
  export CASE_DIR
  export CRM_HOME="$CASE_DIR/home/crm"
  export MANIFEST_TOOL="$TOOL"
  export MYSQL_CNF="$CASE_DIR/my.cnf"
  export CRM_PATCH_TEST=1
  export CRM_PATCH_ASSUME_YES=1
  export HEALTH_ATTEMPTS=2
  export HEALTH_INTERVAL=0
  export PYTHON=python3
  export MOCK_LOG="$CASE_DIR/mock.log"
  export MYSQL_CALLS="$CASE_DIR/mysql.calls"
  export CURL_COUNT="$CASE_DIR/curl.count"
  export PATH="$CASE_DIR/bin:$PATH"
  unset CURL_FAIL_CALLS MYSQL_FAIL_ON

  mkdir -p "$CRM_HOME/backend/runtime/lib" "$CRM_HOME/frontend/dist" "$CRM_HOME/sql" \
    "$CRM_HOME/update/state" "$CRM_HOME/backups/previous" "$CASE_DIR/bin"
  printf 'old-backend\n' > "$CRM_HOME/backend/runtime/ruoyi-admin.jar"
  printf 'old-third-party\n' > "$CRM_HOME/backend/runtime/lib/spring-core.jar"
  printf 'old-internal\n' > "$CRM_HOME/backend/runtime/lib/ruoyi-system.jar"
  printf 'old-frontend\n' > "$CRM_HOME/frontend/dist/index.html"
  printf '%s\n' '-- schema-v1' > "$CRM_HOME/sql/02_crm_schema.sql"
  printf '%s\n' '-- init-v1' > "$CRM_HOME/sql/03_crm_init_data.sql"
  printf 'keep-old-previous\n' > "$CRM_HOME/backups/previous/sentinel.txt"
  printf '[client]\nuser=test\npassword=test\n' > "$MYSQL_CNF"
  chmod 600 "$MYSQL_CNF"
  current_fingerprint="$(python3 "$TOOL" fingerprint "$CRM_HOME/backend/runtime/lib")"
  current_schema="$(sha256sum "$CRM_HOME/sql/02_crm_schema.sql" | awk '{print $1}')"
  current_init="$(sha256sum "$CRM_HOME/sql/03_crm_init_data.sql" | awk '{print $1}')"
  python3 "$TOOL" write-state "$CRM_HOME/update/state/current.json" 20260714-00 \
    "$current_fingerprint" "$current_schema" "$current_init" '2026-07-14T00:00:00Z'

  cat > "$CASE_DIR/bin/systemctl" <<'EOF'
#!/usr/bin/env bash
echo "systemctl $*" >> "$MOCK_LOG"
exit 0
EOF
  cat > "$CASE_DIR/bin/curl" <<'EOF'
#!/usr/bin/env bash
count=0
[[ ! -f "$CURL_COUNT" ]] || count="$(cat "$CURL_COUNT")"
count=$((count + 1))
printf '%s' "$count" > "$CURL_COUNT"
if [[ "${CURL_FAIL_CALLS:-0}" -ge "$count" ]]; then exit 22; fi
printf 'ok\n'
EOF
  cat > "$CASE_DIR/bin/mysql" <<'EOF'
#!/usr/bin/env bash
if [[ " $* " == *' -e '* ]]; then
  exit 0
fi
input="$(cat)"
case "$input" in
  *schema-v2*) name='02' ;;
  *init-v2*) name='03' ;;
  *database-backup*) name='restore' ;;
  *) name='unknown' ;;
esac
echo "mysql $name" >> "$MYSQL_CALLS"
if [[ "${MYSQL_FAIL_ON:-}" == "$name" ]]; then exit 1; fi
exit 0
EOF
  cat > "$CASE_DIR/bin/mysqldump" <<'EOF'
#!/usr/bin/env bash
echo 'mysqldump' >> "$MYSQL_CALLS"
printf 'database-backup\n'
EOF
  chmod +x "$CASE_DIR/bin/"*
}

build_patch() {
  local patch_version="${1:-20260715-01}"
  local patch_type="${2:-normal}"
  local schema_text="${3:--- schema-v1}"
  local init_text="${4:--- init-v1}"
  local fingerprint_override="${5:-}"
  local payload="$CASE_DIR/payload"
  local front="$CASE_DIR/front"
  rm -rf "$payload" "$front"
  mkdir -p "$payload/backend/lib" "$payload/frontend" "$payload/sql" "$front"
  printf 'new-backend\n' > "$payload/backend/ruoyi-admin.jar"
  printf 'new-internal\n' > "$payload/backend/lib/ruoyi-system.jar"
  if [[ "$patch_type" == 'dependency-update' ]]; then
    printf 'new-third-party\n' > "$payload/backend/lib/spring-core.jar"
  fi
  printf 'new-frontend\n' > "$front/index.html"
  (cd "$front" && tar -czf "$payload/frontend/dist.tar.gz" *)
  printf '%s\n' "$schema_text" > "$payload/sql/02_crm_schema.sql"
  printf '%s\n' "$init_text" > "$payload/sql/03_crm_init_data.sql"

  local fingerprint
  if [[ -n "$fingerprint_override" ]]; then
    fingerprint="$fingerprint_override"
  elif [[ "$patch_type" == 'dependency-update' ]]; then
    fingerprint="$(python3 "$TOOL" fingerprint "$payload/backend/lib")"
  else
    fingerprint="$(python3 "$TOOL" get "$CRM_HOME/update/state/current.json" dependencyFingerprint)"
  fi
  local schema_hash init_hash
  schema_hash="$(sha256sum "$payload/sql/02_crm_schema.sql" | awk '{print $1}')"
  init_hash="$(sha256sum "$payload/sql/03_crm_init_data.sql" | awk '{print $1}')"
  cat > "$payload/manifest.json" <<EOF
{
  "formatVersion": 1,
  "patchVersion": "$patch_version",
  "patchType": "$patch_type",
  "dependencyFingerprint": "$fingerprint",
  "database": {
    "schemaSha256": "$schema_hash",
    "initDataSha256": "$init_hash"
  },
  "summary": "integration fixture"
}
EOF
  (
    cd "$payload"
    find . -type f ! -name checksums.sha256 -print | sed 's#^./##' | sort | while read -r file; do
      sha256sum "$file"
    done > checksums.sha256
  )
  PATCH_ARCHIVE="$CASE_DIR/patch-$patch_version.tar.gz"
  (cd "$payload" && tar -czf "$PATCH_ARCHIVE" *)
  export PATCH_ARCHIVE
}

run_installer() {
  bash "$SCRIPT" "$PATCH_ARCHIVE"
}

assert_pre_stop_failure() {
  if run_installer; then fail 'invalid patch unexpectedly succeeded'; fi
  [[ ! -f "$MOCK_LOG" ]] || ! grep -q 'systemctl stop' "$MOCK_LOG" || fail 'backend stopped before validation completed'
  [[ -f "$CRM_HOME/backups/previous/sentinel.txt" ]] || fail 'existing previous backup was modified'
}

scenario_no_sql() {
  make_fixture; build_patch
  run_installer
  grep -q 'new-backend' "$CRM_HOME/backend/runtime/ruoyi-admin.jar" || fail 'backend was not updated'
  grep -q 'new-frontend' "$CRM_HOME/frontend/dist/index.html" || fail 'frontend was not updated'
  [[ "$(python3 "$TOOL" get "$CRM_HOME/update/state/current.json" patchVersion)" == '20260715-01' ]] || fail 'state was not updated'
  [[ -d "$CRM_HOME/backups/previous" ]] || fail 'previous backup missing'
  [[ "$(find "$CRM_HOME/backups" -mindepth 1 -maxdepth 1 -type d | wc -l)" -eq 1 ]] || fail 'more than one backup retained'
  [[ ! -s "$MYSQL_CALLS" ]] || fail 'database tools ran for unchanged SQL'
  rm -rf "$CASE_DIR"
}

scenario_bad_checksum() {
  make_fixture; build_patch
  local unpack="$CASE_DIR/unpack"
  mkdir "$unpack"; tar -xzf "$PATCH_ARCHIVE" -C "$unpack"
  sed -i '1s/^[0-9a-f]\{64\}/0000000000000000000000000000000000000000000000000000000000000000/' "$unpack/checksums.sha256"
  (cd "$unpack" && tar -czf "$PATCH_ARCHIVE" *)
  assert_pre_stop_failure
  rm -rf "$CASE_DIR"
}

scenario_crlf_checksums() {
  make_fixture; build_patch
  local unpack="$CASE_DIR/unpack"
  mkdir "$unpack"; tar -xzf "$PATCH_ARCHIVE" -C "$unpack"
  sed -i 's/$/\r/' "$unpack/checksums.sha256"
  (cd "$unpack" && tar -czf "$PATCH_ARCHIVE" *)
  run_installer
  grep -q 'new-backend' "$CRM_HOME/backend/runtime/ruoyi-admin.jar" || fail 'CRLF checksum patch was not installed'
  rm -rf "$CASE_DIR"
}

scenario_downgrade() {
  make_fixture; build_patch 20260713-99
  assert_pre_stop_failure
  rm -rf "$CASE_DIR"
}

scenario_dependency_mismatch() {
  make_fixture; build_patch 20260715-01 normal '-- schema-v1' '-- init-v1' 'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa'
  assert_pre_stop_failure
  rm -rf "$CASE_DIR"
}

scenario_health_failure() {
  make_fixture; build_patch
  export CURL_FAIL_CALLS=2
  if run_installer; then fail 'health-failing patch unexpectedly succeeded'; fi
  grep -q 'old-backend' "$CRM_HOME/backend/runtime/ruoyi-admin.jar" || fail 'old backend was not restored'
  grep -q 'old-frontend' "$CRM_HOME/frontend/dist/index.html" || fail 'old frontend was not restored'
  [[ "$(python3 "$TOOL" get "$CRM_HOME/update/state/current.json" patchVersion)" == '20260714-00' ]] || fail 'old state was not restored'
  [[ -f "$CRM_HOME/backups/previous/sentinel.txt" ]] || fail 'original previous backup was replaced on failure'
  [[ ! -e "$CRM_HOME/backups/.candidate-20260715-01" ]] || fail 'candidate was not removed after recovery'
  rm -rf "$CASE_DIR"
}

scenario_sql() {
  local mode="$1"
  make_fixture
  case "$mode" in
    schema-only) build_patch 20260715-01 normal '-- schema-v2' '-- init-v1' ;;
    init-only) build_patch 20260715-01 normal '-- schema-v1' '-- init-v2' ;;
    both-sql) build_patch 20260715-01 normal '-- schema-v2' '-- init-v2' ;;
  esac
  run_installer
  [[ "$(grep -c '^mysqldump$' "$MYSQL_CALLS")" -eq 1 ]] || fail 'database was not backed up exactly once'
  if [[ "$mode" == 'schema-only' || "$mode" == 'both-sql' ]]; then grep -q '^mysql 02$' "$MYSQL_CALLS" || fail '02 was not applied'; else ! grep -q '^mysql 02$' "$MYSQL_CALLS" || fail '02 ran unexpectedly'; fi
  if [[ "$mode" == 'init-only' || "$mode" == 'both-sql' ]]; then grep -q '^mysql 03$' "$MYSQL_CALLS" || fail '03 was not applied'; else ! grep -q '^mysql 03$' "$MYSQL_CALLS" || fail '03 ran unexpectedly'; fi
  if [[ "$mode" == 'both-sql' ]]; then
    [[ "$(grep '^mysql ' "$MYSQL_CALLS" | tr '\n' ' ')" == 'mysql 02 mysql 03 ' ]] || fail 'SQL files were not applied in 02 then 03 order'
  fi
  rm -rf "$CASE_DIR"
}

scenario_sql_failure() {
  make_fixture; build_patch 20260715-01 normal '-- schema-v2' '-- init-v2'
  export MYSQL_FAIL_ON=03
  if run_installer; then fail 'SQL-failing patch unexpectedly succeeded'; fi
  [[ "$(grep '^mysql ' "$MYSQL_CALLS" | tr '\n' ' ')" == 'mysql 02 mysql 03 mysql restore ' ]] || fail 'database rollback order was incorrect'
  grep -q 'old-backend' "$CRM_HOME/backend/runtime/ruoyi-admin.jar" || fail 'backend changed after SQL failure'
  grep -q '^-- schema-v1$' "$CRM_HOME/sql/02_crm_schema.sql" || fail 'canonical 02 SQL was not restored'
  [[ -f "$CRM_HOME/backups/previous/sentinel.txt" ]] || fail 'previous backup changed after SQL failure'
  rm -rf "$CASE_DIR"
}

scenario_dependency_update() {
  make_fixture; build_patch 20260715-01 dependency-update
  run_installer
  grep -q 'new-third-party' "$CRM_HOME/backend/runtime/lib/spring-core.jar" || fail 'third-party dependency was not replaced'
  local installed expected
  installed="$(python3 "$TOOL" get "$CRM_HOME/update/state/current.json" dependencyFingerprint)"
  expected="$(python3 "$TOOL" fingerprint "$CRM_HOME/backend/runtime/lib")"
  [[ "$installed" == "$expected" ]] || fail 'dependency fingerprint state is wrong'
  rm -rf "$CASE_DIR"
}

scenario_dependency_health_failure() {
  make_fixture; build_patch 20260715-01 dependency-update
  export CURL_FAIL_CALLS=2
  if run_installer; then fail 'dependency health-failing patch unexpectedly succeeded'; fi
  grep -q 'old-third-party' "$CRM_HOME/backend/runtime/lib/spring-core.jar" || fail 'old third-party runtime was not restored'
  grep -q 'old-internal' "$CRM_HOME/backend/runtime/lib/ruoyi-system.jar" || fail 'old internal runtime was not restored'
  [[ -f "$CRM_HOME/backups/previous/sentinel.txt" ]] || fail 'previous backup changed after dependency rollback'
  rm -rf "$CASE_DIR"
}

run_scenario() {
  case "$1" in
    no-sql) scenario_no_sql ;;
    bad-checksum) scenario_bad_checksum ;;
    crlf-checksums) scenario_crlf_checksums ;;
    downgrade) scenario_downgrade ;;
    dependency-mismatch) scenario_dependency_mismatch ;;
    health-failure) scenario_health_failure ;;
    schema-only|init-only|both-sql) scenario_sql "$1" ;;
    sql-failure) scenario_sql_failure ;;
    dependency-update) scenario_dependency_update ;;
    dependency-health-failure) scenario_dependency_health_failure ;;
    *) fail "unknown scenario: $1" ;;
  esac
  echo "PASS: $1"
}

if [[ "$SCENARIO" == 'all' ]]; then
  for item in no-sql bad-checksum crlf-checksums downgrade dependency-mismatch health-failure schema-only init-only both-sql sql-failure dependency-update dependency-health-failure; do
    run_scenario "$item"
  done
else
  run_scenario "$SCENARIO"
fi
