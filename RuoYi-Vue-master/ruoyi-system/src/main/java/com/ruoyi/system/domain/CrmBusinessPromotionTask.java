package com.ruoyi.system.domain;

import java.util.List;
import com.ruoyi.common.core.domain.BaseEntity;

/** 商务推广发文任务对象 crm_business_promotion_task。 */
public class CrmBusinessPromotionTask extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;
    private String publicationName;
    private String productModule;
    private String versionList;
    private String customerTypeList;
    private String status;
    private List<String> versions;
    private List<String> customerTypes;
    private Integer totalCount;
    private Integer dispatchedCount;
    private Integer pendingCount;
    private Integer discardedCount;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getPublicationName() { return publicationName; }
    public void setPublicationName(String publicationName) { this.publicationName = publicationName; }
    public String getProductModule() { return productModule; }
    public void setProductModule(String productModule) { this.productModule = productModule; }
    public String getVersionList() { return versionList; }
    public void setVersionList(String versionList) { this.versionList = versionList; }
    public String getCustomerTypeList() { return customerTypeList; }
    public void setCustomerTypeList(String customerTypeList) { this.customerTypeList = customerTypeList; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public List<String> getVersions() { return versions; }
    public void setVersions(List<String> versions) { this.versions = versions; }
    public List<String> getCustomerTypes() { return customerTypes; }
    public void setCustomerTypes(List<String> customerTypes) { this.customerTypes = customerTypes; }
    public Integer getTotalCount() { return totalCount; }
    public void setTotalCount(Integer totalCount) { this.totalCount = totalCount; }
    public Integer getDispatchedCount() { return dispatchedCount; }
    public void setDispatchedCount(Integer dispatchedCount) { this.dispatchedCount = dispatchedCount; }
    public Integer getPendingCount() { return pendingCount; }
    public void setPendingCount(Integer pendingCount) { this.pendingCount = pendingCount; }
    public Integer getDiscardedCount() { return discardedCount; }
    public void setDiscardedCount(Integer discardedCount) { this.discardedCount = discardedCount; }
}
