package com.ruoyi.system.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 周报更新日志对象 crm_weekly_update_log
 */
public class CrmWeeklyUpdateLog extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;

    /** 操作用户ID */
    private Long userId;

    /** 用户姓名 */
    private String userName;

    /** 模块类型 */
    private String moduleType;

    /** 周标识 yyyy-Wnn */
    private String weekKey;

    /** 本次更新涉及记录数 */
    private Integer recordCount;

    /** 是否有数据变化 */
    private Integer hasChange;

    /** 是否已显式提交本周数据(0未/1已) */
    private Integer submitted;

    /** 提交本周数据的时间 */
    private Date submitTime;

    /** 最近一次成功提交的推广任务状态；后续编辑回退提交标记时仍保留。 */
    private String promotionSnapshot;
    public String getPromotionSnapshot() { return promotionSnapshot; }
    public void setPromotionSnapshot(String value) { promotionSnapshot = value; }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    public String getUserName() { return userName; }
    public void setUserName(String userName) { this.userName = userName; }

    public String getModuleType() { return moduleType; }
    public void setModuleType(String moduleType) { this.moduleType = moduleType; }

    public String getWeekKey() { return weekKey; }
    public void setWeekKey(String weekKey) { this.weekKey = weekKey; }

    public Integer getRecordCount() { return recordCount; }
    public void setRecordCount(Integer recordCount) { this.recordCount = recordCount; }

    public Integer getHasChange() { return hasChange; }
    public void setHasChange(Integer hasChange) { this.hasChange = hasChange; }

    public Integer getSubmitted() { return submitted; }
    public void setSubmitted(Integer submitted) { this.submitted = submitted; }

    public Date getSubmitTime() { return submitTime; }
    public void setSubmitTime(Date submitTime) { this.submitTime = submitTime; }
}
