package com.ruoyi.system.service.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.domain.CrmProjectForecast;
import com.ruoyi.system.utils.CrmNamedDataExemption;
import com.ruoyi.system.utils.CrmRoleLevelUtils;
import com.ruoyi.system.mapper.CrmCustomerMapper;
import com.ruoyi.system.mapper.CrmProjectForecastMapper;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.ICrmProjectForecastService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.system.service.CrmFieldMaintenanceService;
import com.ruoyi.common.exception.CrmFieldValidationException;

/** 线索动作预测业务实现。 */
@Service
public class CrmProjectForecastServiceImpl implements ICrmProjectForecastService
{
    private static final List<String> STATUS_ORDER =
        Arrays.asList("已完成", "待完成", "逾期", "不可完成");
    private static final Set<String> STATUS_SET = new HashSet<>(STATUS_ORDER);
    private static final Set<String> ACTION_METHOD_SET = new HashSet<>(
        Arrays.asList("远程-微信", "远程-电话", "现场"));

    @Autowired private CrmProjectForecastMapper mapper;
    @Autowired private CrmCustomerMapper customerMapper;
    @Autowired private SysUserMapper userMapper;
    @Autowired private ICrmWeeklyReportService weeklyReportService;
    @Autowired(required = false) private CrmFieldMaintenanceService fieldMaintenance;

    @Override
    public List<CrmProjectForecast> selectList(Long viewerUserId, CrmProjectForecast query)
    {
        // Permission lookups must not consume the record list's pagination/order.
        com.github.pagehelper.Page<?> page = com.github.pagehelper.PageHelper.getLocalPage();
        com.github.pagehelper.PageHelper.clearPage();
        List<Long> visibleUserIds = visibleUserIds(viewerUserId);
        Object selected = query.getParams().get("dataScope");
        if ("self".equals(selected))
            visibleUserIds = com.ruoyi.system.utils.CrmDataScopeUtils.requestedUserIds("user:" + viewerUserId, visibleUserIds);
        if (selected != null && selected.toString().startsWith("user:"))
            visibleUserIds = com.ruoyi.system.utils.CrmDataScopeUtils.requestedUserIds(selected.toString(), visibleUserIds);
        normalizeQuery(query);
        if (page != null) com.github.pagehelper.PageHelper.setLocalPage(page);
        return mapper.selectList(query, visibleUserIds);
    }

    @Override
    public Map<String, Object> getOptions(Long viewerUserId)
    {
        SysUser viewer = requireViewer(viewerUserId);
        List<Long> visibleUserIds = visibleUserIds(viewerUserId);
        List<Map<String, Object>> managers = userMapper.selectManagerFilterOptions(visibleUserIds);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("managerOptions", managers == null ? Collections.emptyList() : managers);
        result.put("canDelete", canDelete(viewer));
        return result;
    }

