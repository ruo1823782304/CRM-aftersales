#!/usr/bin/env bash
set -euo pipefail
umask 077

MYSQL="${MYSQL:-mysql}"
MYSQLDUMP="${MYSQLDUMP:-mysqldump}"
PYTHON="${PYTHON:-python3}"
MYSQL_CNF="${MYSQL_CNF:-/root/.my.cnf}"
DB_NAME="${CRM_DB_NAME:-crm_db}"
RUN_DIR="${CRM_RECOVERY_DIR:-/home/crm/recovery/change-20260715-20260830}"
JSON_FILE="$RUN_DIR/candidates.json"
BACKUP_DIR="${CRM_RECOVERY_BACKUP_DIR:-/home/crm/backups}"

die() { echo "ERROR: $*" >&2; exit 1; }
need() { command -v "$1" >/dev/null 2>&1 || die "缺少命令: $1"; }

[[ "$(id -u)" == 0 ]] || die "请使用 root 执行"
for command_name in "$MYSQL" "$MYSQLDUMP" "$PYTHON" gzip mktemp stat; do need "$command_name"; done
[[ -f "$MYSQL_CNF" ]] || die "MySQL 凭据文件不存在: $MYSQL_CNF"
[[ "$(stat -c '%a' "$MYSQL_CNF")" == 600 ]] || die "MySQL 凭据文件权限必须为 600: $MYSQL_CNF"
[[ -s "$JSON_FILE" ]] || die "候选载荷不存在，请先执行第一份脚本: $JSON_FILE"
[[ $# -gt 0 ]] || die "用法: $0 --all  或  $0 invoice:123 payment:456"

MODE="selected"
TOKENS=("$@")
if [[ "$1" == "--all" ]]; then
  [[ $# == 1 ]] || die "--all 不能与记录标识同时使用"
  MODE="all"
  TOKENS=()
  CONFIRM_TEXT="已部署修复并确认恢复全部"
else
  CONFIRM_TEXT="已部署修复并确认恢复指定记录"
fi

SELECTED_JSON="$(mktemp)"
PREFLIGHT_SQL="$(mktemp)"
RESTORE_SQL="$(mktemp)"
VERIFY_SQL="$(mktemp)"
trap 'rm -f "$SELECTED_JSON" "$PREFLIGHT_SQL" "$RESTORE_SQL" "$VERIFY_SQL"' EXIT

"$PYTHON" - "$JSON_FILE" "$SELECTED_JSON" "$MODE" "${TOKENS[@]}" <<'PY'
import json
import sys

source, target, mode = sys.argv[1:4]
requested = set(sys.argv[4:])
with open(source, encoding="utf-8") as handle:
    rows = json.load(handle)
available = {row["token"]: row for row in rows}
missing = sorted(requested - set(available))
if missing:
    raise SystemExit("候选清单中不存在: " + ", ".join(missing))
selected = rows if mode == "all" else [available[token] for token in sys.argv[4:]]
if not selected:
    raise SystemExit("没有选中任何候选记录")
for row in selected:
    values = row.get("values", [])
    if len(values) != 24 or row.get("table") not in ("crm_invoice_change", "crm_payment_change"):
        raise SystemExit("候选载荷结构异常: " + row.get("token", "未知"))
    if values[21] != "'待审批'" or values[4] != "'周芷若'":
        raise SystemExit("候选状态或负责人已偏离恢复范围: " + row["token"])
with open(target, "w", encoding="utf-8") as handle:
    json.dump(selected, handle, ensure_ascii=False, indent=2)
    handle.write("\n")
print("本次选择 {} 条：".format(len(selected)))
for row in selected:
    values = row["values"]
    print("  {}  客户={}  笔次={}  次数={}  删除时间={}".format(
        row["token"], values[2], values[5], values[7], row["deleted_time"]))
PY

echo
read -r -p "请输入“$CONFIRM_TEXT”后回车：" answer
[[ "$answer" == "$CONFIRM_TEXT" ]] || die "确认文字不匹配，已取消；生产库未修改"

"$PYTHON" - "$SELECTED_JSON" "$PREFLIGHT_SQL" <<'PY'
import json
import sys
with open(sys.argv[1], encoding="utf-8") as handle:
    rows = json.load(handle)
with open(sys.argv[2], "w", encoding="utf-8") as out:
    out.write("SET NAMES utf8mb4;\n")
    for row in rows:
        v = row["values"]
        out.write("""SELECT '{token}', CASE
WHEN EXISTS(SELECT 1 FROM `{table}` WHERE id={id_value}) THEN '主键冲突'
WHEN EXISTS(SELECT 1 FROM `{table}` WHERE customer_name <=> {customer} AND change_round <=> {round_value} AND change_count <=> {count_value}) THEN '业务唯一键冲突'
ELSE 'OK' END;
""".format(token=row["token"], table=row["table"], id_value=v[0], customer=v[2], round_value=v[5], count_value=v[7]))
PY

PREFLIGHT_RESULT="$("$MYSQL" --defaults-extra-file="$MYSQL_CNF" --batch --raw --skip-column-names "$DB_NAME" <"$PREFLIGHT_SQL")"
echo "$PREFLIGHT_RESULT"
if echo "$PREFLIGHT_RESULT" | awk -F '\t' '$2 != "OK" {bad=1} END {exit (bad || NR == 0) ? 0 : 1}'; then
  die "发现冲突，未备份、未恢复。请先处理冲突后重新执行"
fi

mkdir -p "$BACKUP_DIR"
BACKUP_FILE="$BACKUP_DIR/before-change-recovery-$(date '+%Y%m%d-%H%M%S').sql.gz"
"$MYSQLDUMP" --defaults-extra-file="$MYSQL_CNF" --single-transaction --skip-triggers \
  "$DB_NAME" crm_invoice_change crm_payment_change | gzip -c >"$BACKUP_FILE"
gzip -t "$BACKUP_FILE"
echo "恢复前两表备份：$BACKUP_FILE"

"$PYTHON" - "$SELECTED_JSON" "$RESTORE_SQL" "$VERIFY_SQL" <<'PY'
import json
import sys
with open(sys.argv[1], encoding="utf-8") as handle:
    rows = json.load(handle)
with open(sys.argv[2], "w", encoding="utf-8") as out:
    out.write("SET NAMES utf8mb4;\nSTART TRANSACTION;\n")
    for row in rows:
        columns = ",".join("`{}`".format(name) for name in row["columns"])
        out.write("INSERT INTO `{}` ({}) VALUES ({});\n".format(row["table"], columns, ",".join(row["values"])))
    out.write("COMMIT;\n")
with open(sys.argv[3], "w", encoding="utf-8") as out:
    out.write("SET NAMES utf8mb4;\n")
    for row in rows:
        source = "crm_invoice" if row["module"] == "invoice" else "crm_payment"
        source_fk = "invoice_id" if row["module"] == "invoice" else "payment_id"
        out.write("SELECT '{}', c.id, c.customer_name, c.responsible, c.status, IF(EXISTS(SELECT 1 FROM `{}` s WHERE s.id=c.`{}`),'是','否') FROM `{}` c WHERE c.id={};\n".format(
            row["token"], source, source_fk, row["table"], row["values"][0]))
    out.write("SELECT '当前开票待审批总数', COUNT(*) FROM crm_invoice_change WHERE status='待审批';\n")
    out.write("SELECT '当前回款待审批总数', COUNT(*) FROM crm_payment_change WHERE status='待审批';\n")
PY

if ! "$MYSQL" --defaults-extra-file="$MYSQL_CNF" "$DB_NAME" <"$RESTORE_SQL"; then
  die "恢复事务失败，连接退出已触发回滚；备份保留在 $BACKUP_FILE"
fi

RESULT_FILE="$RUN_DIR/recovery-result-$(date '+%Y%m%d-%H%M%S').tsv"
"$MYSQL" --defaults-extra-file="$MYSQL_CNF" --batch --raw --skip-column-names "$DB_NAME" <"$VERIFY_SQL" | tee "$RESULT_FILE"
echo "恢复完成；结果清单：$RESULT_FILE"
echo "请让周芷若与对应领导刷新页面，分别核对待审批列表和首页统计。"
