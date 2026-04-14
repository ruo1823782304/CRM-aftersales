package com.ruoyi.system.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 周报汇总快照对象 crm_weekly_snapshot
 */
public class CrmWeeklySnapshot extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;

    /** 周标识 */
    private String weekKey;

    /** 汇总人用户ID */
    private Long creatorId;

    /** 汇总人姓名 */
    private String creatorName;

    /** 部门ID */
    private Long deptId;

    /** 状态 */
    private String status;

    /** 提交给谁 */
    private Long submitToId;

    /** 提交时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date submitTime;

    /** 生成的Excel文件路径 */
    private String filePath;

    /** 汇总统计数据JSON */
    private String summaryJson;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getWeekKey() { return weekKey; }
    public void setWeekKey(String weekKey) { this.weekKey = weekKey; }

    public Long getCreatorId() { return creatorId; }
    public void setCreatorId(Long creatorId) { this.creatorId = creatorId; }

    public String getCreatorName() { return creatorName; }
    public void setCreatorName(String creatorName) { this.creatorName = creatorName; }

    public Long getDeptId() { return deptId; }
    public void setDeptId(Long deptId) { this.deptId = deptId; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public Long getSubmitToId() { return submitToId; }
    public void setSubmitToId(Long submitToId) { this.submitToId = submitToId; }

    public Date getSubmitTime() { return submitTime; }
    public void setSubmitTime(Date submitTime) { this.submitTime = submitTime; }

    public String getFilePath() { return filePath; }
    public void setFilePath(String filePath) { this.filePath = filePath; }

    public String getSummaryJson() { return summaryJson; }
    public void setSummaryJson(String summaryJson) { this.summaryJson = summaryJson; }
}
