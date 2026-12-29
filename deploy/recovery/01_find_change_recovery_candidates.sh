#!/usr/bin/env bash
set -euo pipefail
umask 077

MYSQL="${MYSQL:-mysql}"
MYSQLBINLOG="${MYSQLBINLOG:-mysqlbinlog}"
PYTHON="${PYTHON:-python3}"
MYSQL_CNF="${MYSQL_CNF:-/root/.my.cnf}"
DB_NAME="${CRM_DB_NAME:-crm_db}"
BACKUP="${CRM_PREVIOUS_BACKUP:-/home/crm/backups/previous/database.sql.gz}"
RUN_DIR="${CRM_RECOVERY_DIR:-/home/crm/recovery/change-20260715-20260830}"
START_AT="2026-07-15 00:00:00"
STOP_AT="2026-08-31 00:00:00"
RESPONSIBLE="周芷若"
TEMP_DB=""

die() { echo "ERROR: $*" >&2; exit 1; }
need() { command -v "$1" >/dev/null 2>&1 || die "缺少命令: $1"; }

cleanup() {
  if [[ -n "$TEMP_DB" && "$TEMP_DB" =~ ^crm_recovery_scan_[0-9]+$ ]]; then
    "$MYSQL" --defaults-extra-file="$MYSQL_CNF" -e "DROP DATABASE IF EXISTS \`$TEMP_DB\`" >/dev/null 2>&1 || true
  fi
}
trap cleanup EXIT

