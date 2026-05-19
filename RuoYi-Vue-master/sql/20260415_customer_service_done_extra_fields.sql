-- 客户服务已完成：新增“回访邮件反馈时间”和“遗留事项”
-- 执行前请确认 crm_customer_service_done 表中尚未存在同名字段。

ALTER TABLE crm_customer_service_done
    ADD COLUMN visit_email_feedback_time date NULL COMMENT '回访邮件反馈时间' AFTER contact,
    ADD COLUMN remaining_issues varchar(1000) NULL COMMENT '遗留事项' AFTER visit_email_feedback_time;
