"""只读检查线索跟进 Mapper 与实际数据库列是否一致。需设置 MYSQL_PWD。"""
import os
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET


ROOT = Path(__file__).resolve().parents[1]


def query(sql: str) -> str:
    result = subprocess.run(
        ['mysql', '--host=127.0.0.1', '--user=root', '--database=crm_db',
         '--default-character-set=utf8mb4', '--batch', '--raw', '--skip-column-names'],
        input=sql, capture_output=True, text=True, encoding='utf-8',
    )
    if result.returncode:
        raise SystemExit(result.stderr.strip())
    return result.stdout


if __name__ == '__main__':
    if not os.environ.get('MYSQL_PWD'):
        raise SystemExit('请通过 MYSQL_PWD 提供本地数据库密码。')
    mapper = ET.parse(ROOT / 'RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmBusinessLeadMapper.xml').getroot()
    expected = {field.attrib['column'] for field in mapper.find("resultMap[@id='BusinessLeadResult']")}
    expected -= {'bid_linked', 'follow_up_status', 'unsigned_award_date'}  # SELECT 计算别名，不是物理列。
    actual = set(query("select COLUMN_NAME from information_schema.COLUMNS "
                       "where TABLE_SCHEMA=database() and TABLE_NAME='crm_business_lead'").splitlines())
    missing = expected - actual
    assert not missing, f"线索跟进数据库缺列：{', '.join(sorted(missing))}；请核对 02_crm_schema.sql 中对应的幂等迁移。"
    select = mapper.find("sql[@id='selectColumns']")
    for include in select.findall('include'):
        include.text = ''.join(mapper.find(f"sql[@id='{include.attrib['refid']}']").itertext()).replace('${alias}', '')
    sql = ''.join(select.itertext())
    query(sql + ' order by registration_date desc, id desc limit 0')
    query(sql + ' where id=-1 limit 0')
    print(f'Business lead schema check passed: {len(expected)} mapped columns; list, detail and export share a valid SELECT.')
