#!/usr/bin/env bash
# Paste the entire file into Xshell, or run: bash xshell-repair.sh [VERSION|restart]
crm_xshell_sudo=()
(( EUID == 0 )) || crm_xshell_sudo=(sudo)
"${crm_xshell_sudo[@]}" bash -s -- "${1:-}" <<'CRM_XSHELL_REPAIR'
set -euo pipefail
previous_umask=$(umask)
umask 077

service=crm-backend
update_home=/home/crm/update
env_file=/etc/crm-agent-key.env
drop_in=/etc/systemd/system/crm-backend.service.d/99-crm-agent-key.conf
health_url=http://127.0.0.1:8080/captchaImage
die() { printf 'ERROR: %s\n' "$*" >&2; exit 1; }
valid_key() { [[ "$1" =~ ^[A-Za-z0-9+/]{43}=?$ ]]; }
running_key() {
    local pid
    pid=$(systemctl show -p MainPID "$service")
    pid=${pid#MainPID=}
    if [[ "$pid" =~ ^[1-9][0-9]*$ && -r "/proc/$pid/environ" ]]; then
        tr '\0' '\n' < "/proc/$pid/environ" | sed -n 's/^CRM_AGENT_KEY_ENCRYPTION=//p'
    fi
}

version=$1
if [[ -z "$version" ]]; then
    read -r -p 'Patch version (YYYYMMDD-NN), or Enter to configure the key and restart only: ' version </dev/tty
fi
archive=
if [[ -n "$version" && "$version" != restart ]]; then
    [[ "$version" =~ ^[0-9]{8}-[0-9]{2}$ ]] || die 'Invalid patch version.'
    archive="$update_home/inbox/patch-$version.tar.gz"
    [[ -r "$archive" && -r "$update_home/apply-patch.sh" ]] || die "Patch or installer missing: $archive"
fi
systemctl cat "$service" >/dev/null || die "Missing systemd service: $service"
exec 9>/run/lock/crm-xshell-repair.lock
flock -n 9 || die 'Another CRM repair is in progress.'

key=$(running_key)
file_key=
for existing in "$env_file" /etc/crm-agent.env; do
    [[ -f "$existing" ]] || continue
    file_key=$(sed -nE 's/^[[:space:]]*CRM_AGENT_KEY_ENCRYPTION=["'\'']?([A-Za-z0-9+/=]+)["'\'']?[[:space:]]*$/\1/p' "$existing" | tail -n 1)
    if valid_key "$file_key"; then break; fi
done
if valid_key "$key" && valid_key "$file_key" && [[ "${key%=}" != "${file_key%=}" ]]; then
    die 'The running service and the key file disagree. Restore the original deployment key before proceeding.'
fi
if ! valid_key "$key"; then key=$file_key; fi
if ! valid_key "$key"; then
    mysql_auth=(--defaults-extra-file=/root/.my.cnf)
    mysql_input=/dev/null
    if [[ ! -r /root/.my.cnf ]]; then
        mysql_auth=(--user=root --password)
        mysql_input=/dev/tty
    fi
    saved=$(mysql "${mysql_auth[@]}" --batch --skip-column-names crm_db -e "
        SET @q = IF(EXISTS(SELECT 1 FROM information_schema.tables
            WHERE table_schema = DATABASE() AND table_name = 'ai_agent_model'),
            'SELECT EXISTS(SELECT 1 FROM ai_agent_model WHERE LENGTH(encrypted_key) > 0)', 'SELECT 0');
        PREPARE q FROM @q; EXECUTE q; DEALLOCATE PREPARE q;" <"$mysql_input")
    case "$saved" in
        0) key=$(openssl rand -base64 32) ;;
        1) read -r -s -p 'Enter the original CRM_AGENT_KEY_ENCRYPTION (input hidden): ' key </dev/tty ||
               die 'Existing model credentials require the original deployment key.'
           printf '\n' ;;
        *) die 'Unable to verify whether model credentials already exist.' ;;
    esac
fi
valid_key "$key" || die 'A Base64-encoded 32-byte deployment key is required.'

mkdir -p "$(dirname "$drop_in")"
tmp_key=$(mktemp /etc/.crm-agent-key.XXXXXX)
trap 'rm -f -- "$tmp_key"' EXIT
printf 'CRM_AGENT_KEY_ENCRYPTION=%s\n' "$key" > "$tmp_key"
mv -f -- "$tmp_key" "$env_file"
printf '[Service]\nEnvironmentFile=%s\n' "$env_file" > "$drop_in"
systemctl daemon-reload
umask "$previous_umask"

if [[ -n "$archive" ]]; then
    CRM_PATCH_ASSUME_YES=1 bash "$update_home/apply-patch.sh" "$archive" </dev/null
else
    systemctl restart "$service"
fi

for ((attempt=0; attempt<60; attempt++)); do
    if systemctl is-active --quiet "$service" && curl -fsS --max-time 3 "$health_url" >/dev/null 2>&1; then
        loaded_key=$(running_key)
        [[ "${loaded_key%=}" == "${key%=}" ]] || die 'The restarted backend did not load the deployment key. Check the service environment overrides.'
        printf 'CRM backend is healthy and the deployment key is loaded.\n'
        exit 0
    fi
    sleep 2
done
die 'CRM health check timed out. Run: journalctl -u crm-backend -n 100 --no-pager'
CRM_XSHELL_REPAIR
