package com.ruoyi.system.service.impl;

import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.domain.CrmBusinessPromotion;
import com.ruoyi.system.domain.CrmBusinessPromotionTask;
import com.ruoyi.system.domain.CrmBusinessPromotionTaskDetail;
import com.ruoyi.system.domain.CrmCustomer;
import com.ruoyi.system.mapper.CrmBusinessPromotionTaskDetailMapper;
import com.ruoyi.system.mapper.CrmBusinessPromotionTaskMapper;
import com.ruoyi.system.mapper.CrmCustomerMapper;
import com.ruoyi.system.service.ICrmBusinessPromotionService;
import com.ruoyi.system.service.ICrmBusinessPromotionTaskService;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.system.utils.CrmRoleLevelUtils;
import com.ruoyi.system.utils.CrmNamedDataExemption;

@Service
public class CrmBusinessPromotionTaskServiceImpl implements ICrmBusinessPromotionTaskService
{
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    @Autowired private CrmBusinessPromotionTaskMapper taskMapper;
    @Autowired private CrmBusinessPromotionTaskDetailMapper detailMapper;
    @Autowired private CrmCustomerMapper customerMapper;
    @Autowired private ICrmBusinessPromotionService promotionService;

    @Override
    public List<CrmBusinessPromotionTask> selectList(CrmBusinessPromotionTask query)
    {
        CrmDataScopeUtils.setResponsibleScope(query);
        List<CrmBusinessPromotionTask> rows = taskMapper.selectList(query);
        for (CrmBusinessPromotionTask row : rows) hydrateLists(row);
        return rows;
    }

    @Override
    public CrmBusinessPromotionTask selectById(Long id)
    {
        CrmBusinessPromotionTask row = taskMapper.selectById(id);
        if (row != null)
        {
            CrmBusinessPromotionTaskDetail query = new CrmBusinessPromotionTaskDetail(); query.setTaskId(id);
            query.getParams().put("includeDiscarded", true);
            CrmDataScopeUtils.setResponsibleScope(query);
            List<CrmBusinessPromotionTaskDetail> details = detailMapper.selectMyTasks(query);
            if (details.isEmpty())
            {
                var owner = com.ruoyi.common.utils.spring.SpringUtils.getBean(com.ruoyi.system.mapper.SysUserMapper.class).selectUserByUserName(row.getCreateBy());
                CrmNamedDataExemption.checkRead(owner == null ? null : owner.getUserId());
            }
            row.setTotalCount(details.size());
            row.setDispatchedCount((int)details.stream().filter(d -> "已下发".equals(d.getStatus())).count());
            row.setPendingCount((int)details.stream().filter(d -> "未下发".equals(d.getStatus())).count());
            row.setDiscardedCount((int)details.stream().filter(d -> "废弃".equals(d.getStatus())).count());
        }
        hydrateLists(row);
        return row;
    }

    @Override
    @Transactional
    public int createTask(CrmBusinessPromotionTask task)
    {
        String publicationName = trim(task.getPublicationName());
        String productModule = trim(task.getProductModule());
        List<String> versions = clean(task.getVersions());
        List<String> customerTypes = clean(task.getCustomerTypes());
        if (publicationName == null) throw new ServiceException("发文名称不能为空");
        if (productModule == null) throw new ServiceException("产品模块不能为空");
        if (versions.isEmpty()) throw new ServiceException("版本不能为空");
        if (customerTypes.isEmpty()) throw new ServiceException("客户机构类型不能为空");

        List<CrmCustomer> candidates = customerMapper.selectTaskDispatchCandidates(productModule, versions, customerTypes);
        if (candidates == null) candidates = Collections.emptyList();
        Set<Long> allowed = CrmDataScopeUtils.getOperableUserIds();
        Map<String, CrmBusinessPromotionTaskDetail> deduplicated = new LinkedHashMap<>();
        for (CrmCustomer customer : candidates)
        {
            String manager = trim(customer.getCustomerManager());
            String customerName = trim(customer.getCustomerName());
            if (manager == null || customerName == null) continue;
            Long managerId = CrmResponsibleUserUtils.resolveUserIdByNickName(manager);
            if (managerId == null || allowed != null && !allowed.contains(managerId)) continue;
            String key = managerId + "|" + customerName + "|" + productModule;
            if (deduplicated.containsKey(key)) continue;
            CrmBusinessPromotionTaskDetail detail = new CrmBusinessPromotionTaskDetail();
            detail.setPublicationName(publicationName);
            detail.setServiceManager(manager);
            detail.setResponsibleUserId(managerId);
            detail.setCustomerName(customerName);
            detail.setProductName(productModule);
            detail.setVersion(customer.getVersion());
            detail.setCustomerType(customer.getCustomerType());
            detail.setStatus("未下发");
            detail.setCreateTime(DateUtils.getNowDate());
            detail.setUpdateTime(DateUtils.getNowDate());
            deduplicated.put(key, detail);
        }
        if (deduplicated.isEmpty()) throw new ServiceException("没有匹配到可下发的有效客户数据");

        task.setPublicationName(publicationName);
        task.setProductModule(productModule);
        task.setVersions(versions);
        task.setCustomerTypes(customerTypes);
        task.setVersionList(String.join(",", versions));
        task.setCustomerTypeList(String.join(",", customerTypes));
        task.setStatus("未下发");
        task.setCreateBy(SecurityUtils.getUsername());
        task.setCreateTime(DateUtils.getNowDate());
        task.setUpdateTime(DateUtils.getNowDate());
        taskMapper.insert(task);

        List<CrmBusinessPromotionTaskDetail> details = new ArrayList<>(deduplicated.values());
        for (CrmBusinessPromotionTaskDetail detail : details) detail.setTaskId(task.getId());
        detailMapper.batchInsert(details);
        return details.size();
    }

