package com.ruoyi.system.controller;

import java.time.LocalDate;
import java.util.*;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.service.ICrmDashboardService;

/**
 * 首页看板Controller
 */
@RestController
@RequestMapping("/crm/dashboard")
public class CrmDashboardController extends BaseController
{
    @Autowired
    private ICrmDashboardService dashboardService;

    /** Card 1: 已完成统计（按数据中人员归属，根据角色dataScope控制可见范围） */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/completedStats")
    public AjaxResult completedStats()
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        if (loginUser.getUser().isAdmin())
        {
            return success(dashboardService.getCompletedStats(null, null, null));
        }
        String nickName = loginUser.getUser().getNickName();
        Long deptId = loginUser.getDeptId();
        // 取最大权限的dataScope（值越小权限越大）
        String dataScope = "5";
        for (SysRole role : loginUser.getUser().getRoles())
        {
            if (role.getDataScope() != null && role.getDataScope().compareTo(dataScope) < 0)
            {
                dataScope = role.getDataScope();
            }
        }
        return success(dashboardService.getCompletedStats(dataScope, nickName, deptId));
    }

    /** 新签统计 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/contractStats")
    public AjaxResult contractStats(@RequestParam(required = false) Integer year)
    {
        int y = year != null ? year : LocalDate.now().getYear();
        return success(dashboardService.getContractStats(y));
    }

    /** 开票统计 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/invoiceStats")
    public AjaxResult invoiceStats(@RequestParam(required = false) Integer year)
    {
        int y = year != null ? year : LocalDate.now().getYear();
        return success(dashboardService.getInvoiceStats(y));
    }

    /** 回款统计 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/paymentStats")
    public AjaxResult paymentStats(@RequestParam(required = false) Integer year)
    {
        int y = year != null ? year : LocalDate.now().getYear();
        return success(dashboardService.getPaymentStats(y));
    }

    /** 售后问题统计 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/issueStats")
    public AjaxResult issueStats()
    {
        return success(dashboardService.getIssueStats());
    }

    /** 补丁推送统计 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/patchStats")
    public AjaxResult patchStats(@RequestParam(required = false) Integer year)
    {
        int y = year != null ? year : LocalDate.now().getYear();
        return success(dashboardService.getPatchStats(y));
    }

    /** 客户服务统计 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/serviceStats")
    public AjaxResult serviceStats(@RequestParam(required = false) Integer year)
    {
        int y = year != null ? year : LocalDate.now().getYear();
        return success(dashboardService.getServiceStats(y));
    }

    /** 结项转售后统计 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/handoverStats")
    public AjaxResult handoverStats(@RequestParam(required = false) Integer year)
    {
        int y = year != null ? year : LocalDate.now().getYear();
        return success(dashboardService.getHandoverStats(y));
    }

    /** 摸家底统计 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/mojiadiStats")
    public AjaxResult mojiadiStats()
    {
        return success(dashboardService.getMojiadiStats());
    }

    /** 环比同比趋势数据 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/anomalyTrend")
    public AjaxResult anomalyTrend(
        @RequestParam String module,
        @RequestParam(required = false, defaultValue = "12") Integer months)
    {
        return success(dashboardService.getAnomalyTrend(module, months));
    }

    /** 异常统计卡片：按 等级×具体分类 分组 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/anomalyStats")
    public AjaxResult anomalyStats(@RequestParam String module)
    {
        return success(dashboardService.getAnomalyStats(module));
    }

    /** Card 3: 开票变更统计 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/invoiceChangeStats")
    public AjaxResult invoiceChangeStats()
    {
        return success(dashboardService.getInvoiceChangeStats());
    }

    /** Card 3: 回款变更统计 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/paymentChangeStats")
    public AjaxResult paymentChangeStats()
    {
        return success(dashboardService.getPaymentChangeStats());
    }
}
