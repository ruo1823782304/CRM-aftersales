package com.ruoyi.system.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.CrmSignForecastRules.Field;
import com.ruoyi.system.utils.CrmRecordSort;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.*;
import static com.ruoyi.system.service.CrmSignForecastRules.*;

@Service
public class CrmSignForecastService
{
    private final NamedParameterJdbcTemplate jdbc;
    private final SysUserMapper users;
    private final ObjectMapper json = new ObjectMapper();
    private final CrmFieldDeployment deployment;
    private static final Set<String> FILTER_COLUMNS = Set.of("originalUsage", "usageStatus", "signedLastYear",
        "forecastStatus", "maintainType", "signMonth", "invoiceMonth", "differenceReason");
    public CrmSignForecastService(javax.sql.DataSource source, SysUserMapper users, CrmFieldDeployment deployment)
    { this.jdbc = new NamedParameterJdbcTemplate(source); this.users = users; this.deployment=deployment; }

    private SysUser viewer() { return users.selectUserById(SecurityUtils.getUserId()); }
    public boolean admin() { return isAdmin(viewer().getUserName()) || com.ruoyi.system.utils.CrmRoleLevelUtils.isDataEntry(viewer()); }
    private List<Long> scope(boolean write)
    {
        SysUser user = viewer();
        if (!user.isAdmin() && com.ruoyi.system.utils.CrmRoleLevelUtils.LEVEL_STAFF.equals(com.ruoyi.system.utils.CrmRoleLevelUtils.getRoleLevel(user)))
            return CrmDataScopeUtils.getBusinessUnitUserIds(user).contains(user.getUserId()) ? List.of(user.getUserId()) : List.of(-1L);
        if (!write) {
            Set<Long> ids = CrmDataScopeUtils.getReadableUserIds(user);
            return ids == null ? null : ids.isEmpty() ? List.of(-1L) : new ArrayList<>(ids);
        }
        if (com.ruoyi.system.utils.CrmRoleLevelUtils.isDataEntry(user))
        {
            Set<Long> ids = CrmDataScopeUtils.getBusinessUnitUserIds(user);
            return ids.isEmpty() ? List.of(-1L) : new ArrayList<>(ids);
        }
        if (isAdmin(user.getUserName())) return null;
        Set<Long> ids = new LinkedHashSet<>();
        if (isManager(user.getUserName()) && user.getDeptId() != null)
            ids.addAll(users.selectUserIdsByDeptIdAndChildren(user.getDeptId()));
        ids.add(user.getUserId());
        return new ArrayList<>(ids);
    }
    public List<Field> fields()
    {
        try {
            String text = jdbc.queryForObject("select fields_json from crm_sign_forecast_settings where id=1", Map.of(), String.class);
            return json.readValue(text, new TypeReference<List<Field>>() {});
        } catch (Exception e) { throw new ServiceException("新签预测字段配置读取失败，请检查数据库迁移"); }
    }
    public Map<String, Object> options()
    {
        List<Long> readable = scope(false), writable = scope(true);
        String statusSql = "select distinct originalUsage from crm_sign_forecast where originalUsage is not null and originalUsage <> ''";
        List<String> originalUsageOptions = jdbc.queryForList(statusSql
            + (readable == null ? "" : " and owner_id in (:owners)") + " order by originalUsage",
            readable == null ? Map.of() : Map.of("owners", readable), String.class);
        return Map.of("fields", fields(), "version", version(), "canDelete", admin(),
            "originalUsageOptions", originalUsageOptions,
            "writableOwnerIds", writable == null ? List.of() : writable,
            "managerOptions", users.selectManagerFilterOptions(readable),
            "writableManagers", writable == null ? users.selectAllActiveUserBriefs() : users.selectUserBriefsByUserIds(writable));
    }
    public long version() { return jdbc.queryForObject("select version from crm_sign_forecast_settings where id=1", Map.of(), Long.class); }
    public Map<String,Object> list(Map<String,String> query, boolean export)
    {
        Map<String,Object> args = new HashMap<>();
        String where = " where 1=1";
        List<Long> ids = scope(false);
        if (ids != null) { where += " and owner_id in (:owners)"; args.put("owners", ids); }
        String selectedOwners = query.get("params[dataScope]");
        if ("self".equals(selectedOwners)) { where += " and owner_id = :selfOwner"; args.put("selfOwner", SecurityUtils.getUserId()); }
        if (selectedOwners != null && selectedOwners.startsWith("user:")) {
            where += " and owner_id in (:selectedOwners)";
            args.put("selectedOwners", CrmDataScopeUtils.requestedUserIds(selectedOwners, ids));
        }
        for (String key : List.of("customerName", "productName", "serviceManager", "originalUsage", "usageStatus", "signedLastYear"))
        {
            String value = query.get(key);
            if (value == null || value.isBlank()) continue;
            boolean exact = FILTER_COLUMNS.contains(key);
            where += " and `" + key + "` " + (exact ? "= :" + key : "like :" + key);
            args.put(key, exact ? value : "%" + value + "%");
        }
        for (String filterSource : List.of("columnFilters", "listFilters")) {
            for (var filter : CrmRecordSort.columnFilters(FILTER_COLUMNS, query.get(filterSource)).entrySet()) {
                String parameter = filterSource + "_" + filter.getKey();
                where += " and `" + filter.getKey() + "` in (:" + parameter + ")";
                args.put(parameter, filter.getValue());
            }
        }
        for (var filter : CrmRecordSort.columnFilters(Set.of("customerName", "productName"), query.get("textSearch")).entrySet()) {
            String parameter = "textSearch_" + filter.getKey();
            where += " and instr(coalesce(`" + filter.getKey() + "`, ''), :" + parameter + ") > 0";
            args.put(parameter, filter.getValue().get(0));
        }
        if (export && query.get("ids") != null && !query.get("ids").isBlank())
        { args.put("ids", Arrays.stream(query.get("ids").split(",")).map(Long::valueOf).toList()); where += " and id in (:ids)"; }
        Long total = jdbc.queryForObject("select count(*) from crm_sign_forecast" + where, args, Long.class);
        String order = CrmRecordSort.orderBy("signForecast", query.get("orderByColumn"), query.get("isAsc"));
        String tail = " order by " + (order == null ? "id desc" : order);
        if (!export) {
            int size = Math.min(500, Math.max(1, Integer.parseInt(query.getOrDefault("pageSize", "20"))));
            int page = Math.max(1, Integer.parseInt(query.getOrDefault("pageNum", "1")));
            args.put("size", size); args.put("offset", (long)(page-1)*size); tail += " limit :size offset :offset";
        }
        List<Map<String,Object>> rows = jdbc.queryForList("select * from crm_sign_forecast" + where + tail, args);
        List<Long> writable = scope(true);
        for (var row : rows) {
            for (var entry : row.entrySet()) if (entry.getValue() instanceof java.sql.Date date) entry.setValue(date.toString());
            row.put("difference", difference(row));
            if (!export) row.replaceAll((key, value) -> value instanceof BigDecimal amount ? amount.stripTrailingZeros().toPlainString() : value);
            row.put("canEdit", writable == null || writable.contains(((Number)row.get("owner_id")).longValue()));
        }
        return Map.of("rows", rows, "total", total, "code", 200);
    }
    private Map<String,Object> byId(long id)
    {
        List<Map<String,Object>> rows = jdbc.queryForList("select * from crm_sign_forecast where id=:id for update", Map.of("id",id));
        if (rows.isEmpty()) throw new ServiceException("记录不存在");
        return rows.get(0);
    }

    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Map<String,Object> check()
    {
        List<Field> fields = fields();
        // 不接收页面查询参数：复用列表最大可读范围，export=true取消分页上限。
        List<Map<String,Object>> rows = (List<Map<String,Object>>) list(Map.of(), true).get("rows");
        List<Map<String,Object>> problems = new ArrayList<>();
        int problemRecords = 0;
        for (var row : rows) {
            var found = CrmSignForecastRules.check(row, fields);
            if (!found.isEmpty()) problemRecords++;
            for (var problem : found) {
                Map<String,Object> item = new LinkedHashMap<>();
                item.put("recordId", row.get("id").toString());
                for (String key : List.of("customerName", "productName", "serviceManager")) item.put(key, Objects.toString(row.get(key), ""));
                item.put("fieldKey", problem.fieldKey()); item.put("field", problem.field());
                item.put("originalValue", problem.originalValue()); item.put("rule", problem.rule()); item.put("reason", problem.reason());
                problems.add(item);
            }
        }
        return Map.of("checkedRecords", rows.size(), "problemRecords", problemRecords, "problemCount", problems.size(), "problems", problems,
            "checkedAt", java.time.ZonedDateTime.now(java.time.ZoneId.of("Asia/Shanghai")).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),
            "formulaNotice", "仅检查已入库字段。历史原始Excel公式未保存，无法还原或判定其错行引用；公式引用将在导入原文件时检查。");
    }

    /** 下载只复核当前读取权限，不重新校验业务值；权限收窄或归属变化时拒绝旧清单。 */
    public void checkReadable(Collection<String> recordIds)
    {
        if (recordIds.isEmpty()) return;
        Set<Long> ids = new HashSet<>(recordIds.stream().map(Long::valueOf).toList());
        List<Long> owners = scope(false);
        Map<String,Object> args = new HashMap<>(Map.of("ids", ids));
        if (owners != null) args.put("owners", owners);
        Long count = jdbc.queryForObject("select count(*) from crm_sign_forecast where id in (:ids)" + (owners == null ? "" : " and owner_id in (:owners)"), args, Long.class);
        if (count == null || count != ids.size()) throw new ServiceException("清单中的记录已删除或读取权限已变化，请重新校验");
    }
    private void checkOwner(Object id)
    {
        List<Long> writable = scope(true);
        if (id == null || (writable != null && !writable.contains(((Number)id).longValue())))
            throw new ServiceException("无权修改该客服专员的预测数据");
    }
    @Transactional
    public void save(Map<String,Object> input, Long id)
    {
        jdbc.queryForObject("select version from crm_sign_forecast_settings where id=1 for update",Map.of(),Long.class);
        List<Field> fields = fields();
        writeRow(prepareRow(input, id, false, fields), id, fields);
    }
    private Map<String,Object> prepareRow(Map<String,Object> input, Long id, boolean importing, List<Field> fields)
    {
        boolean isAdmin=admin();
        Map<String,Object> old = id == null ? null : byId(id);
        if (old != null) checkOwner(old.get("owner_id"));
        Map<String,Object> row = new HashMap<>();
        List<String> errors = new ArrayList<>();
        if (old != null) row.putAll(old);
        for (Field f : fields) {
            if (f.key().equals("difference")) continue;
            boolean identity = Set.of("customerName", "productName", "serviceManager").contains(f.key());
            if (isAdmin || f.editable() || (old == null && identity)) row.put(f.key(), input.get(f.key()));
            else if (input.containsKey(f.key()) && !sameValue(f, input.get(f.key()), old == null ? null : old.get(f.key())))
                errors.add("无权修改字段：" + f.label());
        }
        if (!importing && !errors.isEmpty()) throw new ServiceException(errors.get(0));
        for (Field field : fields) {
            try { normalize(row, List.of(field)); }
            catch (IllegalArgumentException e) { errors.add(e.getMessage()); row.remove(field.key()); }
        }
        errors.addAll(validationErrors(row));
        if (!importing && !errors.isEmpty()) throw new ServiceException(errors.get(0));
        String name = (String)row.get("serviceManager");
        Long owner = null;
        if (importing) {
            if (name != null) {
                SysUser user = users.selectRetainedUserByNickName(name);
                if (user == null) errors.add("客服专员“" + name + "”的账号不存在或已删除");
                else owner = user.getUserId();
            }
        } else {
            List<Long> owners = jdbc.queryForList("select user_id from sys_user where nick_name=:name and status='0' and del_flag='0'", Map.of("name", name), Long.class);
            if (owners.size() != 1) throw new ServiceException("客服专员必须对应唯一有效账号");
            owner = owners.get(0);
        }
        if (owner != null) {
            try { checkOwner(owner); }
            catch (ServiceException e) { errors.add(e.getMessage()); }
        }
        if (!errors.isEmpty()) throw new ServiceException(String.join("；", errors));
        row.put("owner_id", owner);
        List<Long> duplicate = jdbc.queryForList("select id from crm_sign_forecast where customerName=:customerName and productName=:productName",row,Long.class);
        if (!duplicate.isEmpty() && !duplicate.get(0).equals(id)) throw new ServiceException("客户名称+产品名称已存在");
        return row;
    }
    private void writeRow(Map<String,Object> row, Long id, List<Field> fields)
    {
        List<String> columns = new ArrayList<>(fields.stream().map(Field::key).filter(k -> !k.equals("difference")).toList());
        columns.add("owner_id"); row.put("operator", SecurityUtils.getUsername());
        if (id == null)
            jdbc.update("insert into crm_sign_forecast (" + String.join(",",columns) + ",create_by,update_by) values (" + String.join(",",columns.stream().map(k -> ":"+k).toList()) + ",:operator,:operator)",row);
        else {
            row.put("id",id);
            jdbc.update("update crm_sign_forecast set " + String.join(",",columns.stream().map(k -> "`"+k+"`=:"+k).toList()) + ",update_by=:operator where id=:id",row);
        }
    }
    private boolean sameValue(Field f,Object a,Object b)
    {
        if (f.type().equals("amount")) {
            try { return Objects.equals(amount(a),amount(b)); }
            catch (IllegalArgumentException e) { return false; }
        }
        return Objects.toString(a, "").trim().equals(Objects.toString(b, "").trim());
    }
    @Transactional
    public Map<String,Object> importRows(List<Map<String,Object>> rows)
    {
        List<Map<String,Object>> errors = new ArrayList<>();
        Map<String,Object> result = importRows(rows, errors);
        if (!errors.isEmpty()) throw new ServiceException(errors.stream()
            .map(error -> "第" + error.get("row") + "行：" + error.get("msg"))
            .collect(java.util.stream.Collectors.joining("\n")) + "；本次导入全部未保存");
        return result;
    }
    @Transactional
    public Map<String,Object> importRows(List<Map<String,Object>> rows, List<Map<String,Object>> errors)
    {
        if (rows.isEmpty() && errors.isEmpty()) throw new ServiceException("没有可导入的数据");
        jdbc.queryForObject("select version from crm_sign_forecast_settings where id=1 for update",Map.of(),Long.class);
        List<Field> fields = fields();
        Set<List<String>> seen = new HashSet<>(); int inserted=0, updated=0;
        List<Map<String,Object>> prepared = new ArrayList<>();
        List<Long> recordIds = new ArrayList<>();
        int excelRow = 1;
        for (var row : rows) {
            excelRow++;
            try {
                List<String> key = List.of(Objects.toString(row.get("customerName"), "").trim(),Objects.toString(row.get("productName"), "").trim());
                if (!seen.add(key)) errors.add(Map.of("sheet", Objects.toString(row.get("_sheet"), "新签预测"),
                    "row", row.getOrDefault("_row", excelRow), "msg", "文件内客户名称+产品名称重复"));
                List<Long> ids = jdbc.queryForList("select id from crm_sign_forecast where customerName=:customer and productName=:product",Map.of("customer",key.get(0),"product",key.get(1)),Long.class);
                Long id = ids.isEmpty() ? null : ids.get(0);
                Map<String,Object> values = prepareRow(row, id, true, fields);
                prepared.add(values); recordIds.add(id);
                if (ids.isEmpty()) inserted++; else updated++;
            } catch (ServiceException | IllegalArgumentException e) {
                errors.add(Map.of("sheet", Objects.toString(row.get("_sheet"), "新签预测"), "row", row.getOrDefault("_row", excelRow), "msg", e.getMessage()));
            }
        }
        if (!errors.isEmpty()) return Map.of("failDetails", errors, "validationFailure", true);
        for (int i=0; i<prepared.size(); i++) {
            writeRow(prepared.get(i), recordIds.get(i), fields);
        }
        return Map.of("inserted",inserted,"updated",updated);
    }
    @Transactional
    public int delete(Long[] ids)
    {
        if (!admin()) throw new ServiceException("仅admin可以删除预测数据");
        if (ids.length == 0) throw new ServiceException("请选择记录");
        List<Long> writable = scope(true);
        return jdbc.update("delete from crm_sign_forecast where id in (:ids)"
            + (writable == null ? "" : " and owner_id in (:owners)"),
            writable == null ? Map.of("ids", Arrays.asList(ids)) : Map.of("ids", Arrays.asList(ids), "owners", writable));
    }
    @Transactional
    public void settings(List<Field> proposed, long expectedVersion)
    {
        if (!admin()) throw new ServiceException("仅admin可以修改表头和下拉选项");
        deployment.checkFiles();
        jdbc.queryForObject("select version from crm_sign_forecast_settings where id=1 for update",Map.of(),Long.class);
        List<Field> current=fields(); Set<String> labels=new HashSet<>();
        if (proposed==null || proposed.size()!=current.size()) throw new ServiceException("不允许增删业务字段");
        for (int i=0;i<current.size();i++) {
            Field a=current.get(i), b=proposed.get(i);
            if (!a.key().equals(b.key()) || !a.type().equals(b.type()) || a.editable()!=b.editable()) throw new ServiceException("不允许修改字段含义、类型或权限");
            if (b.label()==null || b.label().isBlank() || b.label().length()>100 || !labels.add(b.label().trim())) throw new ServiceException("表头不能为空、重复或超过100字");
            if (b.options()==null || (a.type().equals("enum") && (b.options().isEmpty() || b.options().stream().anyMatch(v -> v==null || v.isBlank() || v.length()>200 || !v.equals(v.trim())) || new HashSet<>(b.options()).size()!=b.options().size()))) throw new ServiceException("下拉选项不能为空、重复或含首尾空格");
            if (a.type().equals("enum")) {
                Long conflicts=jdbc.queryForObject("select count(*) from crm_sign_forecast where `"+a.key()+"` is not null and `"+a.key()+"` not in (:values)",Map.of("values",b.options()),Long.class);
                if (conflicts>0) throw new ServiceException(a.label()+"存在历史使用值，不能移除对应选项");
            }
        }
        try {
            if (jdbc.update("update crm_sign_forecast_settings set fields_json=:json,version=version+1 where id=1 and version=:version",Map.of("json",json.writeValueAsString(proposed),"version",expectedVersion))!=1) throw new ServiceException("配置已变化，请刷新后重试");
            deployment.synchronize(jdbc.getJdbcTemplate());
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw new ServiceException("配置保存失败"); }
    }
}
