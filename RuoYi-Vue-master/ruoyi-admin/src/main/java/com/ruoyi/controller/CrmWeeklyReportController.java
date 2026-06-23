package com.ruoyi.system.controller;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysDept;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.domain.CrmWeeklySnapshot;
import com.ruoyi.system.domain.CrmWeeklyTrend;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.system.service.ISysDeptService;
import com.ruoyi.system.service.ISysUserService;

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
    private ISysDeptService deptService;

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

    /** 执行汇总 */
    @PreAuthorize("@ss.hasPermi('system:weekly:consolidate')")
    @PostMapping("/consolidate")
    public AjaxResult consolidate(@RequestParam(required = false) String weekKey)
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        Long userId = loginUser.getUserId();
        String userName = loginUser.getUser().getNickName();
        Long deptId = loginUser.getDeptId();
        CrmWeeklySnapshot snapshot = weeklyReportService.consolidate(userId, userName, deptId, weekKey);
        return success(snapshot);
    }

    /** 获取快照详情（预览） */
    @PreAuthorize("@ss.hasPermi('system:weekly:list')")
    @GetMapping("/snapshot/{id}")
    public AjaxResult getSnapshot(@PathVariable Long id)
    {
        return success(weeklyReportService.getSnapshot(id));
    }

    /** 下载汇总Excel */
    @PreAuthorize("@ss.hasPermi('system:weekly:list')")
    @GetMapping("/snapshot/{id}/download")
    public void downloadSnapshot(@PathVariable Long id, HttpServletResponse response)
    {
        CrmWeeklySnapshot snapshot = weeklyReportService.getSnapshot(id);
        if (snapshot == null || snapshot.getFilePath() == null)
        {
            return;
        }
        File file = new File(snapshot.getFilePath());
        if (!file.exists()) return;

        try
        {
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setHeader("Content-Disposition", "attachment; filename=" +
                URLEncoder.encode("周报汇总_" + snapshot.getWeekKey() + ".xlsx", "UTF-8"));
            try (FileInputStream fis = new FileInputStream(file);
                 OutputStream os = response.getOutputStream())
            {
                byte[] buf = new byte[4096];
                int len;
                while ((len = fis.read(buf)) > 0) os.write(buf, 0, len);
                os.flush();
            }
        }
        catch (Exception e)
        {
            logger.error("下载汇总Excel失败", e);
        }
    }

    /** 提交给上级 */
    @PreAuthorize("@ss.hasPermi('system:weekly:consolidate')")
    @PutMapping("/snapshot/{id}/submit")
    public AjaxResult submitToSuperior(@PathVariable Long id)
    {
        // 获取当前用户的上级（部门leader）
        LoginUser loginUser = SecurityUtils.getLoginUser();
        Long deptId = loginUser.getDeptId();
        SysDept dept = deptService.selectDeptById(deptId);
        Long parentDeptId = dept != null ? dept.getParentId() : null;

        // 找上级部门leader的用户ID
        Long submitToId = null;
        if (parentDeptId != null)
        {
            SysDept parentDept = deptService.selectDeptById(parentDeptId);
            if (parentDept != null && parentDept.getLeader() != null)
            {
                SysUser query = new SysUser();
                List<SysUser> users = userService.selectUserList(query);
                for (SysUser u : users)
                {
                    if (u.getNickName() != null && u.getNickName().equals(parentDept.getLeader()))
                    {
                        submitToId = u.getUserId();
                        break;
                    }
                }
            }
        }
        weeklyReportService.submitToSuperior(id, submitToId);
        return success();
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
        return success(weeklyReportService.getCurrentWeekKey());
    }

    /** 提交本周某模块数据（各业务页面"提交本周数据"按钮调用） */
    @PostMapping("/submit")
    public AjaxResult submitWeek(@RequestParam String moduleType)
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        weeklyReportService.submitWeek(loginUser.getUserId(), loginUser.getUser().getNickName(), moduleType);
        return success();
    }
}