    @Override public List<CrmBusinessPromotionTaskDetail> selectDetails(Long taskId) {
        CrmBusinessPromotionTaskDetail query = new CrmBusinessPromotionTaskDetail(); query.setTaskId(taskId);
        CrmDataScopeUtils.setResponsibleScope(query);
        return detailMapper.selectMyTasks(query);
    }
    @Override public List<CrmBusinessPromotionTaskDetail> selectMyTasks(CrmBusinessPromotionTaskDetail query) { return detailMapper.selectMyTasks(query); }

    @Override
    @Transactional
    public int dispatch(Long[] ids)
    {
        if (ids == null || ids.length == 0) throw new ServiceException("请选择要下发的待办");
        Set<Long> taskIds = new HashSet<>();
        int count = 0;
        java.util.Date now = DateUtils.getNowDate();
        Date notificationDate = Date.valueOf(LocalDate.now(SHANGHAI));
        for (Long id : ids)
        {
            CrmBusinessPromotionTaskDetail detail = detailMapper.selectById(id);
            if (detail != null) CrmNamedDataExemption.checkWrite(detail.getResponsibleUserId());
            if (detail == null || !"未下发".equals(detail.getStatus())) continue;
            CrmBusinessPromotion row = new CrmBusinessPromotion();
            row.setPublicationName(detail.getPublicationName());
            row.setServiceManager(detail.getServiceManager());
            row.setResponsibleUserId(detail.getResponsibleUserId());
            row.setCustomerName(detail.getCustomerName());
            row.setProductName(detail.getProductName());
            row.setNotificationDate(notificationDate);
            promotionService.upsertFromTask(row);

            detail.setStatus("已下发");
            detail.setDispatchTime(now);
            detail.setDiscardReason(null);
            detail.setUpdateTime(now);
            detailMapper.update(detail);
            taskIds.add(detail.getTaskId());
            count++;
        }
        for (Long taskId : taskIds) refreshStatus(taskId);
        return count;
    }

    @Override
    @Transactional
    public int deleteDetails(Long[] ids)
    {
        if (ids == null || ids.length == 0) throw new ServiceException("请选择要删除的待办");
        Set<Long> taskIds = new HashSet<>();
        List<Long> existingIds = new ArrayList<>();
        for (Long id : ids)
        {
            CrmBusinessPromotionTaskDetail detail = detailMapper.selectById(id);
            if (detail != null) CrmNamedDataExemption.checkWrite(detail.getResponsibleUserId());
            if (detail == null) continue;
            existingIds.add(id);
            taskIds.add(detail.getTaskId());
        }
        if (existingIds.isEmpty()) return 0;
        int count = detailMapper.deleteByIds(existingIds.toArray(new Long[0]));
        for (Long taskId : taskIds) refreshStatus(taskId);
        return count;
    }

    @Override
    @Transactional
    public int discard(Long[] ids, String reason)
    {
        String cleanReason = trim(reason);
        if (cleanReason == null) throw new ServiceException("废弃原因不能为空");
        if (cleanReason.length() > 500) throw new ServiceException("废弃原因不能超过500字");
        Set<Long> taskIds = new HashSet<>();
        int count = 0;
        for (Long id : ids)
        {
            CrmBusinessPromotionTaskDetail detail = detailMapper.selectById(id);
            if (detail != null) CrmNamedDataExemption.checkWrite(detail.getResponsibleUserId());
            if (detail == null || !"未下发".equals(detail.getStatus())) continue;
            detail.setStatus("废弃");
            detail.setDiscardReason(cleanReason);
            detail.setUpdateTime(DateUtils.getNowDate());
            detailMapper.update(detail);
            taskIds.add(detail.getTaskId());
            count++;
        }
        for (Long taskId : taskIds) refreshStatus(taskId);
        return count;
    }

    @Override
    public Map<String, Object> getOptions()
    {
        Map<String, Object> result = new HashMap<>();
        result.put("productModules", customerMapper.selectActiveProductModules());
        result.put("versions", customerMapper.selectActiveVersions());
        result.put("customerTypes", customerMapper.selectActiveCustomerTypes());
        return result;
    }

    private void refreshStatus(Long taskId)
    {
        int pending = detailMapper.countByTaskIdAndStatus(taskId, "未下发");
        int dispatched = detailMapper.countByTaskIdAndStatus(taskId, "已下发");
        CrmBusinessPromotionTask task = new CrmBusinessPromotionTask();
        task.setId(taskId);
        task.setStatus(pending == 0 && dispatched > 0 ? "已下发" : "未下发");
        task.setUpdateBy(SecurityUtils.getUsername());
        task.setUpdateTime(DateUtils.getNowDate());
        taskMapper.updateStatus(task);
    }

    private void hydrateLists(CrmBusinessPromotionTask task)
    {
        if (task == null) return;
        task.setVersions(split(task.getVersionList()));
        task.setCustomerTypes(split(task.getCustomerTypeList()));
    }

    private List<String> split(String value)
    {
        if (value == null || value.trim().isEmpty()) return Collections.emptyList();
        return Arrays.stream(value.split(",")).map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.toList());
    }

    private List<String> clean(List<String> values)
    {
        if (values == null) return Collections.emptyList();
        return values.stream().map(this::trim).filter(v -> v != null).distinct().collect(Collectors.toList());
    }

    private String trim(String value)
    {
        if (value == null) return null;
        String cleaned = value.trim();
        return cleaned.isEmpty() ? null : cleaned;
    }
}