write_parser() {
  local target="$1"
  cat >"$target" <<'PY'
#!/usr/bin/env python3
import argparse
import csv
import datetime as dt
import json
import os
import re
import subprocess
import sys
import tempfile

TABLES = {
    "crm_invoice_change": [
        "id", "invoice_id", "customer_name", "contract_name", "responsible",
        "change_round", "change_amount", "change_count", "first_invoice_time",
        "current_time", "changed_time", "cumulative_change_time", "change_reason",
        "approval_time", "approval_result", "approver_user_id", "approver_name",
        "approval_method", "approval_operator_user_id", "approval_operator_name",
        "approval_conclusion", "status", "create_time", "update_time",
    ],
    "crm_payment_change": [
        "id", "payment_id", "customer_name", "contract_name", "responsible",
        "change_round", "change_amount", "change_count", "first_payment_time",
        "current_time", "changed_time", "cumulative_change_time", "change_reason",
        "approval_time", "approval_result", "approver_user_id", "approver_name",
        "approval_method", "approval_operator_user_id", "approval_operator_name",
        "approval_conclusion", "status", "create_time", "update_time",
    ],
}


def plain(literal):
    if literal is None or literal.upper() == "NULL":
        return None
    if len(literal) >= 2 and literal[0] == "'" and literal[-1] == "'":
        body = literal[1:-1]
        out = []
        i = 0
        escapes = {"0": "\0", "b": "\b", "n": "\n", "r": "\r", "t": "\t", "Z": "\x1a"}
        while i < len(body):
            if body[i] == "\\" and i + 1 < len(body):
                i += 1
                out.append(escapes.get(body[i], body[i]))
            else:
                out.append(body[i])
            i += 1
        return "".join(out)
    return literal


def clean(value):
    return "" if value is None else str(value).replace("\t", " ").replace("\r", " ").replace("\n", " ")


def parse_time(line):
    match = re.match(r"^#(\d{6})\s+(\d{1,2}:\d{2}:\d{2})", line)
    if not match:
        return None
    return dt.datetime.strptime("20" + match.group(1) + " " + match.group(2), "%Y%m%d %H:%M:%S").strftime("%Y-%m-%d %H:%M:%S")


def parse_events(path):
    events = []
    timestamp = None
    table = None
    row = None

    def finish():
        nonlocal row
        if table and row:
            events.append({"table": table, "deleted_time": timestamp or "未知", "values": row})
        row = None

    with open(path, "r", encoding="utf-8", errors="replace") as source:
        for raw_line in source:
            line = raw_line.rstrip("\r\n")
            parsed_time = parse_time(line)
            if parsed_time:
                timestamp = parsed_time
                continue
            match = re.match(r"^### DELETE FROM `[^`]+`\.`(crm_(?:invoice|payment)_change)`", line)
            if match:
                finish()
                table = match.group(1)
                continue
            if line == "### WHERE":
                finish()
                row = {}
                continue
            match = re.match(r"^###\s+@(\d+)=(.*)$", line)
            if match and row is not None:
                value = match.group(2)
                marker = value.rfind(" /* ")
                if marker >= 0 and value.endswith(" */"):
                    value = value[:marker]
                row[int(match.group(1))] = value
    finish()
    return events


def mysql(args, database, sql):
    command = [args.mysql, "--defaults-extra-file=" + args.cnf, "--batch", "--raw", "--skip-column-names"]
    if database:
        command.append(database)
    command.extend(["-e", sql])
    return subprocess.check_output(command, text=True, encoding="utf-8", errors="replace").rstrip("\r\n")


def load_backup_rows(args, table, ids):
    if not args.fallback_db or not ids:
        return {}
    columns = TABLES[table]
    quoted = ",".join("QUOTE(`{}`)".format(column) for column in columns)
    id_list = ",".join(str(value) for value in sorted(ids))
    output = mysql(args, args.fallback_db, "SELECT {} FROM `{}` WHERE id IN ({})".format(quoted, table, id_list))
    rows = {}
    for line in output.splitlines():
        values = line.split("\t")
        if len(values) == len(columns):
            rows[int(plain(values[0]))] = values
    return rows


def validate_schema(args):
    for table, expected in TABLES.items():
        result = mysql(args, args.database, "SELECT GROUP_CONCAT(column_name ORDER BY ordinal_position) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='{}'".format(table))
        actual = result.split(",") if result else []
        if actual != expected:
            raise SystemExit("{} 当前结构与恢复脚本不一致，已停止。\n期望: {}\n实际: {}".format(table, ",".join(expected), ",".join(actual)))


def choose_rows(args, events):
    latest = {}
    partial_ids = {table: set() for table in TABLES}
    for event in events:
        raw_id = event["values"].get(1)
        value_id = plain(raw_id) if raw_id else None
        if value_id is None or not str(value_id).isdigit():
            continue
        key = (event["table"], int(value_id))
        if key not in latest or event["deleted_time"] >= latest[key]["deleted_time"]:
            latest[key] = event
        if len(event["values"]) < len(TABLES[event["table"]]):
            partial_ids[event["table"]].add(int(value_id))

    fallback = {table: load_backup_rows(args, table, ids) for table, ids in partial_ids.items()}
    candidates = []
    unresolved = []
    for (table, value_id), event in sorted(latest.items()):
        columns = TABLES[table]
        if len(event["values"]) == len(columns) and all(index in event["values"] for index in range(1, len(columns) + 1)):
            values = [event["values"][index] for index in range(1, len(columns) + 1)]
            evidence = "binlog完整前镜像"
        elif value_id in fallback[table]:
            values = fallback[table][value_id]
            evidence = "binlog删除ID+隔离备份前镜像"
        else:
            unresolved.append({"table": table, "id": value_id, "deleted_time": event["deleted_time"], "reason": "binlog前镜像不完整且备份中无此ID"})
            continue
        if clean(plain(values[4])).strip() != args.responsible or clean(plain(values[21])).strip() != "待审批":
            continue
        module = "invoice" if table == "crm_invoice_change" else "payment"
        token = "{}:{}".format(module, value_id)
        source_table = "crm_invoice" if module == "invoice" else "crm_payment"
        source_literal = values[1]
        source_exists = mysql(args, args.database, "SELECT IF(EXISTS(SELECT 1 FROM `{}` WHERE id={}), '是', '否')".format(source_table, source_literal))
        conflict_sql = """SELECT CASE
          WHEN EXISTS(SELECT 1 FROM `{table}` WHERE id={id_value}) THEN CONCAT('主键冲突，现有ID=', {id_value})
          WHEN EXISTS(SELECT 1 FROM `{table}` WHERE customer_name <=> {customer} AND change_round <=> {round_value} AND change_count <=> {count_value})
            THEN CONCAT('业务唯一键冲突，现有ID=', (SELECT id FROM `{table}` WHERE customer_name <=> {customer} AND change_round <=> {round_value} AND change_count <=> {count_value} LIMIT 1))
          ELSE '无冲突' END""".format(table=table, id_value=values[0], customer=values[2], round_value=values[5], count_value=values[7])
        conflict = mysql(args, args.database, conflict_sql)
        candidates.append({
            "token": token,
            "module": module,
            "table": table,
            "columns": columns,
            "values": values,
            "deleted_time": event["deleted_time"],
            "evidence": evidence,
            "source_exists": source_exists,
            "conflict": conflict,
        })
    if args.fallback_db:
        known = set(latest)
        for table in TABLES:
            output = mysql(args, None, "SELECT b.id FROM `{fallback}`.`{table}` b LEFT JOIN `{database}`.`{table}` c ON c.id=b.id WHERE b.responsible='周芷若' AND b.status='待审批' AND c.id IS NULL".format(
                fallback=args.fallback_db, database=args.database, table=table))
            for raw_id in output.splitlines():
                if raw_id.isdigit() and (table, int(raw_id)) not in known:
                    unresolved.append({"table": table, "id": int(raw_id), "deleted_time": "未知", "reason": "备份中存在且生产已无此ID，但缺少范围内binlog删除事件，不能证明删除时间"})
    return candidates, unresolved


def write_outputs(args, candidates, unresolved):
    with open(args.json, "w", encoding="utf-8") as target:
        json.dump(candidates, target, ensure_ascii=False, indent=2)
        target.write("\n")
    headers = ["选择标识", "模块", "原记录ID", "客户名称", "变更笔次", "变更金额", "变更次数", "变更后时间", "变更原因", "提交时间", "更新时间", "删除时间", "源数据仍存在", "冲突检查", "证据来源"]
    with open(args.tsv, "w", encoding="utf-8", newline="") as target:
        writer = csv.writer(target, delimiter="\t", lineterminator="\n")
        writer.writerow(headers)
        for item in candidates:
            values = item["values"]
            writer.writerow([
                item["token"], "开票变更" if item["module"] == "invoice" else "回款变更",
                clean(plain(values[0])), clean(plain(values[2])), clean(plain(values[5])),
                clean(plain(values[6])), clean(plain(values[7])), clean(plain(values[10])),
                clean(plain(values[12])), clean(plain(values[22])), clean(plain(values[23])),
                item["deleted_time"], item["source_exists"], item["conflict"], item["evidence"],
            ])
    with open(args.unresolved, "w", encoding="utf-8", newline="") as target:
        writer = csv.writer(target, delimiter="\t", lineterminator="\n")
        writer.writerow(["表", "原记录ID", "删除时间", "未列入原因"])
        for item in unresolved:
            writer.writerow([item["table"], item["id"], item["deleted_time"], item["reason"]])


def self_test():
    assert plain("'周\\n芷若'") == "周\n芷若"
    assert plain("NULL") is None
    assert clean("a\tb\nc") == "a b c"
    values = ["1", "9", "'客户A'", "'合同A'", "'周芷若'", "'第一笔'", "'100.00'", "'2'"]
    values += ["NULL", "NULL", "'2026-08-01'", "'17天'", "'延期原因'"]
    values += ["NULL", "''", "NULL", "''", "''", "NULL", "''", "''", "'待审批'", "'2026-07-20 10:00:00'", "'2026-07-20 11:00:00'"]
    sample = ["#260727 17:34:56 server id 1 end_log_pos 1", "### DELETE FROM `crm_db`.`crm_invoice_change`", "### WHERE"]
    sample += ["###   @{}={} /* meta */".format(index, value) for index, value in enumerate(values, 1)]
    with tempfile.NamedTemporaryFile("w", encoding="utf-8", delete=False) as handle:
        handle.write("\n".join(sample) + "\n")
        path = handle.name
    try:
        events = parse_events(path)
    finally:
        os.unlink(path)
    assert len(events) == 1
    assert events[0]["deleted_time"] == "2026-07-27 17:34:56"
    assert plain(events[0]["values"][5]) == "周芷若"
    assert plain(events[0]["values"][22]) == "待审批"
    print("self-test: OK")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("command", choices=["probe", "build", "self-test"])
    parser.add_argument("--input")
    parser.add_argument("--json")
    parser.add_argument("--tsv")
    parser.add_argument("--unresolved")
    parser.add_argument("--mysql", default="mysql")
    parser.add_argument("--cnf", default="/root/.my.cnf")
    parser.add_argument("--database", default="crm_db")
    parser.add_argument("--fallback-db")
    parser.add_argument("--responsible", default="周芷若")
    args = parser.parse_args()
    if args.command == "self-test":
        self_test()
        return
    events = parse_events(args.input)
    if args.command == "probe":
        print(sum(1 for event in events if len(event["values"]) < len(TABLES[event["table"]])))
        return
    validate_schema(args)
    candidates, unresolved = choose_rows(args, events)
    write_outputs(args, candidates, unresolved)
    print("候选记录数: {}；证据不完整且未列入数: {}".format(len(candidates), len(unresolved)))


if __name__ == "__main__":
    main()
PY
  chmod 700 "$target"
}

