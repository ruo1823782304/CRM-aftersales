#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
SCRIPT="$ROOT/deploy/incremental/bootstrap-runtime.sh"
TOOL="$ROOT/deploy/incremental/manifest_tool.py"

fail() {
  echo "FAIL: $*" >&2
  exit 1
}

make_fixture() {
  CASE_DIR="$(mktemp -d)"
  export CASE_DIR
  export CRM_HOME="$CASE_DIR/home/crm"
  export FAT_JAR="$CRM_HOME/backend/ruoyi-admin.jar"
  export SERVICE_FILE="$CASE_DIR/crm-backend.service"
  export MYSQL_CNF="$CASE_DIR/my.cnf"
  export MANIFEST_TOOL="$TOOL"
  export CRM_BOOTSTRAP_TEST=1
  export HEALTH_ATTEMPTS=2
  export HEALTH_INTERVAL=0
  export PYTHON=python3
  export MOCK_LOG="$CASE_DIR/mock.log"
  export CURL_COUNT="$CASE_DIR/curl.count"
  export PATH="$CASE_DIR/bin:$PATH"

  mkdir -p "$CRM_HOME/backend" "$CRM_HOME/frontend/dist" "$CRM_HOME/sql" "$CASE_DIR/bin"
  printf 'old-fat-jar\n' > "$FAT_JAR"
  printf 'old-frontend\n' > "$CRM_HOME/frontend/dist/index.html"
  printf 'schema-v1\n' > "$CRM_HOME/sql/02_crm_schema.sql"
  printf 'init-v1\n' > "$CRM_HOME/sql/03_crm_init_data.sql"
  printf '[client]\nuser=test\npassword=test\n' > "$MYSQL_CNF"
  chmod 600 "$MYSQL_CNF"
  cat > "$SERVICE_FILE" <<EOF
[Service]
WorkingDirectory=$CRM_HOME/backend
ExecStart=/usr/bin/java -jar $FAT_JAR
EOF

  cat > "$CASE_DIR/bin/java" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
destination=''
while (($#)); do
  if [[ "$1" == '--destination' ]]; then
    destination="$2"
    shift 2
  else
    shift
  fi
done
[[ -n "$destination" ]]
mkdir -p "$destination/lib"
printf 'extracted-app\n' > "$destination/ruoyi-admin.jar"
printf 'third-party\n' > "$destination/lib/spring-core.jar"
printf 'internal\n' > "$destination/lib/ruoyi-system.jar"
EOF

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
if [[ "${CURL_FAIL_CALLS:-0}" -ge "$count" ]]; then
  exit 22
fi
printf 'ok\n'
EOF

  cat > "$CASE_DIR/bin/mysql" <<'EOF'
#!/usr/bin/env bash
echo "mysql $*" >> "$MOCK_LOG"
exit 0
EOF

  cat > "$CASE_DIR/bin/mysqldump" <<'EOF'
#!/usr/bin/env bash
echo "mysqldump $*" >> "$MOCK_LOG"
exit 0
EOF
  chmod +x "$CASE_DIR/bin/"*
}

test_success() {
  make_fixture
  trap 'rm -rf "$CASE_DIR"' RETURN

  bash "$SCRIPT" 20260714-00

  [[ -f "$CRM_HOME/backend/runtime/ruoyi-admin.jar" ]] || fail 'runtime app JAR was not created'
  grep -Fq "$CRM_HOME/backend/runtime/ruoyi-admin.jar" "$SERVICE_FILE" || fail 'service unit was not updated'
  [[ -f "$CRM_HOME/update/state/current.json" ]] || fail 'current state was not written'
  [[ "$(python3 "$TOOL" get "$CRM_HOME/update/state/current.json" patchVersion)" == '20260714-00' ]] || fail 'wrong state version'
  [[ -d "$CRM_HOME/backups/previous" ]] || fail 'previous backup was not retained'
  [[ "$(find "$CRM_HOME/backups" -mindepth 1 -maxdepth 1 -type d | wc -l)" -eq 1 ]] || fail 'more than one backup directory remains'
  grep -q '^systemctl stop crm-backend$' "$MOCK_LOG" || fail 'backend was not stopped'
  grep -q '^systemctl start crm-backend$' "$MOCK_LOG" || fail 'backend was not started'
}

test_rollback() {
  make_fixture
  trap 'rm -rf "$CASE_DIR"' RETURN
  export CURL_FAIL_CALLS=2

  if bash "$SCRIPT" 20260714-00; then
    fail 'bootstrap unexpectedly succeeded when new health checks failed'
  fi

  grep -Fq "$FAT_JAR" "$SERVICE_FILE" || fail 'original service unit was not restored'
  [[ ! -e "$CRM_HOME/backend/runtime" ]] || fail 'failed runtime was not removed'
  [[ ! -e "$CRM_HOME/backups/.candidate-bootstrap" ]] || fail 'candidate was not removed after successful recovery'
  grep -q '^systemctl start crm-backend$' "$MOCK_LOG" || fail 'old backend was not restarted'
}

test_success
test_rollback
echo 'PASS: bootstrap runtime success and rollback'
