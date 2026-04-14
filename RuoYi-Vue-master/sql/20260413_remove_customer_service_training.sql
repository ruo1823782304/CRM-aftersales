-- 仅删除客户服务模块的产品培训频次字段，其他服务类型字段不变。
SET @training_freq_exists := (
    SELECT COUNT(*)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'crm_customer_service'
      AND COLUMN_NAME = 'training_freq'
);

SET @drop_training_freq_sql := IF(
    @training_freq_exists > 0,
    'ALTER TABLE crm_customer_service DROP COLUMN training_freq',
    'SELECT ''crm_customer_service.training_freq already removed'''
);

PREPARE drop_training_freq_stmt FROM @drop_training_freq_sql;
EXECUTE drop_training_freq_stmt;
DEALLOCATE PREPARE drop_training_freq_stmt;
