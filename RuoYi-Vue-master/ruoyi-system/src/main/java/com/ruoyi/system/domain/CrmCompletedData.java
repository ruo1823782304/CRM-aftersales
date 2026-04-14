package com.ruoyi.system.domain;

import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 已完成数据明细对象 crm_completed_data
 */
public class CrmCompletedData extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;

    /** 关联上传记录ID */
    private Long uploadId;

    /** 批次号 */
    private String batchNo;

    /** 表类型 */
    private String sheetType;

    /** 行号 */
    private Integer rowIndex;

    /** 行数据JSON */
    private String dataJson;

    /** 客服专员(冗余) */
    private String responsible;
    /** 负责人用户ID */
    private Long responsibleUserId;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getUploadId() { return uploadId; }
    public void setUploadId(Long uploadId) { this.uploadId = uploadId; }

    public String getBatchNo() { return batchNo; }
    public void setBatchNo(String batchNo) { this.batchNo = batchNo; }

    public String getSheetType() { return sheetType; }
    public void setSheetType(String sheetType) { this.sheetType = sheetType; }

    public Integer getRowIndex() { return rowIndex; }
    public void setRowIndex(Integer rowIndex) { this.rowIndex = rowIndex; }

    public String getDataJson() { return dataJson; }
    public void setDataJson(String dataJson) { this.dataJson = dataJson; }

    public String getResponsible() { return responsible; }
    public void setResponsibleUserId(Long responsibleUserId) { this.responsibleUserId = responsibleUserId; }
    public Long getResponsibleUserId() { return responsibleUserId; }
    public void setResponsible(String responsible) { this.responsible = responsible; }
}
