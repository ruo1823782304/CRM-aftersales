package com.ruoyi.system.service.impl;

import java.util.List;
import com.ruoyi.common.utils.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.ruoyi.system.domain.CrmProjectHandover;
import com.ruoyi.system.mapper.CrmProjectHandoverMapper;
import com.ruoyi.system.service.ICrmProjectHandoverService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;

/**
 * 结项转售后Service业务层处理
 */
@Service
public class CrmProjectHandoverServiceImpl implements ICrmProjectHandoverService
{
    @Autowired
    private CrmProjectHandoverMapper handoverMapper;

    @Autowired
    private ICrmWeeklyReportService weeklyReportService;

    @Override
    public List<CrmProjectHandover> selectList(CrmProjectHandover query)
    {
        return handoverMapper.selectList(query);
    }

    @Override
    public CrmProjectHandover selectById(Long id)
    {
        return handoverMapper.selectById(id);
    }

    @Override
    public List<CrmProjectHandover> selectByIds(Long[] ids)
    {
        return handoverMapper.selectByIds(ids);
    }

    @Override
    public int insert(CrmProjectHandover handover)
    {
        fillResponsibleUserId(handover);
        handover.setCreateTime(DateUtils.getNowDate());
        int rows = handoverMapper.insertHandover(handover);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "handover", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int update(CrmProjectHandover handover)
    {
        fillResponsibleUserId(handover);
        handover.setUpdateTime(DateUtils.getNowDate());
        int rows = handoverMapper.updateHandover(handover);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "handover", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int deleteByIds(Long[] ids)
    {
        return handoverMapper.deleteByIds(ids);
    }

    /**
     * 导入 upsert：按 项目编号 去重；项目编号为空时直接新增
     */
    @Override
    public int upsert(CrmProjectHandover handover)
    {
        fillResponsibleUserId(handover);
        if (handover.getProjectNo() != null && !handover.getProjectNo().isEmpty()) {
            CrmProjectHandover existing = handoverMapper.selectByProjectNo(handover.getProjectNo());
            if (existing != null) {
                handover.setId(existing.getId());
                return handoverMapper.updateHandover(handover);
            }
        }
        handover.setCreateTime(DateUtils.getNowDate());
        return handoverMapper.insertHandover(handover);
    }

    private void fillResponsibleUserId(CrmProjectHandover handover)
    {
        if (handover == null || handover.getResponsibleUserId() != null)
        {
            return;
        }
        Long userId = CrmResponsibleUserUtils.resolveUserIdByNickName(handover.getServiceManager());
        if (userId != null)
        {
            handover.setResponsibleUserId(userId);
        }
    }
}
