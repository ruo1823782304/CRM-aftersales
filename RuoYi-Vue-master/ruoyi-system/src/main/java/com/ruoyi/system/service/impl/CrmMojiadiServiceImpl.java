package com.ruoyi.system.service.impl;

import java.util.List;
import com.ruoyi.common.utils.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import com.ruoyi.system.domain.CrmMojiadi;
import com.ruoyi.system.mapper.CrmMojiadiMapper;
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
    /** 导入空值时使用的关注标识默认值。 */
    private static final String FOCUS_THIS_WEEK = "本周新增";

    @Autowired
    private CrmMojiadiMapper mojiadiMapper;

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
        fillResponsibleUserId(mojiadi);
        mojiadi.setCreateTime(DateUtils.getNowDate());
        int rows = mojiadiMapper.insertMojiadi(mojiadi);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "mojiadi", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int update(CrmMojiadi mojiadi)
    {
        fillResponsibleUserId(mojiadi);
        mojiadi.setUpdateTime(DateUtils.getNowDate());
        int rows = mojiadiMapper.updateMojiadi(mojiadi);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "mojiadi", rows); } catch (Exception ignored) {}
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
        fillResponsibleUserId(mojiadi);
        fillDefaultFocus(mojiadi);
        mojiadi.setCreateTime(DateUtils.getNowDate());
        int rows = mojiadiMapper.insertMojiadi(mojiadi);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "mojiadi", rows); } catch (Exception ignored) {}
        return rows;
    }

    private void fillDefaultFocus(CrmMojiadi mojiadi)
    {
        if (mojiadi != null && (mojiadi.getFocusType() == null || mojiadi.getFocusType().trim().isEmpty()))
        {
            mojiadi.setFocusType(FOCUS_THIS_WEEK);
        }
    }

    /** 每周一 0:00 把所有「本周新增」刷新为「历史完成」。 */
    @Scheduled(cron = "0 0 0 ? * MON")
    public void rollFocusToHistory()
    {
        mojiadiMapper.updateFocusToHistory();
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
