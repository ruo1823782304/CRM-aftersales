#!/usr/bin/env bash
set -euo pipefail
script="$(dirname "$0")/../xshell-repair.sh"
fixture=$(mktemp -d)
trap 'rm -rf -- "$fixture"' EXIT
export fixture
mkdir -p "$fixture"/{bin,proc/123,update/inbox,lock}
touch "$fixture/my.cnf" "$fixture/update/inbox/patch-20261112-02.tar.gz"
export PATH="$fixture/bin:$PATH"
sed -e "s|/etc/|$fixture/etc/|g" -e "s|/proc/|$fixture/proc/|g" \
    -e "s|/run/lock/|$fixture/lock/|g" -e "s|/home/crm/update|$fixture/update|g" \
    -e "s|/root/.my.cnf|$fixture/my.cnf|g" -e 's|</dev/tty|</dev/null|g' \
    "$script" > "$fixture/repair.sh"
mkdir "$fixture/etc"

cat > "$fixture/bin/systemctl" <<'EOF'
#!/usr/bin/env bash
set -e
case "$1" in
    show) echo MainPID=123 ;;
    restart) tr '\n' '\0' < "$fixture/etc/crm-agent-key.env" > "$fixture/proc/123/environ" ;;
    cat|daemon-reload|is-active) ;;
    *) exit 1 ;;
esac
EOF
printf '#!/bin/bash\necho "${MOCK_SAVED:-0}"\n' > "$fixture/bin/mysql"
printf '#!/bin/bash\nexit 0\n' > "$fixture/bin/curl"
printf '#!/bin/bash\nexec "$@"\n' > "$fixture/bin/sudo"
chmod +x "$fixture"/bin/*
cat > "$fixture/update/apply-patch.sh" <<'EOF'
set -e
[[ "$CRM_PATCH_ASSUME_YES" == 1 && -f "$1" ]]
printf '%s\n' "$1" > "$fixture/installed"
systemctl restart crm-backend
EOF

bash -n "$fixture/repair.sh"
sed '1,/<<.CRM_XSHELL_REPAIR./d; $d' "$fixture/repair.sh" | bash -n
bash "$fixture/repair.sh" restart
key_file="$fixture/etc/crm-agent-key.env"
[[ $(stat -c %a "$key_file") == 600 ]]
[[ $(cut -d= -f2- "$key_file" | base64 -d | wc -c) -eq 32 ]]
grep -Fx "EnvironmentFile=$key_file" "$fixture/etc/systemd/system/crm-backend.service.d/99-crm-agent-key.conf"
before=$(sha256sum "$key_file")
bash "$fixture/repair.sh" restart
[[ "$before" == "$(sha256sum "$key_file")" ]]
bash "$fixture/repair.sh" 20261112-02
[[ -s "$fixture/installed" && "$before" == "$(sha256sum "$key_file")" ]]
rm -f -- "$key_file" "$fixture/proc/123/environ"
if MOCK_SAVED=1 bash "$fixture/repair.sh" restart; then
    echo 'Generated a replacement key for existing credentials' >&2
    exit 1
fi
[[ ! -e "$key_file" ]]
echo 'PASS: Xshell key provisioning, restart, patch dispatch, and existing credential protection'
