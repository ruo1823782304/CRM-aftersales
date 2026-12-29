package com.ruoyi.system.service;

import java.util.*;
import java.util.concurrent.TimeUnit;
import java.math.BigDecimal;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import com.alibaba.fastjson2.JSON;
import org.apache.poi.ss.usermodel.Workbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import com.ruoyi.common.core.domain.BaseEntity;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.redis.RedisCache;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.poi.CrmExcelDates;
import com.ruoyi.system.domain.CrmMarketResearch.*;
import com.ruoyi.system.domain.CrmMarketResearch.Record;
import com.ruoyi.system.domain.CrmWeeklyUpdateLog;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.utils.*;

@Service
public class CrmMarketResearchService
{
    public static final String MODULE = "market_research";
    @Autowired private CrmMarketResearchMapper mapper;
    @Autowired private SysUserMapper users;
    @Autowired private RedisCache redis;
    @Autowired private CrmWeeklyUpdateLogMapper logs;
    @Autowired @Lazy private ICrmWeeklyReportService weekly;
    @Autowired private ICrmPivotConfigService pivotConfigs;

    public String pivotConfig(Long id)
    {
        task(id, false);
        var config = pivotConfigs.getConfig(SecurityUtils.getUserId(), "market_research_dashboard", id.toString());
        return config == null ? null : config.getConfigJson();
    }

    @Transactional(rollbackFor = Exception.class)
    public void savePivotConfig(Long id, String configJson)
    {
        // ponytail: 同任务配置保存借用任务行锁串行防重；高并发时改为配置表原子 upsert。
        task(id, true);
        if (configJson == null || configJson.length() > 100000) throw new ServiceException("透视配置为空或过大");
        Map<String, Object> config;
        try { config = JSON.parseObject(configJson, new com.alibaba.fastjson2.TypeReference<Map<String, Object>>() {}); }
        catch (RuntimeException error) { throw new ServiceException("透视配置格式无效"); }
        if (config == null || !List.of("rows", "cols", "values", "filters").stream().allMatch(key -> config.get(key) instanceof List<?>))
            throw new ServiceException("透视配置必须包含行、列、值和筛选");
        for (String zone : List.of("rows", "cols", "values", "filters", "slicers"))
        {
            Object items = config.get(zone);
            if (items == null && "slicers".equals(zone)) continue;
            if (!(items instanceof List<?> list) || list.size() > 200) throw new ServiceException("透视字段列表无效");
            for (Object item : list)
            {
                if (!(item instanceof Map<?, ?> field) || !(field.get("field") instanceof String key) || key.isBlank()) throw new ServiceException("透视字段无效");
                if (Set.of("rows", "cols", "values", "slicers").contains(zone) && !(field.get("title") instanceof String)) throw new ServiceException("透视字段标题无效");
                if (Set.of("rows", "cols").contains(zone) && !Set.of("string", "number", "date").contains(Objects.toString(field.get("type"), ""))) throw new ServiceException("透视字段类型无效");
                if ("values".equals(zone))
                {
                    if (!Set.of("sum", "count", "avg", "min", "max", "countDistinct").contains(Objects.toString(field.get("agg"), ""))) throw new ServiceException("透视聚合方式无效");
                    if (field.get("format") != null && (!(field.get("format") instanceof Map<?, ?> format)
                        || !Set.of("raw", "number", "percent", "currency").contains(Objects.toString(format.get("kind"), ""))
                        || !"raw".equals(format.get("kind")) && (!(format.get("decimals") instanceof Number decimals) || decimals.doubleValue() != decimals.intValue() || decimals.intValue() < 0 || decimals.intValue() > 10)))
                        throw new ServiceException("透视数值格式无效");
                }
                if (Set.of("filters", "slicers").contains(zone) && (!(field.get("filters".equals(zone) ? "values" : "selected") instanceof List<?> selected)
                    || selected.stream().anyMatch(value -> !(value instanceof String)))) throw new ServiceException("透视筛选值无效");
            }
        }
        pivotConfigs.saveConfig(SecurityUtils.getUserId(), "market_research_dashboard", id.toString(), JSON.toJSONString(config));
    }

    public Map<String, Object> dashboardPivot(Long id, Map<String, String> filters)
    {
        Task task = task(id, false);
        Map<String, String> scope = new HashMap<>();
        scope.put("taskId", id.toString()); scope.put("period", filters.getOrDefault("period", "all")); scope.put("taskAnalysis", "true");
        List<Map<String, Object>> data = dashboardRows(scope);
        data.forEach(row -> { row.put("recordCount", 1); row.put("dispatchedAt", CrmExcelDates.format((Date)row.get("dispatchedAt"))); });
        List<Map<String, String>> fields = new ArrayList<>();
        for (Field field : task.fields) fields.add(Map.of("field", field.id, "title", field.label,
            "type", "number".equals(field.type) ? "number" : "date".equals(field.type) ? "date" : "string"));
        fields.add(Map.of("field", "dispatchedAt", "title", "下发时间", "type", "date"));
        fields.add(Map.of("field", "completionStatus", "title", "调研完成状态", "type", "string"));
        fields.add(Map.of("field", "recordCount", "title", "调研记录数", "type", "number"));
        return Map.of("data", data, "fields", fields);
    }

