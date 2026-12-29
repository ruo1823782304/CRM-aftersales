package com.ruoyi.system.controller;

import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.domain.CrmWeeklyTrend;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.system.service.ISysUserService;
import com.ruoyi.system.service.CrmShortGoalService;

/**
 * 周报汇总Controller
 */
@RestController
@RequestMapping("/crm/weekly")
public class CrmWeeklyReportController extends BaseController
{
    @Autowired
    private ICrmWeeklyReportService weeklyReportService;

    @Autowired
    private ISysUserService userService;

    @Autowired
    private CrmShortGoalService shortGoals;

    /** 获取提交进度矩阵 */
    @PreAuthorize("@ss.hasPermi('system:weekly:list')")
    @GetMapping("/matrix")
    public AjaxResult getMatrix(@RequestParam(required = false) String weekKey)
    {
        Long deptId = SecurityUtils.getLoginUser().getDeptId();
        List<Map<String, Object>> list = weeklyReportService.getMatrix(weekKey, deptId);
        return success(list);
    }

    /** 获取各模块汇总统计 */
    @PreAuthorize("@ss.hasPermi('system:weekly:list')")
    @GetMapping("/moduleSummary")
    public AjaxResult getModuleSummary(@RequestParam(required = false) String weekKey)
    {
        Long deptId = SecurityUtils.getLoginUser().getDeptId();
        List<Map<String, Object>> list = weeklyReportService.getModuleSummary(weekKey, deptId);
        return success(list);
    }

    /** 获取趋势数据 */
    @PreAuthorize("@ss.hasPermi('system:weekly:list')")
    @GetMapping("/trend")
    public AjaxResult getTrend(@RequestParam(defaultValue = "12") int weeks)
    {
        List<CrmWeeklyTrend> list = weeklyReportService.getTrend(weeks);
        return success(list);
    }

    /** 获取下属列表 */
    @PreAuthorize("@ss.hasPermi('system:weekly:list')")
    @GetMapping("/subordinates")
    public AjaxResult getSubordinates()
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        Long deptId = loginUser.getDeptId();
        SysUser query = new SysUser();
        query.setDeptId(deptId);
        List<SysUser> users = userService.selectUserList(query);
        return success(users);
    }

    /** 获取当前周标识 */
    @GetMapping("/currentWeek")
    public AjaxResult getCurrentWeek()
    {
        return AjaxResult.success("操作成功", weeklyReportService.getCurrentWeekKey());
    }

    /** 获取当前用户指定模块的本周提交状态 */
    @GetMapping("/submitStatus")
    public AjaxResult getSubmitStatus(@RequestParam String moduleType)
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        java.util.Map<String, Object> status = new java.util.LinkedHashMap<>();
        status.put("weekKey", "short_goal".equals(moduleType) ? CrmShortGoalService.currentWeekKey() : weeklyReportService.getCurrentWeekKey());
        status.put("submitted", weeklyReportService.isWeekSubmitted(loginUser.getUserId(), moduleType));
        return success(status);
    }

    /** 提交本周某模块数据（各业务页面"提交本周数据"按钮调用） */
    @PostMapping("/submit")
    public AjaxResult submitWeek(@RequestParam String moduleType, @RequestParam(required = false) String confirmationToken,
                                @RequestParam(required = false) String weekStart, @RequestParam(required = false) Long revision)
    {
        if ("short_goal".equals(moduleType)) return success(shortGoals.submit(weekStart, revision));
        LoginUser loginUser = SecurityUtils.getLoginUser();
        return success(weeklyReportService.submitWeek(loginUser.getUserId(), loginUser.getUser().getNickName(), moduleType, confirmationToken));
    }
}
