package com.ruoyi.system.service.impl;

import com.ruoyi.system.utils.CrmCustomerNames;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.domain.CrmBusinessPromotion;
import com.ruoyi.system.mapper.CrmBusinessPromotionMapper;
import com.ruoyi.system.service.ICrmBusinessPromotionService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;
import com.ruoyi.system.utils.CrmNamedDataExemption;
import com.ruoyi.system.utils.CrmRoleLevelUtils;

@Service
public class CrmBusinessPromotionServiceImpl implements ICrmBusinessPromotionService
{
    private static final Set<String> FOLLOW_STATUSES = new HashSet<>(Arrays.asList(
        "停止跟进", "商务跟进", "客服跟进", "已签署预售", "已签署合同"));
    private static final Set<String> YES_NO = new HashSet<>(Arrays.asList("是", "否"));

    @Autowired(required = false) private com.ruoyi.system.service.CrmFieldMaintenanceService fieldMaintenance;

    @Autowired private CrmBusinessPromotionMapper mapper;
    @Autowired private ICrmWeeklyReportService weeklyReportService;

    @Override public List<CrmBusinessPromotion> selectList(CrmBusinessPromotion query) { return mapper.selectList(query); }
    @Override public CrmBusinessPromotion selectById(Long id) { return mapper.selectById(id); }
    @Override public List<CrmBusinessPromotion> selectByIds(Long[] ids) { return mapper.selectByIds(ids); }

    @Override
    @Transactional
    public int insert(CrmBusinessPromotion row)
    {
        row.setCustomerName(CrmCustomerNames.require(row.getCustomerName()));
        normalize(row);
        validateDraft(row);
        fillResponsibleUser(row);
        row.setCreateBy(SecurityUtils.getUsername());
        row.setCreateTime(DateUtils.getNowDate());
        row.setUpdateBy(SecurityUtils.getUsername());
        row.setUpdateTime(DateUtils.getNowDate());
        try
        {
            int count = mapper.insert(row);
            recordUpdate(row, count);
            return count;
        }
        catch (DuplicateKeyException e)
        {
            throw new ServiceException("相同发文名称、客户名称和产品名称的记录已存在");
        }
    }

    @Override
    @Transactional
    public int update(CrmBusinessPromotion row)
    {
        CrmBusinessPromotion existing = row.getId() == null ? null : mapper.selectById(row.getId());
        preserveAdminFields(row, existing);
        normalize(row);
        validateDraft(row);
        fillResponsibleUser(row);
        if (existing != null) checkDepartmentOwner(existing);
        row.setUpdateBy(SecurityUtils.getUsername());
        row.setUpdateTime(DateUtils.getNowDate());
        try
        {
            int count = mapper.update(row);
            recordUpdate(row, count);
            recordPreviousManager(existing, row, count);
            return count;
        }
        catch (DuplicateKeyException e)
        {
            throw new ServiceException("相同发文名称、客户名称和产品名称的记录已存在");
        }
    }

    @Override
    @Transactional
    public int importUpsert(CrmBusinessPromotion row)
    {
        row.setCustomerName(CrmCustomerNames.require(row.getCustomerName()));
        normalize(row);
        CrmBusinessPromotion existing = mapper.selectByBusinessKey(
            row.getPublicationName(), row.getCustomerName(), row.getProductName());
        preserveAdminFields(row, existing);
        validateDraft(row);
        fillResponsibleUser(row);
        if (existing != null) checkDepartmentOwner(existing);
        int count;
        if (existing == null)
        {
            row.setCreateBy(SecurityUtils.getUsername());
            row.setCreateTime(DateUtils.getNowDate());
            row.setUpdateBy(SecurityUtils.getUsername());
            row.setUpdateTime(DateUtils.getNowDate());
            count = mapper.insert(row);
        }
        else
        {
            row.setId(existing.getId());
            row.setUpdateBy(SecurityUtils.getUsername());
            row.setUpdateTime(DateUtils.getNowDate());
            count = mapper.update(row);
        }
        recordUpdate(row, count);
        recordPreviousManager(existing, row, count);
        return count;
    }

