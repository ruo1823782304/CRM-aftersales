package com.ruoyi.system.service.impl;

import com.ruoyi.system.utils.CrmCustomerNames;

import java.util.List;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.system.domain.CrmMojiadi;
import com.ruoyi.system.mapper.CrmCustomerMapper;
import com.ruoyi.system.mapper.CrmMojiadiMapper;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.ICrmMojiadiService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;

/**
 * 摸家底Service业务层处理
 */
@Service
public class CrmMojiadiServiceImpl implements ICrmMojiadiService
{
    @Autowired
    private CrmMojiadiMapper mojiadiMapper;

    @Autowired
    private CrmCustomerMapper customerMapper;

    @Autowired
    private SysUserMapper userMapper;

    @Autowired
    private ICrmWeeklyReportService weeklyReportService;

    @Override
    public List<CrmMojiadi> selectList(CrmMojiadi query)
    {
        return mojiadiMapper.selectList(query);
    }

    @Override
    public CrmMojiadi selectById(Long id)
    {
        return mojiadiMapper.selectById(id);
    }

    @Override
    public List<CrmMojiadi> selectByIds(Long[] ids)
    {
        return mojiadiMapper.selectByIds(ids);
    }

    @Override
    public int insert(CrmMojiadi mojiadi)
    {
        if (mojiadi.getBeforeCustomerName() != null && !mojiadi.getBeforeCustomerName().isBlank())
            mojiadi.setBeforeCustomerName(CrmCustomerNames.require(mojiadi.getBeforeCustomerName()));
        if (mojiadi.getAfterCustomerName() != null && !mojiadi.getAfterCustomerName().isBlank())
            mojiadi.setAfterCustomerName(CrmCustomerNames.require(mojiadi.getAfterCustomerName()));
        fillResponsibleUserId(mojiadi);
        mojiadi.setCreateTime(DateUtils.getNowDate());
        int rows = mojiadiMapper.insertMojiadi(mojiadi);
        syncCustomerVersion(mojiadi, rows);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "mojiadi", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int update(CrmMojiadi mojiadi)
    {
        fillResponsibleUserId(mojiadi);
        mojiadi.setUpdateTime(DateUtils.getNowDate());
        int rows = mojiadiMapper.updateMojiadi(mojiadi);
        syncCustomerVersion(mojiadi, rows);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "mojiadi", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int completeOwnNewRecords()
    {
        Long userId = SecurityUtils.getUserId();
        SysUser user = userMapper.selectUserById(userId);
        String nickName = user == null ? null : trimToNull(user.getNickName());
        if (nickName == null || !"0".equals(user.getDelFlag()) || !"0".equals(user.getStatus()))
        {
            throw new ServiceException("无法识别当前登录用户的客户经理姓名");
        }
        int rows;
        if (com.ruoyi.system.utils.CrmRoleLevelUtils.isAdmin()
            || com.ruoyi.system.utils.CrmRoleLevelUtils.isDataEntry(user))
        {
            CrmMojiadi query = new CrmMojiadi();
            com.ruoyi.system.utils.CrmDataScopeUtils.setResponsibleScope(query);
            rows = mojiadiMapper.completeScopedNewRecords(query);
        }
        else rows = mojiadiMapper.completeOwnNewRecords(userId, nickName);
        if (rows > 0)
        {
            weeklyReportService.recordUpdate(userId, nickName, "mojiadi", rows);
        }
        return rows;
    }

    @Override
    public int deleteByIds(Long[] ids)
    {
        int rows = mojiadiMapper.deleteByIds(ids);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "mojiadi", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int importInsert(CrmMojiadi mojiadi)
    {
        if (mojiadi.getBeforeCustomerName() != null && !mojiadi.getBeforeCustomerName().isBlank())
            mojiadi.setBeforeCustomerName(CrmCustomerNames.require(mojiadi.getBeforeCustomerName()));
        if (mojiadi.getAfterCustomerName() != null && !mojiadi.getAfterCustomerName().isBlank())
            mojiadi.setAfterCustomerName(CrmCustomerNames.require(mojiadi.getAfterCustomerName()));
        fillResponsibleUserId(mojiadi);
        mojiadi.setCreateTime(DateUtils.getNowDate());
        int rows = mojiadiMapper.insertMojiadi(mojiadi);
        syncCustomerVersion(mojiadi, rows);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "mojiadi", rows); } catch (Exception ignored) {}
        return rows;
    }

    /**
     * 摸家底保存成功且调整内容为「版本调整」时，同步客户管理中的版本信息。
     * 匹配键优先使用调整后客户/产品；未填写时回退到调整前值。大版本、小版本独立更新，
     * 任一字段为空时保留客户管理中的原值。
     */
    private void syncCustomerVersion(CrmMojiadi mojiadi, int savedRows)
    {
        if (savedRows <= 0 || mojiadi == null || !"版本调整".equals(trimToNull(mojiadi.getAdjustContent())))
        {
            return;
        }

        String customerName = firstNotBlank(mojiadi.getAfterCustomerName(), mojiadi.getBeforeCustomerName());
        String productName = firstNotBlank(mojiadi.getAfterProductName(), mojiadi.getBeforeProductName());
        String majorVersion = trimToNull(mojiadi.getAfterMajorVersion());
        String minorVersion = trimToNull(mojiadi.getAfterMinorVersion());
        if (customerName == null || productName == null || (majorVersion == null && minorVersion == null))
        {
            return;
        }

        customerMapper.updateVersionAndPatchByCustomerAndProduct(
                customerName, productName, majorVersion, minorVersion);
    }

    private String firstNotBlank(String preferred, String fallback)
    {
        String value = trimToNull(preferred);
        return value != null ? value : trimToNull(fallback);
    }

    private String trimToNull(String value)
    {
        if (value == null)
        {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private void fillResponsibleUserId(CrmMojiadi mojiadi)
    {
        if (mojiadi == null || mojiadi.getResponsibleUserId() != null)
        {
            return;
        }
        Long userId = CrmResponsibleUserUtils.resolveUserIdByNickName(mojiadi.getServiceManager());
        if (userId != null)
        {
            mojiadi.setResponsibleUserId(userId);
        }
    }
}
