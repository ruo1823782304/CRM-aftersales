package com.ruoyi.system.service.impl;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
     * 根据维护开始时间、是否能正常签署，计算关注标识。优先级：
     *   已完成(原值锁) → 已完成（关注标识手动置为已完成后保持，作为合同"办结"出口）
     *   不能正常签署   → 不能签署（canSign=否）
     *   否则按 maintainStart - today：
     *     <0 → 已超期 | <=14 → 2周 | <=28 → 4周 | <=42 → 6周
     *     <=60 → 60天内 | <=90 → 90天内 | >90 → 大于90天
     */
    public static String calcFocus(Date maintainStart, String currentFocus, String canSign) {
        if ("已完成".equals(currentFocus)) return "已完成";
        if ("否".equals(canSign)) return "不能签署";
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

    /**
     * 自动计算差异金额 = 实际签署金额 - 预计维护金额，并据此填写「签署金额变更方向」(C-7)。
     * 方向供年底对账用：实际>预计→增加 / 实际<预计→减少 / 相等→相等。变更原因由用户手填，此处不动。
     */
    private void calcDiffAmount(CrmContract c) {
        BigDecimal actual    = c.getActualAmount();
        BigDecimal estimated = c.getEstimatedAmount();
        if (actual != null && estimated != null) {
            BigDecimal diff = actual.subtract(estimated);
            c.setDiffAmount(diff);
            int cmp = diff.signum();
            c.setAmountChangeDirection(cmp > 0 ? "增加" : (cmp < 0 ? "减少" : "相等"));
        }
    }

    @Override
    public int insertCrmContract(CrmContract crmContract)
    {
        fillResponsibleUserId(crmContract);
        // 写入时原样保留来源 focus（导入/新增），不在此刻计算；由每周五定时任务统一修正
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
        // 写入时原样保留用户填写的 focus；由每周五定时任务统一修正
        calcDiffAmount(crmContract);
        crmContract.setUpdateTime(DateUtils.getNowDate());
        int rows = crmContractMapper.updateCrmContract(crmContract);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "contract", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int deleteCrmContractByIds(Long[] ids)
    {
        int rows = crmContractMapper.deleteCrmContractByIds(ids);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "contract", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int deleteCrmContractById(Long id)
    {
        int rows = crmContractMapper.deleteCrmContractById(id);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "contract", rows); } catch (Exception ignored) {}
        return rows;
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
            // 导入不修改这些字段（仅更新分支用库中原值覆盖导入值）：
            //   客户名称/产品模块为匹配主键本就不变；差异金额由 calcDiffAmount 系统重算；
            //   故此处仅需锁定「客户经理」与「特殊异常确认」。
            crmContract.setResponsible(existing.getResponsible());
            crmContract.setResponsibleUserId(existing.getResponsibleUserId());
            crmContract.setSpecialAnomalyConfirm(existing.getSpecialAnomalyConfirm());
            updateCrmContract(crmContract);
        } else {
            insertCrmContract(crmContract);
        }
    }

    @Override
    public List<String> selectDistinctProductModes()
    {
        return crmContractMapper.selectDistinctProductModes();
    }

    /** 每周五凌晨 1:00 对全表关注标识统一修正一次（含导入数据）；写入时不计算，仅此处周期性重算 */
    @Scheduled(cron = "0 0 1 * * FRI")
    public void refreshFocusWeekly()
    {
        List<CrmContract> all = crmContractMapper.selectCrmContractList(new CrmContract());
        // 按新的关注标识分组，每组只发一条批量 UPDATE（关注标识种类有限），避免逐行 N 次往返
        Map<String, List<Long>> focusToIds = new HashMap<>();
        for (CrmContract c : all) {
            if ("已完成".equals(c.getFocus())) {
                continue;
            }
            String newFocus = calcFocus(c.getMaintainStart(), c.getFocus(), c.getCanSign());
            if (newFocus == null || newFocus.equals(c.getFocus())) {
                continue;
            }
            focusToIds.computeIfAbsent(newFocus, k -> new ArrayList<>()).add(c.getId());
        }
        for (Map.Entry<String, List<Long>> e : focusToIds.entrySet()) {
            crmContractMapper.updateFocusBatch(e.getValue(), e.getKey());
        }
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
