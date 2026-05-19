package com.ruoyi.system.service.impl;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import com.ruoyi.system.mapper.CrmContractMapper;
import com.ruoyi.system.domain.CrmContract;
import com.ruoyi.system.service.ICrmContractService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;

/**
 * 合同管理Service业务层处理
 */
@Service
public class CrmContractServiceImpl implements ICrmContractService
{
    @Autowired
    private CrmContractMapper crmContractMapper;

    @Autowired
    private ICrmWeeklyReportService weeklyReportService;

    /**
     * 根据维护开始时间和是否办结，计算关注标识。
     * 公式对应 maintainStart - today：
     *   <0  → 已超期 | <14 → 2周 | <28 → 4周 | <42 → 6周
     *   <60 → 60天内 | <90 → 90天内 | >=90 → 大于90天
     *   已办结 → 保持原值（不再强制覆盖为"无需关注"）
     */
    public static String calcFocus(Date maintainStart, String isConcluded, String currentFocus) {
        if ("已完成".equals(currentFocus)) return "已完成";
        if ("已办结".equals(isConcluded)) return currentFocus;
        if (maintainStart == null) return null;
        LocalDate start = maintainStart.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        long days = ChronoUnit.DAYS.between(LocalDate.now(), start);
        if (days < 0)  return "已超期";
        if (days <= 14) return "2周";
        if (days <= 28) return "4周";
        if (days <= 42) return "6周";
        if (days <= 60) return "60天内";
        if (days <= 90) return "90天内";
        return "大于90天";
    }

    @Override
    public CrmContract selectCrmContractById(Long id)
    {
        return crmContractMapper.selectCrmContractById(id);
    }

    @Override
    public List<CrmContract> selectCrmContractList(CrmContract crmContract)
    {
        return crmContractMapper.selectCrmContractList(crmContract);
    }

    /** 自动计算差异金额 = 实际签署金额 - 预计维护金额 */
    private void calcDiffAmount(CrmContract c) {
        BigDecimal actual    = c.getActualAmount();
        BigDecimal estimated = c.getEstimatedAmount();
        if (actual != null && estimated != null) {
            c.setDiffAmount(actual.subtract(estimated));
        }
    }

    @Override
    public int insertCrmContract(CrmContract crmContract)
    {
        fillResponsibleUserId(crmContract);
        crmContract.setFocus(calcFocus(crmContract.getMaintainStart(), crmContract.getIsConcluded(), crmContract.getFocus()));
        calcDiffAmount(crmContract);
        crmContract.setCreateTime(DateUtils.getNowDate());
        int rows = crmContractMapper.insertCrmContract(crmContract);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "contract", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int updateCrmContract(CrmContract crmContract)
    {
        fillResponsibleUserId(crmContract);
        crmContract.setFocus(calcFocus(crmContract.getMaintainStart(), crmContract.getIsConcluded(), crmContract.getFocus()));
        calcDiffAmount(crmContract);
        crmContract.setUpdateTime(DateUtils.getNowDate());
        int rows = crmContractMapper.updateCrmContract(crmContract);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "contract", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int deleteCrmContractByIds(Long[] ids)
    {
        return crmContractMapper.deleteCrmContractByIds(ids);
    }

    @Override
    public int deleteCrmContractById(Long id)
    {
        return crmContractMapper.deleteCrmContractById(id);
    }

    @Override
    public List<CrmContract> selectCrmContractByIds(Long[] ids)
    {
        return crmContractMapper.selectCrmContractByIds(ids);
    }

    /** 导入时 upsert：客户名称+产品模块相同则覆盖，否则新增 */
    @Override
    public void upsertCrmContract(CrmContract crmContract)
    {
        CrmContract existing = crmContractMapper.selectByCustomerAndProduct(
                crmContract.getCustomerName(), crmContract.getProductMode(), crmContract.getContractNo());
        if (existing != null) {
            crmContract.setId(existing.getId());
            updateCrmContract(crmContract);
        } else {
            insertCrmContract(crmContract);
        }
    }

    @Override
    public void refreshFocusAll()
    {
        refreshFocusDaily();
    }

    /** 每天凌晨 1:00 刷新所有合同的关注标识 */
    @Scheduled(cron = "0 0 1 * * ?")
    public void refreshFocusDaily()
    {
        CrmContract query = new CrmContract();
        query.setIsConcluded("全部");
        List<CrmContract> all = crmContractMapper.selectCrmContractList(query);
        for (CrmContract c : all) {
            if ("已完成".equals(c.getFocus())) {
                continue;
            }
            String newFocus = calcFocus(c.getMaintainStart(), c.getIsConcluded(), c.getFocus());
            if (newFocus == null || newFocus.equals(c.getFocus())) {
                continue;
            }
            CrmContract upd = new CrmContract();
            upd.setId(c.getId());
            upd.setFocus(newFocus);
            upd.setUpdateTime(DateUtils.getNowDate());
            crmContractMapper.updateCrmContract(upd);
        }
    }

    @Override
    public List<String> selectDistinctProductModes()
    {
        return crmContractMapper.selectDistinctProductModes();
    }

    private void fillResponsibleUserId(CrmContract crmContract)
    {
        if (crmContract == null || StringUtils.isEmpty(crmContract.getResponsible()))
        {
            return;
        }
        Long userId = CrmResponsibleUserUtils.resolveUserIdByNickName(crmContract.getResponsible());
        if (userId != null)
        {
            crmContract.setResponsibleUserId(userId);
        }
    }
}
