#!/usr/bin/env bash
set -euo pipefail
umask 077

db="${CRM_DB_NAME:-crm_db}"
service="${CRM_SERVICE:-crm-backend}"
mysql_cnf="${MYSQL_CNF:-/root/.my.cnf}"
env_file=/etc/crm-agent-read.env

[[ "$(id -u)" == 0 ]] || { echo '请在生产服务器以 root 运行。' >&2; exit 1; }
[[ "$db" =~ ^[A-Za-z0-9_]+$ && "$service" =~ ^[A-Za-z0-9_-]+$ ]] || exit 1
systemctl cat "$service.service" >/dev/null

tmp_dir="$(mktemp -d)"
trap 'rm -f "$tmp_dir/root.cnf" "$tmp_dir/reader.cnf"; rmdir "$tmp_dir"' EXIT
if [[ ! -r "$mysql_cnf" ]]; then
  read -r -s -p 'MySQL root 密码（输入时不回显）: ' root_password
  printf '\n'
  root_password="${root_password//\\/\\\\}"
  root_password="${root_password//\"/\\\"}"
  mysql_cnf="$tmp_dir/root.cnf"
  printf '[client]\nuser=root\npassword="%s"\n' "$root_password" > "$mysql_cnf"
  unset root_password
fi

admin=(mysql --defaults-file="$mysql_cnf" --host=127.0.0.1 --port=3306 --batch --raw --skip-column-names "$db")
tables="$("${admin[@]}" -e "
  SELECT 1 FROM ai_agent_session LIMIT 0;
  SELECT TABLE_NAME FROM information_schema.TABLES
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_TYPE='BASE TABLE'
    AND (LEFT(TABLE_NAME,4)='crm_' OR TABLE_NAME IN ('sys_dict_type','sys_dict_data'))
  ORDER BY TABLE_NAME;
")"
[[ -n "$tables" ]] || { echo '未找到可授权的 CRM 业务表。' >&2; exit 1; }

jdbc="jdbc:mysql://127.0.0.1:3306/$db"
password_pattern='^[a-f0-9]{64}(AaBbCcDd!@%_)?$'
if [[ -e "$env_file" ]]; then
  chmod 600 "$env_file"
  reader="$(sed -n 's/^CRM_AGENT_READ_USER=//p' "$env_file")"
  reader_password="$(sed -n 's/^CRM_AGENT_READ_PASSWORD=//p' "$env_file")"
  if [[ ! "$reader" =~ ^crm_agent_ro_[a-f0-9]{12}$ || ! "$reader_password" =~ $password_pattern ]] ||
     ! grep -Fxq "CRM_AGENT_READ_JDBC_URL=$jdbc" "$env_file"; then
    echo "现有 $env_file 与目标库不匹配，请先核对服务配置。" >&2
    exit 1
  fi
else
  reader="crm_agent_ro_$(openssl rand -hex 6)"
fi

account_exists="$("${admin[@]}" -e "SELECT COUNT(*) FROM mysql.user WHERE User='$reader' AND Host='localhost'")"
if [[ "$account_exists" == 0 ]]; then
  reader_password="$(openssl rand -hex 32)AaBbCcDd!@%_"
  printf 'CRM_AGENT_READ_JDBC_URL=%s\nCRM_AGENT_READ_USER=%s\nCRM_AGENT_READ_PASSWORD=%s\n' \
    "$jdbc" "$reader" "$reader_password" > "$env_file"
  printf "CREATE USER IF NOT EXISTS '%s'@'localhost' IDENTIFIED BY '%s';\n" \
    "$reader" "$reader_password" | "${admin[@]}"
elif [[ ! -e "$env_file" ]]; then
  echo '生成的 Agent 账号已存在，请重新运行脚本。' >&2
  exit 1
fi

{
  while IFS= read -r table; do
    [[ "$table" =~ ^(crm_[A-Za-z0-9_]+|sys_dict_type|sys_dict_data)$ ]] || exit 1
    printf "GRANT SELECT ON \`%s\`.\`%s\` TO '%s'@'localhost';\n" "$db" "$table" "$reader"
  done <<< "$tables"
} | "${admin[@]}"

printf '[client]\nuser=%s\npassword="%s"\n' "$reader" "$reader_password" > "$tmp_dir/reader.cnf"
unset reader_password
reader_client=(mysql --defaults-file="$tmp_dir/reader.cnf" --host=127.0.0.1 --port=3306 --batch --raw --skip-column-names "$db")
grants="$("${reader_client[@]}" -e 'SHOW GRANTS; SELECT 1 FROM crm_completed_data LIMIT 0;')"
usage_pattern='^GRANT USAGE ON \*\.\* TO .+$'
select_pattern="^GRANT SELECT ON \`$db\`\.\`(crm_[A-Za-z0-9_]+|sys_dict_type|sys_dict_data)\` TO .+$"
while IFS= read -r grant; do
  if [[ "$grant" == *'WITH GRANT OPTION'* ]] || [[ ! "$grant" =~ $usage_pattern && ! "$grant" =~ $select_pattern ]]; then
    echo 'Agent 数据库账号存在预期之外的权限，未启用该配置。' >&2
    exit 1
  fi
done <<< "$grants"

drop_in="/etc/systemd/system/$service.service.d"
mkdir -p "$drop_in"
printf '[Service]\nEnvironmentFile=%s\n' "$env_file" > "$drop_in/99-crm-agent-read.conf"
systemctl daemon-reload
echo "已验证 Agent 只读连接。发布时重启 $service，随后在 AI 数据核查中重试。"
