package com.ruoyi.system.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 任务到期弹窗提醒设置对象 crm_dispatch_alert_snooze
 */
public class CrmDispatchAlertSnooze extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;

    /** 用户ID */
    private Long userId;

    /** 任务来源(新签/客户服务/补丁) */
    private String source;

    /** 在此日期之前不弹该来源的框 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private Date snoozeUntil;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }

    public Date getSnoozeUntil() { return snoozeUntil; }
    public void setSnoozeUntil(Date snoozeUntil) { this.snoozeUntil = snoozeUntil; }
}
