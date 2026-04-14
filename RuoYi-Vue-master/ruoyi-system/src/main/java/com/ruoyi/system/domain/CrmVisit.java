package com.ruoyi.system.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.commons.lang3.builder.ToStringStyle;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 回访管理对象 crm_visit
 * 
 * @author ruoyi
 * @date 2026-03-27
 */
public class CrmVisit extends BaseEntity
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

    /** 回访频率（月/季度/半年/年） */
    @Excel(name = "回访频率", readConverterExp = "月=/季度/半年/年")
    private String frequency;

    /** 第一次回访时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "第一次回访时间", width = 30, dateFormat = "yyyy-MM-dd")
    private Date visitTime1;

    /** 第二次回访时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "第二次回访时间", width = 30, dateFormat = "yyyy-MM-dd")
    private Date visitTime2;

    /** 第三次回访时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "第三次回访时间", width = 30, dateFormat = "yyyy-MM-dd")
    private Date visitTime3;

    /** 第四次回访时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "第四次回访时间", width = 30, dateFormat = "yyyy-MM-dd")
    private Date visitTime4;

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

    public void setVisitTime1(Date visitTime1) 
    {
        this.visitTime1 = visitTime1;
    }

    public Date getVisitTime1() 
    {
        return visitTime1;
    }

    public void setVisitTime2(Date visitTime2) 
    {
        this.visitTime2 = visitTime2;
    }

    public Date getVisitTime2() 
    {
        return visitTime2;
    }

    public void setVisitTime3(Date visitTime3) 
    {
        this.visitTime3 = visitTime3;
    }

    public Date getVisitTime3() 
    {
        return visitTime3;
    }

    public void setVisitTime4(Date visitTime4) 
    {
        this.visitTime4 = visitTime4;
    }

    public Date getVisitTime4() 
    {
        return visitTime4;
    }

    public void setResponsible(String responsible) 
    {
        this.responsible = responsible;
    }

    public String getResponsible() 
    public void setResponsibleUserId(Long responsibleUserId) { this.responsibleUserId = responsibleUserId; }
    public Long getResponsibleUserId() { return responsibleUserId; }
    {
        return responsible;
    }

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
            .append("visitTime1", getVisitTime1())
            .append("visitTime2", getVisitTime2())
            .append("visitTime3", getVisitTime3())
            .append("visitTime4", getVisitTime4())
            .append("responsible", getResponsible())
            .append("weeklyStatus", getWeeklyStatus())
            .append("createTime", getCreateTime())
            .append("updateTime", getUpdateTime())
            .toString();
    }
}