if [[ "${1:-}" == "--self-test" ]]; then
  need "$PYTHON"
  test_dir="$(mktemp -d)"
  trap 'rm -rf "$test_dir"' EXIT
  write_parser "$test_dir/parser.py"
  "$PYTHON" "$test_dir/parser.py" self-test
  exit 0
fi

[[ "$(id -u)" == 0 ]] || die "请使用 root 执行"
for command_name in "$MYSQL" "$MYSQLBINLOG" "$PYTHON" gzip awk sed stat; do need "$command_name"; done
[[ -f "$MYSQL_CNF" ]] || die "MySQL 凭据文件不存在: $MYSQL_CNF"
[[ "$(stat -c '%a' "$MYSQL_CNF")" == 600 ]] || die "MySQL 凭据文件权限必须为 600: $MYSQL_CNF"
[[ ! -e "$RUN_DIR" ]] || die "结果目录已存在，请先改名保留后再重跑: $RUN_DIR"
mkdir -p "$RUN_DIR"
PARSER="$RUN_DIR/parse_candidates.py"
DELETES="$RUN_DIR/deleted_rows.txt"
META="$RUN_DIR/scan_meta.txt"
write_parser "$PARSER"

"$MYSQL" --defaults-extra-file="$MYSQL_CNF" "$DB_NAME" -e 'SELECT 1' >/dev/null
mapfile -t BINLOG_NAMES < <("$MYSQL" --defaults-extra-file="$MYSQL_CNF" --batch --skip-column-names -e 'SHOW BINARY LOGS' | awk '{print $1}')
[[ ${#BINLOG_NAMES[@]} -gt 0 ]] || die "生产库没有可读取的 binlog"
BINLOG_BASE="$("$MYSQL" --defaults-extra-file="$MYSQL_CNF" --batch --skip-column-names -e "SELECT @@global.log_bin_basename")"
BINLOG_DIR="$(dirname "$BINLOG_BASE")"
BINLOG_FILES=()
for name in "${BINLOG_NAMES[@]}"; do
  [[ -r "$BINLOG_DIR/$name" ]] && BINLOG_FILES+=("$BINLOG_DIR/$name")
done
[[ ${#BINLOG_FILES[@]} -gt 0 ]] || die "binlog 文件不可读: $BINLOG_DIR"

ROW_IMAGE="$("$MYSQL" --defaults-extra-file="$MYSQL_CNF" --batch --skip-column-names -e 'SELECT @@global.binlog_row_image')"
TIME_ZONE="$("$MYSQL" --defaults-extra-file="$MYSQL_CNF" --batch --skip-column-names -e "SELECT CONCAT(@@system_time_zone, '/', @@session.time_zone)")"
FIRST_EVENT="$("$MYSQLBINLOG" --stop-position=65536 "${BINLOG_FILES[0]}" 2>/dev/null | awk '/^#[0-9]{6} +[0-9]{1,2}:[0-9]{2}:[0-9]{2}/{print; exit}' || true)"
FIRST_AVAILABLE_AT="$(echo "$FIRST_EVENT" | awk '{d=substr($1,2); if (length(d)==6) printf "20%s-%s-%s %s", substr(d,1,2), substr(d,3,2), substr(d,5,2), $2}')"
COVERAGE_INCOMPLETE=0
if [[ -z "$FIRST_AVAILABLE_AT" || "$FIRST_AVAILABLE_AT" > "$START_AT" ]]; then
  COVERAGE_INCOMPLETE=1
fi
{
  echo "扫描时间=$(date '+%F %T %z')"
  echo "范围=$START_AT（含）至 $STOP_AT（不含）"
  echo "负责人=$RESPONSIBLE"
  echo "数据库=$DB_NAME"
  echo "时区=$TIME_ZONE"
  echo "当前binlog_row_image=$ROW_IMAGE"
  echo "最早可用binlog=${BINLOG_NAMES[0]}"
  echo "最早可见事件=$FIRST_EVENT"
  echo "最晚可用binlog=${BINLOG_NAMES[${#BINLOG_NAMES[@]}-1]}"
  if ((COVERAGE_INCOMPLETE)); then
    echo "binlog覆盖=不完整或无法确认；备份只能补充比对，不能猜测删除时间"
  else
    echo "binlog覆盖=起始时间已覆盖"
  fi
} >"$META"

"$MYSQLBINLOG" --base64-output=DECODE-ROWS -vv --database="$DB_NAME" \
  --start-datetime="$START_AT" --stop-datetime="$STOP_AT" "${BINLOG_FILES[@]}" \
  | awk '
      /^#[0-9]{6} +[0-9]{1,2}:[0-9]{2}:[0-9]{2}/ { stamp=$0; next }
      /^### DELETE FROM `[^`]+`\.`crm_invoice_change`/ || /^### DELETE FROM `[^`]+`\.`crm_payment_change`/ {
        if (stamp != "") print stamp
        keep=1; print; next
      }
      keep && /^###/ { print; next }
      keep { keep=0 }
    ' >"$DELETES"

PARTIAL_COUNT="$("$PYTHON" "$PARSER" probe --input "$DELETES")"
FALLBACK_ARGS=()
if [[ "$PARTIAL_COUNT" -gt 0 || "$COVERAGE_INCOMPLETE" -eq 1 ]]; then
  if [[ -r "$BACKUP" ]] && gzip -t "$BACKUP"; then
    TEMP_DB="crm_recovery_scan_$$"
    "$MYSQL" --defaults-extra-file="$MYSQL_CNF" -e "CREATE DATABASE \`$TEMP_DB\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci"
    # 只提取两张变更表，避免把备份中的事件、存储过程或其他业务表导入临时库。
    gzip -dc "$BACKUP" | awk '
      /^-- Table structure for table `crm_invoice_change`/ {keep=1}
      /^-- Table structure for table `crm_payment_change`/ {keep=1}
      keep {print}
      keep && /^UNLOCK TABLES;/ {keep=0}
    ' | "$MYSQL" --defaults-extra-file="$MYSQL_CNF" "$TEMP_DB"
    IMPORTED_TABLES="$("$MYSQL" --defaults-extra-file="$MYSQL_CNF" --batch --skip-column-names -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$TEMP_DB' AND table_name IN ('crm_invoice_change','crm_payment_change')")"
    [[ "$IMPORTED_TABLES" == 2 ]] || die "隔离备份中未完整找到两张变更表"
    FALLBACK_ARGS=(--fallback-db "$TEMP_DB")
    echo "隔离备份补证=已使用 $BACKUP（临时库退出时自动删除）" >>"$META"
  else
    echo "隔离备份补证=不可用；前镜像不完整数=$PARTIAL_COUNT，binlog覆盖不完整=$COVERAGE_INCOMPLETE" >>"$META"
  fi
else
  echo "隔离备份补证=无需使用" >>"$META"
fi

"$PYTHON" "$PARSER" build --input "$DELETES" \
  --json "$RUN_DIR/candidates.json" --tsv "$RUN_DIR/candidates.tsv" \
  --unresolved "$RUN_DIR/unresolved.tsv" --mysql "$MYSQL" --cnf "$MYSQL_CNF" \
  --database "$DB_NAME" --responsible "$RESPONSIBLE" "${FALLBACK_ARGS[@]}"

echo
echo "候选清单：$RUN_DIR/candidates.tsv"
echo "扫描说明：$META"
echo "未列入记录：$RUN_DIR/unresolved.tsv"
echo "本脚本未生成 INSERT，未修改 $DB_NAME 中任何表。"
if ((COVERAGE_INCOMPLETE)); then
  echo "警告：binlog 未完整覆盖起始时间；unresolved.tsv 中的备份差异没有可靠删除时间，不会进入恢复候选。"
fi
echo
if command -v column >/dev/null 2>&1; then
  column -s $'\t' -t "$RUN_DIR/candidates.tsv"
else
  cat "$RUN_DIR/candidates.tsv"
fi
