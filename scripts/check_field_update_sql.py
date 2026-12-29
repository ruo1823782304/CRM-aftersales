"""MYSQL_PWD required. Exercise actual mapper SQL using connection-local temporary tables only."""
import os
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
MAPPERS = ROOT / 'RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system'
lead = ET.parse(MAPPERS / 'CrmBusinessLeadMapper.xml').getroot()
bid = ET.parse(MAPPERS / 'CrmBidInfoMapper.xml').getroot()


def sql(tree, tag, name):
    return ''.join(tree.find(f"{tag}[@id='{name}']").itertext()).strip()


assert os.environ.get('MYSQL_PWD'), 'Set MYSQL_PWD for temporary-table checks'
parts = ['CREATE TEMPORARY TABLE crm_field_update_lead_check LIKE crm_db.crm_business_lead;']
values = dict(customerName="'检查客户'", customerRelationOwner="'检查责任人'", leadDisposition="'中标'",
              contractSigned="'否'", expectedSignDate="'2028-02-29 14:35:00'", expectedBidResultDate="'2028-02-29 16:20:00'", id='1')
for index in range(1, 4):
    values['leadNumber'] = f"'CHECK-{index}'"
    parts.append(re.sub(r'#\{(\w+)\}', lambda m: values.get(m[1], 'NULL'), sql(lead, 'insert', 'insert')) + ';')
values['leadNumber'] = "'CHECK-1'"
for method in ['updateAll', 'updateEditable']:
    parts.append(re.sub(r'#\{(\w+)\}', lambda m: values.get(m[1], 'NULL'), sql(lead, 'update', method)) + ';')
parts += ["UPDATE crm_business_lead SET expected_sign_date=NULL WHERE id=2;",
          "UPDATE crm_business_lead SET expected_bid_result_date=NULL WHERE id=3;",
          "SELECT CONCAT('date_values=',COUNT(*)) FROM crm_business_lead WHERE id=1 AND expected_sign_date='2028-02-29 14:35:00' AND expected_bid_result_date='2028-02-29 16:20:00';",
          sql(lead, 'select', 'selectExpectedSignDatesForRollover') + ';',
          sql(lead, 'update', 'clearUnsignedFill') + ';', sql(lead, 'update', 'clearExpectedSignDates') + ';',
          "SELECT CONCAT('cleared=',COUNT(*)) FROM crm_business_lead WHERE expected_sign_date IS NULL AND expected_bid_result_date IS NULL AND contract_signed IS NULL;"]
parts += ["CREATE TEMPORARY TABLE crm_completed_upload(id BIGINT, status VARCHAR(30), update_time DATETIME, create_time DATETIME);",
          "CREATE TEMPORARY TABLE crm_completed_data(upload_id BIGINT, sheet_type VARCHAR(40), data_json JSON);",
          "CREATE TEMPORARY TABLE crm_bid_info(id BIGINT, contract_signed VARCHAR(5), contract_no VARCHAR(100), customer_name VARCHAR(200), bid_amount DECIMAL(20,2));",
          "INSERT INTO crm_completed_upload VALUES(1,NULL,NOW(),NOW());",
          "INSERT INTO crm_bid_info VALUES(1,'是','HT','客户',300);"]
for sheet, code, name, customer_key in [('xinqian_work_order', '123', '同名产品', '客户名称'),
                                        ('xinqian_commerce', '456', '同名产品', '实际客户名称'),
                                        ('xinqian_commerce', '0123', '0123-同名产品', '客户名称')]:
    parts.append("INSERT INTO crm_completed_data VALUES(1,'%s',JSON_OBJECT('合同编号','HT','%s','客户','产品编码','%s','产品名称','%s','售卖金额','100'));"
                 % (sheet, customer_key, code, name))
parts.append(sql(bid, 'sql', 'bidProductCtes') + " SELECT CONCAT('products=',GROUP_CONCAT(product_name ORDER BY product_name)) FROM completed_products;")
parts[1:] = [part.replace('crm_business_lead', 'crm_field_update_lead_check') for part in parts[1:]]
result = subprocess.run(['mysql', '--host=localhost', '--user=root', '--database=crm_db', '--default-character-set=utf8mb4', '--batch', '--raw', '--skip-column-names'],
                        input='\n'.join(parts), text=True, encoding='utf-8', capture_output=True)
assert result.returncode == 0, result.stderr
for expected in ['date_values=1', 'cleared=3', 'products=0123-同名产品,0456-同名产品']:
    assert expected in result.stdout, (expected, result.stdout)
print('PASS: actual mapper INSERT/UPDATE, both date clears, old customer JSON and product-code grouping (temporary tables only).')