    /** 任务下发允许先生成待完善记录，只写前五项；重复下发不覆盖业务跟进字段。 */
    @Override
    @Transactional
    public int upsertFromTask(CrmBusinessPromotion row)
    {
        normalizeBasic(row);
        CrmBusinessPromotion existing = mapper.selectByBusinessKey(
            row.getPublicationName(), row.getCustomerName(), row.getProductName());
        preserveAdminFields(row, existing);
        require(row.getPublicationName(), "发文名称");
        require(row.getServiceManager(), "客户经理");
        require(row.getCustomerName(), "客户名称");
        require(row.getProductName(), "产品名称");
        if (row.getNotificationDate() == null) throw new ServiceException("通知时间不能为空");
        fillResponsibleUser(row);
        if (existing != null) checkDepartmentOwner(existing);
        int count;
        if (existing == null)
        {
            row.setCreateBy(SecurityUtils.getUsername());
            row.setCreateTime(DateUtils.getNowDate());
            row.setUpdateBy(SecurityUtils.getUsername());
            row.setUpdateTime(DateUtils.getNowDate());
            count = mapper.insert(row);
        }
        else
        {
            row.setId(existing.getId());
            row.setUpdateBy(SecurityUtils.getUsername());
            row.setUpdateTime(DateUtils.getNowDate());
            count = mapper.updateBasicInfo(row);
        }
        recordUpdate(row, count);
        recordPreviousManager(existing, row, count);
        return count;
    }

    @Override
    @Transactional
    public int deleteByIds(Long[] ids)
    {
        List<CrmBusinessPromotion> rows = mapper.selectByIds(ids);
        for (CrmBusinessPromotion row : rows) checkDepartmentOwner(row);
        int count = mapper.deleteByIds(ids);
        if (count > 0 && rows != null)
        {
            for (CrmBusinessPromotion row : rows) recordUpdate(row, 1);
        }
        return count;
    }