    public static boolean canManage()
    {
        return SecurityUtils.isAdmin(SecurityUtils.getUserId()) || CrmRoleLevelUtils.isDataEntry(CrmRoleLevelUtils.getCurrentResolvedUser());
    }

    private void management()
    {
        if (!canManage()) throw new ServiceException("仅内置管理员、部门管理员可管理市场调研任务");
    }

    private boolean manages(Task task)
    {
        return canManage() && (SecurityUtils.isAdmin(SecurityUtils.getUserId()) || !mapper.records(task.id,
            new ArrayList<>(CrmDataScopeUtils.getBusinessUnitUserIds(CrmRoleLevelUtils.getCurrentResolvedUser())), false).isEmpty());
    }

    private List<Long> readIds(String requested)
    {
        BaseEntity query = new BaseEntity();
        if (requested != null) query.getParams().put("dataScope", requested);
        CrmBusinessPromotionPermissionUtils.applyReadScope(query);
        Object ids = query.getParams().get("responsibleUserIdScope");
        if (ids == null) return null;
        List<Long> result = ((Collection<?>)ids).stream().map(value -> Long.valueOf(value.toString())).toList();
        return result.isEmpty() ? List.of(-1L) : result;
    }

    public List<Task> tasks(boolean management)
    {
        if (management) management();
        Set<Long> visible = new HashSet<>();
        for (Record row : mapper.records(null, readIds(null), false)) visible.add(row.taskId);
        List<Task> result = mapper.tasks().stream().filter(task -> management ? manages(task) : visible.contains(task.id) || manages(task)).map(this::decode).toList();
        Map<String, Long> names = result.stream().collect(java.util.stream.Collectors.groupingBy(task -> task.name, java.util.stream.Collectors.counting()));
        Map<Long, String> departments = new HashMap<>();
        for (Task task : result) task.displayName = names.get(task.name) > 1 ? departments.computeIfAbsent(task.deptId == null ? 0L : task.deptId, id -> {
            if (id == 0) return "管理员";
            var dept = com.ruoyi.common.utils.spring.SpringUtils.getBean(SysDeptMapper.class).selectDeptById(id);
            return dept == null || dept.getDeptName() == null ? "部门" + id : dept.getDeptName();
        }) + "-" + task.name : task.name;
        return result;
    }

    private Long taskDepartment()
    {
        Long id = CrmDataScopeUtils.businessUnitDeptId(CrmRoleLevelUtils.getCurrentResolvedUser().getDeptId());
        return id == null ? 0L : id;
    }

    public Task task(Long id, boolean lock)
    {
        Task task = mapper.task(id, lock);
        if (task == null) throw new ServiceException("任务不存在");
        if (!manages(task) && mapper.records(id, readIds(null), false).isEmpty()) throw new ServiceException("无权访问该任务");
        return decode(task);
    }

