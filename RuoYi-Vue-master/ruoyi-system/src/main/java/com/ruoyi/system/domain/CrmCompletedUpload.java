package com.ruoyi.system.domain;

import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 已完成数据上传记录对象 crm_completed_upload
 */
public class CrmCompletedUpload extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;

    /** 上传者用户ID */
    private Long uploaderId;

    /** 上传者姓名 */
    private String uploaderName;

    /** 部门ID */
    private Long deptId;

    /** 批次号 */
    private String batchNo;

    /** 原始文件名 */
    private String fileName;

    /** 状态 */
    private String status;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getUploaderId() { return uploaderId; }
    public void setUploaderId(Long uploaderId) { this.uploaderId = uploaderId; }

    public String getUploaderName() { return uploaderName; }
    public void setUploaderName(String uploaderName) { this.uploaderName = uploaderName; }

    public Long getDeptId() { return deptId; }
    public void setDeptId(Long deptId) { this.deptId = deptId; }

    public String getBatchNo() { return batchNo; }
    public void setBatchNo(String batchNo) { this.batchNo = batchNo; }

    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}
