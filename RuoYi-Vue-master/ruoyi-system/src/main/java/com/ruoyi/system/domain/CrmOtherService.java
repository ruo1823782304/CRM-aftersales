package com.ruoyi.system.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.commons.lang3.builder.ToStringStyle;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 其他服务对象 crm_other_service
 * 
 * @author ruoyi
 * @date 2026-03-27
 */
public class CrmOtherService extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 主键 */
    private Long id;

    /** 客户名称 */
    @Excel(name = "客户名称")
    private String customerName;

    /** 客户城市 */
    @Excel(name = "客户城市")
    private String city;

    /** 服务类型（产品满意度/追踪回访记录/问卷调查） */
    @Excel(name = "服务类型", readConverterExp = "产=品满意度/追踪回访记录/问卷调查")
    private String serviceType;

    /** 应用方式（线下/远程） */
    @Excel(name = "应用方式", readConverterExp = "线=下/远程")
    private String method;

    /** 合同时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "合同时间", width = 30, dateFormat = "yyyy-MM-dd")
    private Date contractDate;

    /** 客户接待 */
    @Excel(name = "客户接待")
    private String contact;

    /** 负责人 */
    @Excel(name = "负责人")
    private String responsible;
    /** 负责人用户ID */
    private Long responsibleUserId;

    /** 周报状态 */
    @Excel(name = "周报状态")
    private String weeklyStatus;

    public void setId(Long id) 
    {
        this.id = id;
    }

    public Long getId() 
    {
        return id;
    }

    public void setCustomerName(String customerName) 
    {
        this.customerName = customerName;
    }

    public String getCustomerName() 
    {
        return customerName;
    }

    public void setCity(String city) 
    {
        this.city = city;
    }

    public String getCity() 
    {
        return city;
    }

    public void setServiceType(String serviceType) 
    {
        this.serviceType = serviceType;
    }

    public String getServiceType() 
    {
        return serviceType;
    }

    public void setMethod(String method) 
    {
        this.method = method;
    }

    public String getMethod() 
    {
        return method;
    }

    public void setContractDate(Date contractDate) 
    {
        this.contractDate = contractDate;
    }

    public Date getContractDate() 
    {
        return contractDate;
    }

    public void setContact(String contact) 
    {
        this.contact = contact;
    }

    public String getContact() 
    {
        return contact;
    }

    public void setResponsible(String responsible) 
    {
        this.responsible = responsible;
    }

    public String getResponsible()
    {
        return responsible;
    }

    public void setResponsibleUserId(Long responsibleUserId) { this.responsibleUserId = responsibleUserId; }
    public Long getResponsibleUserId() { return responsibleUserId; }

    public void setWeeklyStatus(String weeklyStatus) 
    {
        this.weeklyStatus = weeklyStatus;
    }

    public String getWeeklyStatus() 
    {
        return weeklyStatus;
    }

    @Override
    public String toString() {
        return new ToStringBuilder(this,ToStringStyle.MULTI_LINE_STYLE)
            .append("id", getId())
            .append("customerName", getCustomerName())
            .append("city", getCity())
            .append("serviceType", getServiceType())
            .append("method", getMethod())
            .append("contractDate", getContractDate())
            .append("contact", getContact())
            .append("responsible", getResponsible())
            .append("weeklyStatus", getWeeklyStatus())
            .append("createTime", getCreateTime())
            .append("updateTime", getUpdateTime())
            .toString();
    }
}