    @Override
    @Transactional
    public Map<String, Object> importRows(Long viewerUserId, List<CrmProjectForecast> rows)
    {
        if (rows == null || rows.isEmpty()) throw new ServiceException("导入文件中没有可导入的数据");
        SysUser writer = requireViewer(viewerUserId);
        List<Long> visibleUserIds = CrmNamedDataExemption.usesNamedScope(writer)
            ? new ArrayList<>(CrmNamedDataExemption.writableUserIds(writer)) : visibleUserIds(viewerUserId);
        Set<String> managedCustomers = new LinkedHashSet<>();
        List<String> customerNames = customerMapper.selectManagedCustomerNames();
        if (customerNames != null)
        {
            for (String name : customerNames)
            {
                String value = trim(name);
                if (!value.isEmpty()) managedCustomers.add(value);
            }
        }

        Set<String> importedClueNames = new LinkedHashSet<>();
        int inserted = 0;
        int updated = 0;
        Date now = DateUtils.getNowDate();
        String operator = SecurityUtils.getUsername();
        Map<Long, Integer> weeklyChanges = new LinkedHashMap<>();
        Map<Long, String> weeklyNames = new LinkedHashMap<>();

        for (CrmProjectForecast row : rows)
        {
            normalize(row);
            try { row.setCustomerName(com.ruoyi.system.utils.CrmCustomerNames.require(row.getCustomerName())); }
            catch (ServiceException error) { throw rowError(row, error.getMessage()); }
            validateRow(row, managedCustomers);
            if (!importedClueNames.add(row.getClueName()))
                throw rowError(row, "线索名称“" + row.getClueName() + "”在导入文件中重复");

            SysUser manager = userMapper.selectUserByNickName(row.getCustomerManager());
            if (!isActive(manager))
                throw rowError(row, "未找到客户经理对应的有效账号：“" + row.getCustomerManager() + "”");
            if (!contains(visibleUserIds, manager.getUserId()))
                throw rowError(row, "客户经理“" + row.getCustomerManager() + "”超出当前账号可维护范围");

            CrmProjectForecast existing = mapper.selectByClueName(row.getClueName());
            if (existing != null && !contains(visibleUserIds, existing.getCustomerManagerUserId()))
                throw rowError(row, "线索名称“" + row.getClueName() + "”已存在且超出当前账号可维护范围");
            if (existing != null && !java.util.Objects.equals(existing.getCustomerManagerUserId(), manager.getUserId()))
                addWeeklyChange(weeklyChanges, weeklyNames, existing.getCustomerManagerUserId(), existing.getCustomerManager());

            row.setCustomerManagerUserId(manager.getUserId());
            row.setCustomerManagerDeptId(manager.getDeptId());
            row.setUpdateBy(operator);
            row.setUpdateTime(now);
            if (existing == null)
            {
                row.setCreateBy(operator);
                row.setCreateTime(now);
                mapper.insert(row);
                inserted++;
            }
            else
            {
                row.setId(existing.getId());
                mapper.updateImported(row);
                updated++;
            }
            addWeeklyChange(weeklyChanges, weeklyNames, manager.getUserId(), manager.getNickName());
        }

        for (Map.Entry<Long, Integer> entry : weeklyChanges.entrySet())
        {
            weeklyReportService.recordUpdate(entry.getKey(), weeklyNames.get(entry.getKey()),
                "project_forecast", entry.getValue());
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("inserted", inserted);
        result.put("updated", updated);
        result.put("total", inserted + updated);
        return result;
    }

    @Override
    @Transactional
    public int updateProgress(Long viewerUserId, CrmProjectForecast row)
    {
        if (row == null || row.getId() == null) throw new ServiceException("线索动作预测记录ID不能为空");
        List<Long> visibleUserIds = visibleUserIds(viewerUserId);
        CrmProjectForecast existing = mapper.selectById(row.getId());
        if (existing == null) throw new ServiceException("线索动作预测记录不存在");
        if (!contains(visibleUserIds, existing.getCustomerManagerUserId()))
            throw new ServiceException("无权修改该线索动作预测记录");

        CrmNamedDataExemption.checkWrite(existing.getCustomerManagerUserId());
        row.setCompleteStatus(trim(row.getCompleteStatus()));
        validateProgress(row.getCompleteStatus(), row.getActualCompleteDate(), "");
        row.setUpdateBy(SecurityUtils.getUsername());
        row.setUpdateTime(DateUtils.getNowDate());
        int affected = mapper.updateProgress(row);
        if (affected > 0)
            weeklyReportService.recordUpdate(existing.getCustomerManagerUserId(), existing.getCustomerManager(),
                "project_forecast", affected);
        return affected;
    }

    @Override
    @Transactional
    public int deleteByIds(Long viewerUserId, Long[] ids)
    {
        SysUser viewer = requireViewer(viewerUserId);
        if (!canDelete(viewer))
            throw new ServiceException("仅组长及以上可以删除线索动作预测数据", 403);
        if (ids == null || ids.length == 0) throw new ServiceException("请选择要删除的数据");
        List<Long> visible = visibleUserIds(viewerUserId);
        Set<Long> writable = CrmNamedDataExemption.usesNamedScope(viewer)
            ? CrmNamedDataExemption.writableUserIds(viewer) : null;
        List<CrmProjectForecast> existingRows = mapper.selectByIds(ids);
        for (CrmProjectForecast row : existingRows)
        {
            Long ownerId = row.getCustomerManagerUserId();
            if (!contains(visible, ownerId) || (writable != null && !writable.contains(ownerId)))
                throw new ServiceException("选中的线索动作预测包含无权删除的记录", 403);
        }
        int affected = mapper.deleteByIds(ids);
        if (affected > 0 && existingRows != null)
        {
            Map<Long, Integer> weeklyChanges = new LinkedHashMap<>();
            Map<Long, String> weeklyNames = new LinkedHashMap<>();
            for (CrmProjectForecast existing : existingRows)
                addWeeklyChange(weeklyChanges, weeklyNames, existing.getCustomerManagerUserId(), existing.getCustomerManager());
            for (Map.Entry<Long, Integer> entry : weeklyChanges.entrySet())
                weeklyReportService.recordUpdate(entry.getKey(), weeklyNames.get(entry.getKey()),
                    "project_forecast", entry.getValue());
        }
        return affected;
    }

    @Override
    public List<Map<String, Object>> getProgressSummary(Long viewerUserId)
    {
        List<Long> visibleUserIds = visibleUserIds(viewerUserId);
        Map<String, Long> counts = new HashMap<>();
        List<Map<String, Object>> values = mapper.selectProgressCounts(visibleUserIds);
        if (values != null)
        {
            for (Map<String, Object> value : values)
            {
                String status = stringValue(value, "completeStatus", "completestatus", "complete_status");
                counts.put(status, longValue(value, "customerCount", "customercount", "customer_count"));
            }
        }
        List<Map<String, Object>> result = new ArrayList<>();
        List<String> statuses = new ArrayList<>(STATUS_ORDER);
        counts.keySet().stream().filter(status -> !statuses.contains(status)).sorted().forEach(statuses::add);
        for (String status : statuses)
        {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("completeStatus", status);
            row.put("customerCount", counts.getOrDefault(status, 0L));
            result.add(row);
        }
        Map<String, Object> total = new LinkedHashMap<>();
        total.put("completeStatus", "合计");
        Long totalCount = mapper.selectTotalCustomerCount(visibleUserIds);
        total.put("customerCount", totalCount == null ? 0L : totalCount);
        result.add(total);
        return result;
    }

    @Override
    public List<CrmProjectForecast> getProgressDetail(Long viewerUserId, String completeStatus)
    {
        String status = trim(completeStatus);
        if (!"合计".equals(status) && !(fieldMaintenance != null && fieldMaintenance.validateConfigured("projectForecast", "completeStatus", status)) && !STATUS_SET.contains(status))
            throw new ServiceException("完成情况不正确");
        return mapper.selectDetail(status, visibleUserIds(viewerUserId));
    }

    static boolean canDelete(SysUser viewer)
    {
        return viewer.isAdmin() || !CrmRoleLevelUtils.LEVEL_STAFF.equals(CrmRoleLevelUtils.getRoleLevel(viewer));
    }

    private List<Long> visibleUserIds(Long viewerUserId)
    {
        SysUser viewer = requireViewer(viewerUserId);
        if (com.ruoyi.system.utils.CrmRoleLevelUtils.isDataEntry(viewer))
            return new ArrayList<>(com.ruoyi.system.utils.CrmDataScopeUtils.getBusinessUnitUserIds(viewer));
        if (CrmNamedDataExemption.usesNamedScope(viewer))
            return new ArrayList<>(CrmNamedDataExemption.readableUserIds(viewer));
        Set<Long> ids = com.ruoyi.system.utils.CrmDataScopeUtils.getReadableUserIds(viewer);
        return ids == null ? null : new ArrayList<>(ids);
    }

    private SysUser requireViewer(Long viewerUserId)
    {
        SysUser viewer = viewerUserId == null ? null : userMapper.selectUserById(viewerUserId);
        if (!isActive(viewer)) throw new ServiceException("当前登录账号不存在或已停用");
        return viewer;
    }

    private void validateRow(CrmProjectForecast row, Set<String> managedCustomers)
    {
        if (row.getClueName().isEmpty()) throw rowError(row, "线索名称不能为空");
        if (row.getCustomerName().isEmpty()) throw rowError(row, "客户名称不能为空");
        if (!managedCustomers.contains(row.getCustomerName()))
            throw rowError(row, "客户名称“" + row.getCustomerName() + "”与客户管理中的客户名称不一致");
        if (row.getCustomerManager().isEmpty()) throw rowError(row, "客户经理不能为空");
        if (!(fieldMaintenance != null && fieldMaintenance.validateConfigured("projectForecast", "completeStatus", row.getCompleteStatus())) && !STATUS_SET.contains(row.getCompleteStatus()))
            throw rowError(row, "完成情况只能填写待完成、已完成、不可完成或逾期");
        boolean configuredMethod = false;
        if (fieldMaintenance != null)
        {
            try
            {
                configuredMethod = fieldMaintenance.validateConfigured("projectForecast", "actionMethod", row.getActionMethod());
                fieldMaintenance.validateConfigured("projectForecast", "forecastAction", row.getForecastAction());
                fieldMaintenance.validateConfigured("projectForecast", "customerContact", row.getCustomerContact());
                if (row.getPlannedActionDate() == null) fieldMaintenance.validateConfigured("projectForecast", "plannedActionDate", null);
            }
            catch (CrmFieldValidationException error)
            {
                throw new CrmFieldValidationException(rowPrefix(row) + error.getMessage(), error.getCode());
            }
        }
        if (!configuredMethod && !row.getActionMethod().isEmpty() && !ACTION_METHOD_SET.contains(row.getActionMethod()))
            throw rowError(row, "行动方式只能填写远程-微信、远程-电话或现场");
        validateProgress(row.getCompleteStatus(), row.getActualCompleteDate(), rowPrefix(row));
    }

    void validateProgress(String status, Date actualDate, String prefix)
    {
        if ("已完成".equals(status) && actualDate == null)
            throw new ServiceException(prefix + "完成情况为已完成时，实际完成日期必填");
        if (actualDate != null && !"已完成".equals(status))
            throw new ServiceException(prefix + "填写实际完成日期后，完成情况必须为已完成");
    }

    private void normalize(CrmProjectForecast row)
    {
        if (row == null) throw new ServiceException("线索动作预测数据不能为空");
        row.setCompleteStatus(trim(row.getCompleteStatus()));
        row.setClueName(trim(row.getClueName()));
        row.setCustomerName(trim(row.getCustomerName()));
        row.setForecastAction(trim(row.getForecastAction()));
        row.setActionMethod(trim(row.getActionMethod()));
        row.setCustomerContact(trim(row.getCustomerContact()));
        row.setCustomerManager(trim(row.getCustomerManager()));
    }

    private void normalizeQuery(CrmProjectForecast query)
    {
        if (query == null) return;
        query.setCompleteStatus(trim(query.getCompleteStatus()));
        query.setClueName(trim(query.getClueName()));
        query.setCustomerName(trim(query.getCustomerName()));
    }

    private ServiceException rowError(CrmProjectForecast row, String message)
    {
        return new ServiceException(rowPrefix(row) + message);
    }

    private String rowPrefix(CrmProjectForecast row)
    {
        return row != null && row.getImportRowNumber() != null
            ? "第" + row.getImportRowNumber() + "行：" : "";
    }

    private boolean contains(List<Long> scope, Long userId)
    {
        return scope == null || (userId != null && scope.contains(userId));
    }

    private void addWeeklyChange(Map<Long, Integer> counts, Map<Long, String> names,
                                 Long userId, String userName)
    {
        if (userId == null) return;
        counts.merge(userId, 1, Integer::sum);
        names.putIfAbsent(userId, trim(userName));
    }

    private boolean isActive(SysUser user)
    {
        return user != null && "0".equals(user.getStatus()) && "0".equals(user.getDelFlag());
    }

    private String trim(String value)
    {
        return value == null ? "" : value.trim();
    }

    private String stringValue(Map<String, Object> value, String... keys)
    {
        for (String key : keys)
        {
            Object item = value.get(key);
            if (item != null) return String.valueOf(item);
        }
        return "";
    }

    private long longValue(Map<String, Object> value, String... keys)
    {
        for (String key : keys)
        {
            Object item = value.get(key);
            if (item instanceof Number) return ((Number) item).longValue();
            if (item != null)
            {
                try { return Long.parseLong(String.valueOf(item)); }
                catch (NumberFormatException ignored) { }
            }
        }
        return 0L;
    }
}
