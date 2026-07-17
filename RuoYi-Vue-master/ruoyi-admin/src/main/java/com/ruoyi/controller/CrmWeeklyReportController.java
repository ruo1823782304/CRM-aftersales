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

    /** 执行汇总。force=false 时若有下属本周未提交任何模块，则返回未提交名单（needConfirm）而不实际汇总；force=true 强制汇总 */
    @PreAuthorize("@ss.hasPermi('system:weekly:consolidate')")
    @PostMapping("/consolidate")
    public AjaxResult consolidate(@RequestParam(required = false) String weekKey,
                                  @RequestParam(required = false, defaultValue = "false") boolean force)
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        Long userId = loginUser.getUserId();
        String userName = loginUser.getUser().getNickName();
        Long deptId = loginUser.getDeptId();
        boolean adminScope = 1L == userId;

        // 校验未提交人员（admin 看全部口径，不做提交校验）：本周未提交任何模块的下属
        if (!force && !adminScope)
        {
            String wk = weekKey;
            java.util.Set<String> all = weeklyReportService.getSubordinateNames(deptId);
            java.util.Set<String> submitted = new java.util.HashSet<>();
            weeklyReportService.getSubmittedNamesByModule(wk, deptId).values().forEach(submitted::addAll);
            java.util.List<String> notSubmitted = new java.util.ArrayList<>();
            for (String name : all)
            {
                if (name != null && !name.equals(userName) && !submitted.contains(name)) notSubmitted.add(name);
            }
            if (!notSubmitted.isEmpty())
            {
                AjaxResult r = AjaxResult.success();
                r.put("needConfirm", true);
                r.put("notSubmitted", notSubmitted);
                return r;
            }
        }

        CrmWeeklySnapshot snapshot = weeklyReportService.consolidate(userId, userName, deptId, weekKey);
        return success(snapshot);
    }

    /** 获取快照详情（预览） */
    @PreAuthorize("@ss.hasPermi('system:weekly:list')")
    @GetMapping("/snapshot/{id}")
    public AjaxResult getSnapshot(@PathVariable Long id)
    {
        CrmWeeklySnapshot snapshot = weeklyReportService.getSnapshot(id);
        return canAccessSnapshot(snapshot) ? success(snapshot) : error("无权查看该周报快照");
    }

    /** 下载汇总Excel */
    @PreAuthorize("@ss.hasPermi('system:weekly:list')")
    @GetMapping("/snapshot/{id}/download")
    public void downloadSnapshot(@PathVariable Long id, HttpServletResponse response)
    {
        try
        {
            CrmWeeklySnapshot snapshot = weeklyReportService.getSnapshot(id);
            if (!canAccessSnapshot(snapshot))
            {
                writeError(response, HttpServletResponse.SC_FORBIDDEN, "无权下载该周报快照");
                return;
            }
            if (snapshot.getFilePath() == null)
            {
                writeError(response, HttpServletResponse.SC_NOT_FOUND, "汇总快照不存在");
                return;
            }
            File file = new File(snapshot.getFilePath());
            if (!file.exists())
            {
                writeError(response, HttpServletResponse.SC_NOT_FOUND, "汇总文件不存在，请重新汇总");
                return;
            }

            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setContentLengthLong(file.length());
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
            writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "下载汇总Excel失败");
        }
    }

    /** 下载失败时向客户端返回明确的错误状态与提示，避免返回 200 空响应导致前端下载 0 字节文件 */
    private void writeError(HttpServletResponse response, int status, String message)
    {
        if (response.isCommitted()) return;
        try
        {
            response.reset();
            response.setStatus(status);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"code\":" + status + ",\"msg\":\"" + message + "\"}");
            response.getWriter().flush();
        }
        catch (Exception ignore)
        {
        }
    }

    private boolean canAccessSnapshot(CrmWeeklySnapshot snapshot)
    {
        if (snapshot == null) return false;
        LoginUser loginUser = SecurityUtils.getLoginUser();
        if (loginUser == null || loginUser.getUser() == null) return false;
        if (loginUser.getUser().isAdmin()) return true;
        Long userId = loginUser.getUserId();
        return userId != null && (userId.equals(snapshot.getCreatorId()) || userId.equals(snapshot.getSubmitToId()));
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

    /** 获取当前用户指定模块的本周提交状态 */
    @GetMapping("/submitStatus")
    public AjaxResult getSubmitStatus(@RequestParam String moduleType)
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        java.util.Map<String, Object> status = new java.util.LinkedHashMap<>();
        status.put("weekKey", weeklyReportService.getCurrentWeekKey());
        status.put("submitted", weeklyReportService.isWeekSubmitted(loginUser.getUserId(), moduleType));
        return success(status);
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