    private Task decode(Task task) {
        task.fields = JSON.parseArray(task.rulesJson, Field.class);
        task.rulesVersion = UUID.nameUUIDFromBytes(task.rulesJson.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        task.analysis = task.analysisJson == null ? null : JSON.parseObject(task.analysisJson, Analysis.class);
        if (task.analysis != null)
        {
            task.analysis.completionMode = "manual";
            task.analysis.metrics.removeIf(metric -> task.fields.stream().noneMatch(field -> field.id.equals(metric.fieldId)));
        }
        List<Record> visible = mapper.records(task.id, readIds(null), false);
        task.recordCount = visible.size();
        task.completedCount = visible.stream().filter(row -> Boolean.TRUE.equals(row.completed)).count();
        task.canConfigureAnalysis = manages(task) && (SecurityUtils.isAdmin(SecurityUtils.getUserId())
            || mapper.records(task.id, null, false).stream().allMatch(row -> CrmDataScopeUtils.getBusinessUnitUserIds(CrmRoleLevelUtils.getCurrentResolvedUser()).contains(row.responsibleUserId)));
        return task;
    }
    private Record decode(Record row) { row.values = new LinkedHashMap<>(JSON.parseObject(row.valuesJson, new com.alibaba.fastjson2.TypeReference<Map<String, String>>() {})); return row; }

    private void active(Task task) { if (!"进行中".equals(task.status)) throw new ServiceException("任务已完成，记录只读；请先将需要维护的记录改为未完成"); }

    private void writable(Long owner)
    {
        if (owner == null) throw new ServiceException("客户经理账号不能为空");
        if (canManage())
        {
            if (SecurityUtils.isAdmin(SecurityUtils.getUserId()) || CrmDataScopeUtils.getBusinessUnitUserIds(CrmRoleLevelUtils.getCurrentResolvedUser()).contains(owner)) return;
        }
        else if (Objects.equals(owner, SecurityUtils.getUserId()) || CrmNamedDataExemption.isCurrentDelegatedTarget(MODULE, owner)) return;
        throw new ServiceException("客户经理不在当前账号可维护范围内");
    }

    private void resolve(Record row, List<Map<String, Object>> accounts)
    {
        List<Map<String, Object>> matches = accounts.stream().filter(user -> Objects.equals(user.get("nickName"), row.serviceManager)).toList();
        if (matches.size() != 1) throw new ServiceException("客户经理“" + row.serviceManager + "”必须唯一匹配有效账号");
        Long id = ((Number)matches.get(0).get("userId")).longValue();
        if (row.responsibleUserId != null && !row.responsibleUserId.equals(id)) throw new ServiceException("客户经理姓名与账号不一致");
        row.responsibleUserId = id; writable(id);
    }

    private void verify(Preview preview, Task task, boolean append)
    {
        List<Map<String, Object>> accounts = users.selectAllActiveUserBriefs();
        Set<List<Object>> keys = new HashSet<>();
        for (Record row : preview.rows)
        {
            try
            {
                resolve(row, accounts);
                if (!Objects.equals(preview.taskName, row.taskName) || task != null && !Objects.equals(task.name, row.taskName)) throw new ServiceException("任务名称与当前任务不一致");
                List<String> invalid = CrmMarketResearchExcel.validate(preview.fields, row, false);
                if (!invalid.isEmpty()) throw new ServiceException(String.join("；", invalid));
                if (!keys.add(List.of(row.taskName, row.responsibleUserId, row.institutionName))) throw new ServiceException("同文件三项业务主键重复");
                if (task != null)
                {
                    row.taskId = task.id;
                    Record existing = mapper.byKey(row);
                    if (!append && existing != null) writable(existing.responsibleUserId);
                }
            }
            catch (RuntimeException error) { preview.errors.add(preview.sheet + " 第" + row.excelRow + "行：" + error.getMessage()); }
        }
    }

    public Preview preview(Workbook wb, Long appendTaskId)
    {
        management();
        Task existing = appendTaskId == null ? null : task(appendTaskId, false);
        if (existing != null) { if (!manages(existing)) throw new ServiceException("无权管理任务"); active(existing); }
        Preview preview = CrmMarketResearchExcel.parse(wb, null); preview.appendTaskId = appendTaskId;
        if (existing != null)
        {
            // 原样表头可不重复标注非必填；追加时沿用已保存规则。
            if (preview.fields.size() != existing.fields.size()) preview.errors.add("追加名单表样与任务不一致");
            else for (int i = 0; i < preview.fields.size(); i++)
            {
                Field supplied = preview.fields.get(i), fixed = existing.fields.get(i);
                if (!Objects.equals(supplied.label, fixed.label) || !supplied.options.equals(fixed.options)) preview.errors.add("追加名单字段或枚举与任务不一致：" + fixed.label);
            }
            if (preview.errors.isEmpty()) preview = CrmMarketResearchExcel.parse(wb, existing.fields, true);
            preview.appendTaskId = appendTaskId; preview.rulesVersion = existing.rulesVersion;
            preview.fields = existing.fields;
        }
        else
        {
            String name = preview.taskName; Long department = taskDepartment();
            if (mapper.tasks().stream().anyMatch(t -> Objects.equals(t.name, name) && Objects.equals(t.deptId == null ? 0L : t.deptId, department))) preview.errors.add("本部门任务名称已存在；请使用追加名单或另建不同名称任务");
        }
        verify(preview, existing, true);
        if (preview.errors.isEmpty())
        {
            preview.token = UUID.randomUUID().toString();
            redis.setCacheObject(previewKey(preview.token), JSON.toJSONString(preview), 1, TimeUnit.HOURS);
        }
        return preview;
    }

    private String previewKey(String token)
    {
        if (token == null || !token.matches("[a-f0-9-]{36}")) throw new ServiceException("解析凭据无效");
        return "crm:marketResearch:preview:" + SecurityUtils.getUserId() + ":" + token;
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public Task confirm(String token)
    {
        return confirm(token, null);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public Task confirm(String token, Analysis analysis)
    {
        management();
        String cached = redis.getCacheObject(previewKey(token));
        if (cached == null) throw new ServiceException("解析结果已过期，请重新上传");
        Preview preview = JSON.parseObject(cached, Preview.class);
        Task task;
        if (preview.appendTaskId == null)
        {
            task = mapper.byRequest(token);
            if (task != null) { if (!manages(task)) throw new ServiceException("无权管理任务"); return decode(task); }
            task = new Task(); task.name = preview.taskName; task.rulesJson = JSON.toJSONString(preview.fields);
            task.analysis = new Analysis(); task.analysis.completionMode = "manual";
            task.analysis.version = UUID.randomUUID().toString();
            task.analysisJson = JSON.toJSONString(task.analysis);
            task.requestKey = token; task.deptId = taskDepartment();
            task.createBy = SecurityUtils.getUsername(); task.createTime = new Date(); task.status = "进行中"; task.fields = preview.fields;
            // 数据库唯一键防止并发重复；冲突事务全部回滚，重试读取原确认结果。
            mapper.insertTask(task);
        }
        else
        {
            task = task(preview.appendTaskId, true);
            if (!manages(task)) throw new ServiceException("无权管理任务");
            if (mapper.batchCount(token) > 0) return task;
            active(task);
            if (!Objects.equals(preview.rulesVersion, task.rulesVersion)) throw new ServiceException("任务表样已更新，请重新上传解析");
        }
        preview.errors.clear(); verify(preview, task, true);
        if (!preview.errors.isEmpty()) throw new ServiceException(String.join("\n", preview.errors));
        lockOwners(preview.rows);
        for (Record row : preview.rows) { row.taskId = task.id; if (mapper.byKey(row) != null) continue; row.batchKey = token; row.completed = false; insert(row); }
        return task;
    }

    private void lockOwners(List<Record> records)
    {
        records.stream().map(row -> row.responsibleUserId).distinct().sorted().forEach(id -> {
            CrmWeeklyUpdateLog key = new CrmWeeklyUpdateLog(); key.setUserId(id); key.setUserName(records.stream().filter(row -> id.equals(row.responsibleUserId)).findFirst().get().serviceManager);
            key.setModuleType(MODULE); key.setWeekKey(weekly.getCurrentWeekKey()); logs.ensureSubmissionLog(key); logs.selectSubmissionForUpdate(key);
        });
    }

    private void changed(Record row) { weekly.recordUpdate(row.responsibleUserId, row.serviceManager, MODULE, 1); }
    private void insert(Record row)
    {
        row.dispatchedAt = new Date(); row.createTime = row.dispatchedAt; row.updateTime = row.dispatchedAt;
        row.createBy = SecurityUtils.getUsername(); row.updateBy = row.createBy; row.valuesJson = JSON.toJSONString(row.values);
        mapper.insert(row); changed(row);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public int save(Record row, boolean update)
    {
        Record existing = update ? mapper.record(row.id) : null;
        if (update && existing == null) throw new ServiceException("记录不存在");
        if (existing != null)
        {
            writable(existing.responsibleUserId);
            if (!Objects.equals(row.taskId, existing.taskId) || !Objects.equals(row.responsibleUserId, existing.responsibleUserId)
                || !Objects.equals(row.institutionName, existing.institutionName) || !Objects.equals(row.taskName, existing.taskName)
                || !Objects.equals(row.serviceManager, existing.serviceManager)) throw new ServiceException("任务名称、客户经理、机构名称主键只读");
        }
        Task task = task(row.taskId, true); active(task);
        // 在任务行锁内重新读取，避免保存/导入覆盖刚刚确认完成的反馈。
        if (update)
        {
            existing = mapper.record(row.id);
            if (existing == null) throw new ServiceException("记录已变更，请刷新列表");
            if (Boolean.TRUE.equals(existing.completed)) throw new ServiceException("记录已完成，只读；请先改为未完成");
        }
        if (!update) resolve(row, users.selectAllActiveUserBriefs()); else writable(row.responsibleUserId);
        if (!Objects.equals(row.rulesVersion, task.rulesVersion)) throw new ServiceException("任务表样已更新，请刷新任务后重新填写");
        if (!Objects.equals(task.name, row.taskName)) throw new ServiceException("任务名称不一致");
        Set<String> fields = new HashSet<>(); task.fields.forEach(field -> fields.add(field.id));
        if (row.values == null || !fields.containsAll(row.values.keySet())) throw new ServiceException("数据包含任务规则以外的字段");
        List<String> errors = CrmMarketResearchExcel.validate(task.fields, row, false);
        if (!errors.isEmpty()) throw new ServiceException(String.join("；", errors));
        lockOwners(List.of(row));
        if (!update)
        {
            row.id = null; row.batchKey = null;
            row.completed = false;
            if (mapper.byKey(row) != null) throw new ServiceException("相同任务、客户经理、机构名称已存在，请编辑原记录");
            insert(row);
        }
        else
        {
            Map<String, String> values = decode(existing).values;
            task.fields.forEach(field -> values.remove(field.id));
            values.putAll(row.values); row.values = values;
            row.valuesJson = JSON.toJSONString(row.values); row.updateBy = SecurityUtils.getUsername(); row.updateTime = new Date();
            mapper.update(row); changed(row);
        }
        return 1;
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public int importData(Workbook wb, Long taskId)
    {
        Task task = task(taskId, true); active(task);
        Preview parsed = CrmMarketResearchExcel.parse(wb, task.fields); verify(parsed, task, false);
        if (!parsed.errors.isEmpty()) throw new ServiceException(String.join("\n", parsed.errors));
        lockOwners(parsed.rows);
        for (Record row : parsed.rows)
        {
            row.rulesVersion = task.rulesVersion;
            Record existing = mapper.byKey(row);
            if (existing != null) row.id = existing.id;
            save(row, existing != null);
        }
        return parsed.rows.size();
    }

    private List<Record> selectedRecords(List<Long> ids, boolean lock)
    {
        if (ids == null || ids.isEmpty() || ids.size() > 100 || ids.stream().anyMatch(id -> id == null || id <= 0)) throw new ServiceException("请选择最多100条有效记录");
        List<Record> records = ids.stream().distinct().map(id -> { Record row = mapper.record(id); if (row == null) throw new ServiceException("记录不存在，请刷新列表"); return row; }).toList();
        records.stream().map(row -> row.taskId).distinct().sorted().forEach(id -> task(id, lock));
        if (lock) records = records.stream().map(row -> { Record current = mapper.record(row.id); if (current == null) throw new ServiceException("记录已变更，请刷新列表"); return current; }).toList();
        records.forEach(row -> writable(row.responsibleUserId));
        return records;
    }

    public Map<String, Object> deletionPreview(Long[] ids)
    {
        if (!CrmRoleLevelUtils.canDelete()) throw new ServiceException("无权删除市场调研记录");
        List<Record> records = selectedRecords(ids == null ? null : Arrays.asList(ids), false);
        boolean wholeTask = records.stream().map(row -> row.taskId).distinct().count() == 1
            && mapper.records(records.get(0).taskId, null, false).size() == records.size();
        return Map.of("wholeTask", wholeTask, "count", records.size());
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public int delete(Long[] ids)
    {
        return delete(ids, false);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public int delete(Long[] ids, boolean wholeTask)
    {
        if (!CrmRoleLevelUtils.canDelete()) throw new ServiceException("无权删除市场调研记录");
        List<Record> records = selectedRecords(ids == null ? null : Arrays.asList(ids), true);
        if (wholeTask && (records.stream().map(row -> row.taskId).distinct().count() != 1
            || mapper.records(records.get(0).taskId, null, false).size() != records.size()))
            throw new ServiceException("任务名单已变化，请刷新并重新核对删除范围");
        lockOwners(records);
        records.forEach(row -> { mapper.delete(row.id); changed(row); });
        records.stream().map(row -> row.taskId).distinct().forEach(mapper::deleteEmptyTask);
        return records.size();
    }

    public List<Record> rows(Long taskId, Map<String, String> filters)
    {
        Task task = task(taskId, false);
        String sort = filters.get("orderByColumn");
        Field order = sort == null ? null : task.fields.stream().filter(field -> field.id.equals(sort)).findFirst().orElseThrow(() -> new ServiceException("排序字段不属于当前任务"));
        Map<String, List<String>> columns = filters.get("columnFilters") == null ? Map.of() : JSON.parseObject(filters.get("columnFilters"), new com.alibaba.fastjson2.TypeReference<Map<String, List<String>>>() {});
        if (columns.keySet().stream().anyMatch(key -> task.fields.stream().noneMatch(field -> field.id.equals(key)))) throw new ServiceException("筛选字段不属于当前任务");
        List<Record> result = new ArrayList<>();
        // ponytail: 完整授权结果内排序后分页；单任务超过万条时改为按规则白名单生成JSON字段SQL排序。
        for (Record row : mapper.records(taskId, readIds(filters.get("params[dataScope]")), false))
        {
            decode(row);
            row.rulesVersion = task.rulesVersion;
            row.values.keySet().removeIf(key -> task.fields.stream().noneMatch(field -> field.id.equals(key)));
            row.completionStatus = CrmMarketResearchAnalysis.completion(task, row);
            if (filters.containsKey("institutionName") && !row.institutionName.contains(filters.get("institutionName"))) continue;
            if (columns.entrySet().stream().anyMatch(entry -> !entry.getValue().contains(CrmMarketResearchExcel.value(row, task.fields.stream().filter(field -> field.id.equals(entry.getKey())).findFirst().get())))) continue;
            if (filters.containsKey("ids") && !Arrays.asList(filters.get("ids").split(",")).contains(row.id.toString())) continue;
            result.add(row);
        }
        if (order != null)
        {
            if (!Set.of("asc", "desc").contains(filters.getOrDefault("isAsc", "asc"))) throw new ServiceException("排序方向无效");
            Comparator<Record> comparator = Comparator.comparing(row -> CrmMarketResearchExcel.value(row, order), (a,b) -> {
                if (a.isBlank() || b.isBlank()) return Boolean.compare(a.isBlank(), b.isBlank());
                if ("number".equals(order.type)) return new BigDecimal(a).compareTo(new BigDecimal(b));
                return java.text.Collator.getInstance(Locale.CHINA).compare(a,b);
            });
            result.sort("desc".equals(filters.get("isAsc")) ? comparator.reversed() : comparator);
        }
        return result;
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void rules(Long id, Rules request)
    {
        management(); Task task = task(id, true); active(task);
        if (!task.canConfigureAnalysis) throw new ServiceException("表样影响整个任务，请由可管理全部名单的管理员修改");
        if (request == null || !Objects.equals(task.rulesVersion, request.version)) throw new ServiceException("任务表样已更新，请关闭窗口并刷新任务后重试");
        if (request.fields == null || request.fields.size() < 3 || request.fields.size() > org.apache.poi.ss.SpreadsheetVersion.EXCEL2007.getMaxColumns()) throw new ServiceException("表样字段数量无效");
        Set<String> ids = new HashSet<>(), labels = new HashSet<>();
        for (Field field : request.fields)
        {
            if (field == null || field.id == null || !ids.add(field.id) || field.label == null || field.label.isBlank()
                || field.label.length() > 200 || !field.label.equals(field.label.trim()) || field.label.matches(".*[（(]非必填[）)]$")
                || !labels.add(field.label) || field.type == null || !Set.of("text", "number", "date").contains(field.type)
                || field.options == null || field.options.size() > 100 || new HashSet<>(field.options).size() != field.options.size()
                || field.options.stream().anyMatch(value -> value == null || value.isBlank() || value.length() > 200)
                || !field.options.isEmpty() && !"text".equals(field.type)) throw new ServiceException("字段名称、类型或枚举无效（枚举最多100项，每项200字且不可重复）");
            Field previous = task.fields.stream().filter(old -> old.id.equals(field.id)).findFirst().orElse(null);
            if (previous == null && !field.id.matches("new_[0-9]+")) throw new ServiceException("新增字段标识无效");
            if (CrmMarketResearchExcel.KEYS.containsValue(field.id) && !JSON.toJSONString(previous).equals(JSON.toJSONString(field))) throw new ServiceException("三项主键字段不可修改");
        }
        if (!ids.containsAll(CrmMarketResearchExcel.KEYS.values())
            || !task.fields.stream().filter(field -> CrmMarketResearchExcel.KEYS.containsValue(field.id)).map(field -> field.id).toList()
                .equals(request.fields.stream().filter(field -> CrmMarketResearchExcel.KEYS.containsValue(field.id)).map(field -> field.id).toList())) throw new ServiceException("三项主键字段不可删除或改变顺序");
        if (JSON.toJSONString(task.fields).equals(JSON.toJSONString(request.fields))) return;
        List<Record> records = mapper.records(id, null, false);
        for (Record row : records)
        {
            List<String> errors = CrmMarketResearchExcel.validate(request.fields, decode(row), false);
            if (!errors.isEmpty()) throw new ServiceException("无法修改表样，机构“" + row.institutionName + "”的已有填写不符合新规则：" + String.join("；", errors));
        }
        request.fields.stream().filter(field -> field.id.startsWith("new_")).forEach(field -> field.id = "f_" + UUID.randomUUID());
        lockOwners(records);
        task.rulesJson = JSON.toJSONString(request.fields); mapper.rules(task);
        records.stream().collect(java.util.stream.Collectors.toMap(row -> row.responsibleUserId, row -> row, (a,b) -> a)).values().forEach(this::changed);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> completion(Completion request)
    {
        if (request == null || request.status == null || !Set.of("completed", "incomplete").contains(request.status)) throw new ServiceException("请选择有效完成状态");
        List<Record> records = selectedRecords(request.ids, true);
        if ("completed".equals(request.status))
        {
            Map<Long, Task> tasks = new HashMap<>(); List<String> errors = new ArrayList<>(), missing = new ArrayList<>();
            for (Record row : records)
            {
                Task task = tasks.computeIfAbsent(row.taskId, id -> task(id, false));
                for (String error : CrmMarketResearchExcel.validate(task.fields, decode(row), false))
                    errors.add("任务“" + task.name + "” / 机构“" + row.institutionName + "”：" + error);
                for (Field field : task.fields)
                    if (!CrmMarketResearchExcel.KEYS.containsValue(field.id) && field.required && CrmMarketResearchExcel.value(row, field).isBlank())
                        missing.add("任务“" + task.name + "” / 机构“" + row.institutionName + "”：" + field.label + "不能为空");
            }
            if (!errors.isEmpty()) throw new ServiceException(String.join("\n", errors));
            if (!request.force && !missing.isEmpty()) return Map.of("updated", false, "count", 0, "missing", missing);
        }
        lockOwners(records);
        for (Record row : records)
        {
            row.completed = "completed".equals(request.status);
            row.updateBy = SecurityUtils.getUsername(); row.updateTime = new Date(); mapper.completion(row); changed(row);
        }
        return Map.of("updated", true, "count", records.size(), "missing", List.of());
    }

    public List<String> weeklyErrors(Long userId)
    {
        Map<Long, Task> tasks = new HashMap<>(); List<String> errors = new ArrayList<>();
        for (Record row : mapper.records(null, List.of(userId), true))
        {
            Task task = tasks.computeIfAbsent(row.taskId, id -> decode(mapper.task(id, false))); decode(row);
            for (String error : CrmMarketResearchExcel.validate(task.fields, row, true)) errors.add("任务“" + task.name + "” / 机构“" + row.institutionName + "”：" + error);
        }
        return errors;
    }

    public List<Map<String, Object>> dashboardRows(Map<String, String> filters)
    {
        String period = filters.getOrDefault("period", "all");
        if (!Set.of("all", "week", "month", "year").contains(period)) throw new ServiceException("统计期间无效");
        List<Map<String, Object>> result = new ArrayList<>();
        Map<Long, Task> taskCache = tasks(false).stream().collect(java.util.stream.Collectors.toMap(task -> task.id, task -> task));
        boolean taskAnalysis = "true".equals(filters.get("taskAnalysis"));
        if (filters.containsKey("analysisMetric") && (!taskAnalysis || !filters.containsKey("taskId"))) throw new ServiceException("分析明细必须指定任务");
        LocalDate today = CrmDashboardYearScope.today();
        for (Record record : mapper.records(null, readIds(null), false))
        {
            Task currentTask = taskCache.get(record.taskId);
            if (currentTask == null) continue;
            if (!CrmDashboardQueryScope.matchesCompleted(record.responsibleUserId, Map.of("客户名称", record.institutionName, "客户经理", record.serviceManager, "任务名称", record.taskName), "客户经理")) continue;
            if (!inPeriod(record.dispatchedAt, period, today, CrmDashboardYearScope.year())) continue;
            Map<String, Object> row = new LinkedHashMap<>(); row.put("id", record.id); row.put("taskId", record.taskId); row.put("taskName", currentTask.displayName);
            row.put("responsibleUserId", record.responsibleUserId); row.put("serviceManager", record.serviceManager); row.put("customerName", record.institutionName);
            row.put("institutionName", record.institutionName); row.put("dispatchedAt", record.dispatchedAt);
            if (List.of("taskName", "serviceManager", "customerName").stream().anyMatch(key -> filters.containsKey(key) && !Objects.equals(row.get(key), filters.get(key)))) continue;
            if (filters.containsKey("taskId") && !record.taskId.toString().equals(filters.get("taskId"))) continue;
            if (filters.containsKey("responsibleUserId") && !record.responsibleUserId.toString().equals(filters.get("responsibleUserId"))) continue;
            if (taskAnalysis || filters.containsKey("taskId") || filters.containsKey("taskName"))
            {
                Task task = taskCache.computeIfAbsent(record.taskId, id -> decode(mapper.task(id, false))); decode(record);
                if (taskAnalysis)
                {
                    if (filters.containsKey("analysisVersion") && (task.analysis == null || !Objects.equals(task.analysis.version, filters.get("analysisVersion")))) throw new ServiceException("分析配置已更新，请刷新看板后查看");
                    row.put("completionStatus", CrmMarketResearchAnalysis.completion(task, record));
                    if (filters.containsKey("completionStatus") && !Objects.equals(row.get("completionStatus"), filters.get("completionStatus"))) continue;
                }
                for (Field field : task.fields)
                    if (!CrmMarketResearchExcel.KEYS.containsValue(field.id))
                    {
                        String value = record.values.get(field.id);
                        row.put(field.id, value == null || value.isBlank() ? value : "number".equals(field.type) ? new BigDecimal(value)
                            : "date".equals(field.type) ? CrmExcelDates.format(CrmExcelDates.parse(value, field.label)) : value);
                    }
                if (taskAnalysis && filters.containsKey("analysisMetric"))
                {
                    int index;
                    try { index = Integer.parseInt(filters.get("analysisMetric")); } catch (NumberFormatException error) { throw new ServiceException("分析项无效"); }
                    if (task.analysis == null || index < 0 || index >= task.analysis.metrics.size()) throw new ServiceException("分析项不存在，请刷新看板");
                    AnalysisMetric metric = task.analysis.metrics.get(index);
                    if (!CrmMarketResearchAnalysis.matches(row, metric, filters.get("analysisValue"), "distribution".equals(metric.kind))) continue;
                }
            }
            result.add(row);
        }
        return result;
    }

    public List<Map<String, Object>> dashboardTaskAnalysis()
    {
        List<Map<String, Object>> complete = dashboardRows(Map.of("period", "all", "taskAnalysis", "true"));
        Map<Long, Task> tasks = new HashMap<>();
        List<Map<String, Object>> result = new ArrayList<>();
        for (String period : List.of("all", "week", "month", "year"))
        {
            Map<Long, List<Map<String, Object>>> grouped = new LinkedHashMap<>();
            complete.stream().filter(row -> inPeriod((Date)row.get("dispatchedAt"), period, CrmDashboardYearScope.today(), CrmDashboardYearScope.year()))
                .forEach(row -> grouped.computeIfAbsent(((Number)row.get("taskId")).longValue(), ignored -> new ArrayList<>()).add(row));
            grouped.forEach((id, rows) -> {
                Map<String, Object> summary = CrmMarketResearchAnalysis.summary(tasks.computeIfAbsent(id, key -> decode(mapper.task(key, false))), rows);
                summary.put("name", rows.get(0).get("taskName"));
                summary.put("period", period); result.add(summary);
            });
        }
        return result;
    }

    public Map<String, Object> dashboardOverview()
    {
        List<Map<String, Object>> periods = new ArrayList<>(), analysis = new ArrayList<>();
        List<String> dimensions = List.of("taskName", "serviceManager", "customerName");
        List<Map<String,Object>> complete = dashboardRows(Map.of("period", "all"));
        for (String period : List.of("all", "week", "month", "year"))
        {
            List<Map<String, Object>> rows = complete.stream().filter(row -> inPeriod((Date)row.get("dispatchedAt"), period, CrmDashboardYearScope.today(), CrmDashboardYearScope.year())).toList();
            Map<String, Object> total = summarize(rows); total.put("period", period); periods.add(total);
            Map<List<String>, List<Map<String,Object>>> groups = new LinkedHashMap<>();
            for (Map<String,Object> row : rows) for (int depth = 1; depth <= 3; depth++)
                groups.computeIfAbsent(dimensions.subList(0, depth).stream().map(key -> row.get(key).toString()).toList(), ignored -> new ArrayList<>()).add(row);
            groups.forEach((key, records) -> { Map<String,Object> group = summarize(records); group.put("period", period); for (int i=0;i<key.size();i++) group.put(dimensions.get(i),key.get(i)); analysis.add(group); });
        }
        return Map.of("keyMetrics", periods.get(0), "periodStats", periods, "analysisStats", analysis, "generatedAt", LocalDateTime.now(CrmExcelDates.ZONE).toString());
    }

    public static boolean inPeriod(Date dispatched, String period, LocalDate today, int year)
    {
        if ("all".equals(period)) return true;
        if (dispatched == null) return false;
        LocalDate date = java.time.Instant.ofEpochMilli(dispatched.getTime()).atZone(CrmExcelDates.ZONE).toLocalDate();
        LocalDate friday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.FRIDAY));
        return switch (period) {
            case "week" -> !date.isBefore(friday.minusDays(7)) && date.isBefore(friday);
            case "month" -> date.getYear() == today.getYear() && date.getMonth() == today.getMonth();
            case "year" -> date.getYear() == year;
            default -> false;
        };
    }

    public Map<String, String> detailColumns(Map<String, String> filters)
    {
        Map<String,String> columns = new LinkedHashMap<>();
        columns.put("taskName", "任务名称"); columns.put("serviceManager", "客户经理"); columns.put("institutionName", "机构名称"); columns.put("dispatchedAt", "下发时间");
        if ("true".equals(filters.get("taskAnalysis"))) columns.put("completionStatus", "调研完成状态");
        if (filters.containsKey("taskId") || filters.containsKey("taskName"))
        {
            List<Task> selected = tasks(false).stream().filter(task -> filters.containsKey("taskId") ? task.id.toString().equals(filters.get("taskId")) : task.displayName.equals(filters.get("taskName"))).toList();
            if (selected.size() != 1) throw new ServiceException("任务不存在或无权访问");
            for (Field field : selected.get(0).fields) if (!CrmMarketResearchExcel.KEYS.containsValue(field.id)) columns.put(field.id, field.label);
        }
        return columns;
    }

    public static Map<String, Object> summarize(List<Map<String, Object>> rows)
    {
        Map<String,Object> result = new LinkedHashMap<>(); result.put("recordCount", rows.size());
        for (var entry : Map.of("taskCount", "taskId", "managerCount", "responsibleUserId", "customerCount", "institutionName").entrySet())
            result.put(entry.getKey(), rows.stream().map(row -> row.get(entry.getValue())).distinct().count());
        return result;
    }
}
