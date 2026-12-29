package com.ruoyi.system.domain;

import java.math.BigDecimal;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/** 市场推广：字段顺序、表头和下拉选项同时用于模板与导出。 */
public class CrmMarketPromotion extends BaseEntity
{
    private static final long serialVersionUID = 1L;
    public static final String[] FIELDS = { "promotionProduct", "institutionName", "institutionNature", "serviceManager", "contactDepartment", "departmentHead", "headPhone", "contactPerson", "contactPhone", "hasContact", "followDates", "followProgress", "hasSystem", "systemVendor", "customerIntention", "painPoints", "nextPlan", "communicationCount", "leadNumber" };
    private Long id;
    private Long responsibleUserId;

    @Excel(name = "推广产品", sort = 1)
    private String promotionProduct;

    @Excel(name = "机构名称", sort = 2)
    private String institutionName;

    @Excel(name = "机构性质", sort = 3)
    private String institutionNature;

    @Excel(name = "客户经理", sort = 4)
    private String serviceManager;

    @Excel(name = "对接部门", sort = 5)
    private String contactDepartment;

    @Excel(name = "部门负责人", sort = 6)
    private String departmentHead;

    @Excel(name = "负责人手机", sort = 7)
    private String headPhone;

    @Excel(name = "联系人", sort = 8)
    private String contactPerson;

    @Excel(name = "联系人手机", sort = 9)
    private String contactPhone;

    @Excel(name = "是否加上联系方式", sort = 10, combo = { "是", "否" })
    private String hasContact;

    @Excel(name = "跟进时间", sort = 11)
    private String followDates;

    @Excel(name = "跟进进度", sort = 12)
    private String followProgress;

    @Excel(name = "是否有系统", sort = 13, combo = { "是", "否" })
    private String hasSystem;

    @Excel(name = "系统厂商", sort = 14)
    private String systemVendor;

    @Excel(name = "客户意向", sort = 15, combo = { "有意向", "无意向", "不确定", "未联系上", "已离职" })
    private String customerIntention;

    @Excel(name = "目前痛点", sort = 16)
    private String painPoints;

    @Excel(name = "后续计划\n（如何接触，如何跟进）", sort = 17)
    private String nextPlan;

    @Excel(name = "沟通次数", sort = 18, cellType = Excel.ColumnType.NUMERIC)
    private BigDecimal communicationCount;

    @Excel(name = "是否产生线索", sort = 19)
    private String leadNumber;

    public String getLeadNumber() { return leadNumber; }
    public void setLeadNumber(String leadNumber) { this.leadNumber = leadNumber; }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getResponsibleUserId() { return responsibleUserId; }
    public void setResponsibleUserId(Long responsibleUserId) { this.responsibleUserId = responsibleUserId; }

    public String getPromotionProduct() { return promotionProduct; }
    public void setPromotionProduct(String promotionProduct) { this.promotionProduct = promotionProduct; }

    public String getInstitutionName() { return institutionName; }
    public void setInstitutionName(String institutionName) { this.institutionName = institutionName; }

    public String getInstitutionNature() { return institutionNature; }
    public void setInstitutionNature(String institutionNature) { this.institutionNature = institutionNature; }

    public String getServiceManager() { return serviceManager; }
    public void setServiceManager(String serviceManager) { this.serviceManager = serviceManager; }

    public String getContactDepartment() { return contactDepartment; }
    public void setContactDepartment(String contactDepartment) { this.contactDepartment = contactDepartment; }

    public String getDepartmentHead() { return departmentHead; }
    public void setDepartmentHead(String departmentHead) { this.departmentHead = departmentHead; }

    public String getHeadPhone() { return headPhone; }
    public void setHeadPhone(String headPhone) { this.headPhone = headPhone; }

    public String getContactPerson() { return contactPerson; }
    public void setContactPerson(String contactPerson) { this.contactPerson = contactPerson; }

    public String getContactPhone() { return contactPhone; }
    public void setContactPhone(String contactPhone) { this.contactPhone = contactPhone; }

    public String getHasContact() { return hasContact; }
    public void setHasContact(String hasContact) { this.hasContact = hasContact; }

    public String getFollowDates() { return followDates; }
    public void setFollowDates(String followDates) { this.followDates = followDates; }

    public String getFollowProgress() { return followProgress; }
    public void setFollowProgress(String followProgress) { this.followProgress = followProgress; }

    public String getHasSystem() { return hasSystem; }
    public void setHasSystem(String hasSystem) { this.hasSystem = hasSystem; }

    public String getSystemVendor() { return systemVendor; }
    public void setSystemVendor(String systemVendor) { this.systemVendor = systemVendor; }

    public String getCustomerIntention() { return customerIntention; }
    public void setCustomerIntention(String customerIntention) { this.customerIntention = customerIntention; }

    public String getPainPoints() { return painPoints; }
    public void setPainPoints(String painPoints) { this.painPoints = painPoints; }

    public String getNextPlan() { return nextPlan; }
    public void setNextPlan(String nextPlan) { this.nextPlan = nextPlan; }

    public BigDecimal getCommunicationCount() { return communicationCount; }
    public void setCommunicationCount(BigDecimal communicationCount) { this.communicationCount = communicationCount; }
}

