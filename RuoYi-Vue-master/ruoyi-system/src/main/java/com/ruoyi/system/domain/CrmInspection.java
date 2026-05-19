package com.ruoyi.system.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.commons.lang3.builder.ToStringStyle;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 走访巡检对象 crm_inspection
 * 
 * @author ruoyi
 * @date 2026-03-27
 */
public class CrmInspection extends BaseEntity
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

    /** 走访频率（月/季度/半年/年） */
    @Excel(name = "走访频率", readConverterExp = "月=/季度/半年/年")
    private String frequency;

    /** 走访形式（线上/线下） */
    @Excel(name = "走访形式", readConverterExp = "线=上/线下")
    private String visitMethod;

    /** 走访时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "走访时间", width = 30, dateFormat = "yyyy-MM-dd")
    private Date visitDate;

    /** 客户接待 */
    @Excel(name = "客户接待")
    private String contact;

    /** 客户满意度（是/否） */
    @Excel(name = "客户满意度", readConverterExp = "是=/否")
    private String customerSatisfied;

    /** 责任人 */
    @Excel(name = "责任人")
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

    public void setFrequency(String frequency) 
    {
        this.frequency = frequency;
    }

    public String getFrequency() 
    {
        return frequency;
    }

    public void setVisitMethod(String visitMethod) 
    {
        this.visitMethod = visitMethod;
    }

    public String getVisitMethod() 
    {
        return visitMethod;
    }

    public void setVisitDate(Date visitDate) 
    {
        this.visitDate = visitDate;
    }

    public Date getVisitDate() 
    {
        return visitDate;
    }

    public void setContact(String contact) 
    {
        this.contact = contact;
    }

    public String getContact() 
    {
        return contact;
    }

    public void setCustomerSatisfied(String customerSatisfied) 
    {
        this.customerSatisfied = customerSatisfied;
    }

    public String getCustomerSatisfied() 
    {
        return customerSatisfied;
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
            .append("frequency", getFrequency())
            .append("visitMethod", getVisitMethod())
            .append("visitDate", getVisitDate())
            .append("contact", getContact())
            .append("customerSatisfied", getCustomerSatisfied())
            .append("responsible", getResponsible())
            .append("weeklyStatus", getWeeklyStatus())
            .append("createTime", getCreateTime())
            .append("updateTime", getUpdateTime())
            .toString();
    }
}