    private void checkDepartmentOwner(CrmBusinessPromotion row)
    {
        CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(row.getResponsibleUserId(), row.getServiceManager()));
    }

    /** 仅 admin 和部门管理员可在页面保存、覆盖导入和重复下发时修改统一维护字段。 */
    private void preserveAdminFields(CrmBusinessPromotion row, CrmBusinessPromotion existing)
    {
        String level = CrmRoleLevelUtils.getCurrentRoleLevel();
        boolean preserve = existing != null && !CrmRoleLevelUtils.LEVEL_ADMIN.equals(level)
            && !CrmRoleLevelUtils.LEVEL_DATA_ENTRY.equals(level);
        row.getParams().put("preserveAdminFields", preserve);
        if (!preserve) return;
        row.setServiceManager(existing.getServiceManager());
        row.setNotificationDate(existing.getNotificationDate());
    }

    @Override
    public void validateDraft(CrmBusinessPromotion row)
    {
        if (row == null) throw new ServiceException("商务推广数据不能为空");
        com.ruoyi.common.utils.poi.CrmExcelDates.requireNotPast(row.getExpectedSignDate(), "预计签署时间");
        require(row.getPublicationName(), "发文名称");
        require(row.getCustomerName(), "客户名称");
        require(row.getProductName(), "产品名称");
        if (row.getFollowStatus() != null && !(fieldMaintenance != null && fieldMaintenance.validateConfigured("businessPromotion", "followStatus", row.getFollowStatus())) && !FOLLOW_STATUSES.contains(row.getFollowStatus()))
            throw new ServiceException("跟进状态填写不正确");
        if (row.getIsBusinessCustomer() != null && !(fieldMaintenance != null && fieldMaintenance.validateConfigured("businessPromotion", "isBusinessCustomer", row.getIsBusinessCustomer())) && !YES_NO.contains(row.getIsBusinessCustomer()))
            throw new ServiceException("是否商务客户只能填写是或否");
        if (row.getProgress() != null && row.getProgress().length() > 2000)
            throw new ServiceException("进度不能超过2000字");
        validateOptionalYesNo(row.getIsPresaleSigned(), "是否签署预售");
        validateOptionalYesNo(row.getIsContractSigned(), "是否签署合同");
        if (row.getContractNo() != null && row.getContractNo().codePointCount(0, row.getContractNo().length()) > 100)
            throw new ServiceException("合同编号不能超过100个字符");
        validateAmount(row.getQuotation(), "报价");
        validateAmount(row.getDealPrice(), "成交价");
    }

    private void normalize(CrmBusinessPromotion row)
    {
        normalizeBasic(row);
        row.setFollowStatus(trim(row.getFollowStatus()));
        row.setIsBusinessCustomer(trim(row.getIsBusinessCustomer()));
        row.setIsPresaleSigned(trim(row.getIsPresaleSigned()));
        row.setIsContractSigned(trim(row.getIsContractSigned()));
        row.setContractNo(trim(row.getContractNo()));
        row.setProgress(trim(row.getProgress()));
        if (row.isNextContactPlanSpecified())
        {
            String plan = trim(row.getNextContactPlan());
            if (plan != null && plan.length() > 1000) throw new ServiceException("后续联络计划不能超过1000字");
            row.setNextContactPlan(plan);
        }
    }

    private void normalizeBasic(CrmBusinessPromotion row)
    {
        row.setPublicationName(trim(row.getPublicationName()));
        row.setServiceManager(trim(row.getServiceManager()));
        row.setCustomerName(trim(row.getCustomerName()));
        row.setProductName(trim(row.getProductName()));
    }

    private void fillResponsibleUser(CrmBusinessPromotion row)
    {
        if (row.getServiceManager() == null)
        {
            row.setServiceManager(SecurityUtils.getLoginUser().getUser().getNickName());
        }
        Long userId = CrmResponsibleUserUtils.resolveUserIdByNickName(row.getServiceManager());
        if (userId == null) throw new ServiceException("未找到客户经理对应的有效用户：" + row.getServiceManager());
        row.setResponsibleUserId(userId);
        checkDepartmentOwner(row);
    }

    private void recordUpdate(CrmBusinessPromotion row, int count)
    {
        if (count <= 0 || row.getResponsibleUserId() == null) return;
        try { weeklyReportService.recordUpdate(row.getResponsibleUserId(), row.getServiceManager(), "business_promotion", count); }
        catch (Exception ignored) { }
    }

    private void recordPreviousManager(CrmBusinessPromotion previous, CrmBusinessPromotion current, int count)
    {
        if (count <= 0 || previous == null || previous.getResponsibleUserId() == null) return;
        if (previous.getResponsibleUserId().equals(current.getResponsibleUserId())) return;
        recordUpdate(previous, 1);
    }

    private static void require(String value, String label)
    {
        if (value == null || value.trim().isEmpty()) throw new ServiceException(label + "不能为空");
    }

    private void validateOptionalYesNo(String value, String label)
    {
        if (fieldMaintenance != null && fieldMaintenance.validateConfiguredLabel("businessPromotion", label, value)) return;
        if (value != null && !value.isEmpty() && !YES_NO.contains(value)) throw new ServiceException(label + "只能填写是或否");
    }

    private static void validateAmount(BigDecimal value, String label)
    {
        if (value == null) return;
        if (value.signum() < 0) throw new ServiceException(label + "不能小于0");
        if (value.scale() > 2) throw new ServiceException(label + "最多保留两位小数");
        if (value.precision() - value.scale() > 16) throw new ServiceException(label + "金额过大");
    }

    private static String trim(String value)
    {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
