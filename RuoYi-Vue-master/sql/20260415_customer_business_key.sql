-- Customer Management business key.
-- Keep the numeric id as the physical primary key because other tables may
-- reference crm_customer.id. Enforce the import key by a unique index instead:
--   customer_name + product_module

ALTER TABLE crm_customer
    MODIFY product_module varchar(200) NOT NULL DEFAULT '' COMMENT '产品模块';

SET @index_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'crm_customer'
      AND index_name = 'uk_crm_customer_name_module'
);

SET @ddl := IF(
    @index_exists = 0,
    'ALTER TABLE crm_customer ADD UNIQUE KEY uk_crm_customer_name_module (customer_name, product_module)',
    'SELECT ''uk_crm_customer_name_module already exists'''
);

PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
