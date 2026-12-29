package com.ruoyi.system.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.core.domain.BaseEntity;

/** 线索动作预测对象 crm_project_forecast。 */
public class CrmProjectForecast extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;
    private String completeStatus;
    private String clueName;
    private String customerName;
    private String forecastAction;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private Date plannedActionDate;

    private String actionMethod;
    private String customerContact;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private Date actualCompleteDate;

    private String customerManager;
    private Long customerManagerUserId;
    private Long customerManagerDeptId;

    /** 仅用于返回 Excel 校验错误所在行，不落库。 */
    private Integer importRowNumber;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getCompleteStatus() { return completeStatus; }
    public void setCompleteStatus(String completeStatus) { this.completeStatus = completeStatus; }
    public String getClueName() { return clueName; }
    public void setClueName(String clueName) { this.clueName = clueName; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public String getForecastAction() { return forecastAction; }
    public void setForecastAction(String forecastAction) { this.forecastAction = forecastAction; }
    public Date getPlannedActionDate() { return plannedActionDate; }
    public void setPlannedActionDate(Date plannedActionDate) { this.plannedActionDate = plannedActionDate; }
    public String getActionMethod() { return actionMethod; }
    public void setActionMethod(String actionMethod) { this.actionMethod = actionMethod; }
    public String getCustomerContact() { return customerContact; }
    public void setCustomerContact(String customerContact) { this.customerContact = customerContact; }
    public Date getActualCompleteDate() { return actualCompleteDate; }
    public void setActualCompleteDate(Date actualCompleteDate) { this.actualCompleteDate = actualCompleteDate; }
    public String getCustomerManager() { return customerManager; }
    public void setCustomerManager(String customerManager) { this.customerManager = customerManager; }
    public Long getCustomerManagerUserId() { return customerManagerUserId; }
    public void setCustomerManagerUserId(Long customerManagerUserId) { this.customerManagerUserId = customerManagerUserId; }
    public Long getCustomerManagerDeptId() { return customerManagerDeptId; }
    public void setCustomerManagerDeptId(Long customerManagerDeptId) { this.customerManagerDeptId = customerManagerDeptId; }
    public Integer getImportRowNumber() { return importRowNumber; }
    public void setImportRowNumber(Integer importRowNumber) { this.importRowNumber = importRowNumber; }
}
