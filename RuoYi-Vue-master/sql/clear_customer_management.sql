-- Clear Customer Management data only.
-- Affected tables:
--   1. crm_user_customer: user/customer assignment relations
--   2. crm_customer: customer management master data
--
-- This script intentionally does NOT delete customer service/care tables:
--   crm_customer_service
--   crm_customer_service_done
--   crm_customer_service_anomaly

START TRANSACTION;

DELETE FROM crm_user_customer;
DELETE FROM crm_customer;

COMMIT;

ALTER TABLE crm_customer AUTO_INCREMENT = 1;
