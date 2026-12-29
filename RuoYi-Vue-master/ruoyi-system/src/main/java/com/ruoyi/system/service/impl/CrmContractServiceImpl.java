package com.ruoyi.system.service.impl;

import com.ruoyi.system.utils.CrmCustomerNames;

import com.ruoyi.system.utils.CrmNamedDataExemption;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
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
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.ruoyi.system.mapper.CrmContractMapper;
import com.ruoyi.system.domain.CrmContract;
import com.ruoyi.system.service.ICrmContractService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.system.service.CrmFridayRefreshTask;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;
import com.ruoyi.system.utils.CrmRoleLevelUtils;
import com.ruoyi.system.utils.CrmFridayRefreshPolicy;
import com.ruoyi.system.utils.CrmBatchUtils;

/**
 * 合同管理Service业务层处理
 */
@Service
public class CrmContractServiceImpl implements ICrmContractService, CrmFridayRefreshTask
{
    private static final Logger log = LoggerFactory.getLogger(CrmContractServiceImpl.class);
    private static final ZoneId CRM_ZONE = ZoneId.of("Asia/Shanghai");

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
        return calcFocus(maintainStart, currentFocus, canSign, LocalDate.now(CRM_ZONE));
    }

    static String calcFocus(Date maintainStart, String currentFocus, String canSign, LocalDate today) {
        if ("已完成".equals(currentFocus)) return "已完成";
        if ("否".equals(canSign)) return "不能签署";
        if (maintainStart == null || today == null) return null;
        LocalDate start = maintainStart.toInstant().atZone(CRM_ZONE).toLocalDate();
        long days = ChronoUnit.DAYS.between(today, start);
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
     * 自动计算差异金额 = 预计/实际签署金额 - 预测维护金额，并据此填写「签署金额变更方向」(C-7)。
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
        else if (c.isFieldCleared("actualAmount") || c.isFieldCleared("estimatedAmount")) {
            c.setDiffAmount(null);
            c.setAmountChangeDirection(null);
            c.markFieldCleared("diffAmount");
            c.markFieldCleared("amountChangeDirection");
        }
    }

    @Override
    public int insertCrmContract(CrmContract crmContract)
    {
        crmContract.setCustomerName(CrmCustomerNames.require(crmContract.getCustomerName()));
        fillResponsibleUserId(crmContract);
        // 普通新增原样保存；Excel 导入由 upsert 在周五窗口内预先重算。
        prepareForWrite(crmContract);
        crmContract.setCreateTime(DateUtils.getNowDate());
        int rows = crmContractMapper.insertCrmContract(crmContract);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "contract", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int updateCrmContract(CrmContract crmContract)
    {
        fillResponsibleUserId(crmContract);
        // 普通编辑原样保存；Excel 导入由 upsert 在周五窗口内预先重算。
        prepareForWrite(crmContract);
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

    /** 导入时 upsert：客户名称+产品模块+维护开始时间相同则覆盖，否则新增。 */
    @Override
    public void upsertCrmContract(CrmContract crmContract)
    {
        crmContract.setCustomerName(CrmCustomerNames.require(crmContract.getCustomerName()));
        validateBusinessKey(crmContract);
        applyFridayImportFocus(crmContract);
        CrmContract existing = crmContractMapper.selectByBusinessKey(
                crmContract.getCustomerName(), crmContract.getProductMode(), crmContract.getMaintainStart());
        if (existing != null) {
            CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(existing.getResponsibleUserId(), existing.getResponsible()));
            crmContract.setId(existing.getId());
            // 导入不修改这些字段（仅更新分支用库中原值覆盖导入值）：
            //   客户名称/产品模块为匹配主键本就不变；差异金额由 calcDiffAmount 系统重算；
            //   普通用户导入命中已有数据时同样不能绕过「预测维护金额」修改权限。
            crmContract.setResponsible(existing.getResponsible());
            crmContract.setResponsibleUserId(existing.getResponsibleUserId());
            crmContract.setSpecialAnomalyConfirm(existing.getSpecialAnomalyConfirm());
            if (!currentUserIsAdmin()) crmContract.setEstimatedAmount(existing.getEstimatedAmount());
            updateCrmContract(crmContract);
        } else {
            insertCrmContract(crmContract);
        }
    }

    private static boolean currentUserIsAdmin()
    {
        try
        {
            return CrmRoleLevelUtils.isAdmin();
        }
        catch (RuntimeException ignored)
        {
            return false;
        }
    }

    @Override
    public List<String> selectDistinctProductModes()
    {
        return crmContractMapper.selectDistinctProductModes();
    }

    @Override
    public int order()
    {
        return 10;
    }

    @Override
    public String moduleName()
    {
        return "新签信息";
    }

    /** 由周五 01:00 统一调度器调用；已完成数据不参与查询和更新。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void refreshFriday(LocalDate friday)
    {
        List<CrmContract> all = crmContractMapper.selectAllForFocusRefresh();
        // 按新的关注标识分组，每组只发一条批量 UPDATE（关注标识种类有限），避免逐行 N 次往返
        Map<String, List<Long>> focusToIds = new HashMap<>();
        for (CrmContract c : all) {
            if ("已完成".equals(c.getFocus())) {
                continue;
            }
            String newFocus = calcFocus(c.getMaintainStart(), c.getFocus(), c.getCanSign(), friday);
            if (newFocus == null || newFocus.equals(c.getFocus())) {
                continue;
            }
            focusToIds.computeIfAbsent(newFocus, k -> new ArrayList<>()).add(c.getId());
        }
        for (Map.Entry<String, List<Long>> e : focusToIds.entrySet()) {
            CrmBatchUtils.forEachBatch(e.getValue(), ids -> crmContractMapper.updateFocusBatch(ids, e.getKey()));
        }
    }

    private void applyFridayImportFocus(CrmContract contract)
    {
        LocalDateTime now = CrmFridayRefreshPolicy.now();
        LocalDate today = now.toLocalDate();
        if (CrmFridayRefreshPolicy.shouldRecalculateImport(now, contract.getFocus(), "已完成"))
        {
            contract.setFocus(calcFocus(contract.getMaintainStart(), contract.getFocus(), contract.getCanSign(), today));
        }
    }

    private void prepareForWrite(CrmContract contract)
    {
        validateBusinessKey(contract);
        calcDiffAmount(contract);
        validateBusinessRules(contract);
    }

    static void validateBusinessKey(CrmContract contract)
    {
        if (contract == null) throw new IllegalArgumentException("新签信息不能为空");
        contract.setCustomerName(trim(contract.getCustomerName()));
        contract.setProductMode(trim(contract.getProductMode()));
        if (contract.getCustomerName() == null) throw new IllegalArgumentException("请填写客户名称");
        if (contract.getProductMode() == null) throw new IllegalArgumentException("请填写产品模块");
        if (contract.getMaintainStart() == null) throw new IllegalArgumentException("请选择维护开始时间");
    }

    static void validateBusinessRules(CrmContract contract)
    {
        if (contract == null) throw new IllegalArgumentException("新签信息不能为空");
        contract.setFocus(trim(contract.getFocus()));
        contract.setContractNo(trim(contract.getContractNo()));
        contract.setAmountChangeReason(trim(contract.getAmountChangeReason()));

        boolean completed = "已完成".equals(contract.getFocus());
        boolean hasContractNo = contract.getContractNo() != null;
        if (completed && !hasContractNo)
        {
            throw new IllegalArgumentException("关注标识为已完成时，请填写合同编号");
        }
        if (hasContractNo && !completed)
        {
            throw new IllegalArgumentException("填写合同编号后，关注标识必须为已完成");
        }
        if (completed)
        {
            contract.setTask90d("是");
            contract.setTask60d("是");
            contract.setTask30d("是");
            contract.setTask0d("是");
        }
    }

    private static String trim(String value)
    {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** 每周四 09:00 清空仍需跟进合同的预计签署时间，周次主键负责多实例互斥。 */
    static final String EXPECTED_SIGN_CLEAR_CRON = "0 0 9 ? * THU";

    @Scheduled(cron = EXPECTED_SIGN_CLEAR_CRON, zone = "Asia/Shanghai")
    public void clearExpectedSignDateEveryThursday()
    {
        String weekKey = weeklyReportService.getCurrentWeekKey();
        if (crmContractMapper.insertExpectedSignRolloverLog(weekKey) == 0)
        {
            return;
        }

        try
        {
            List<CrmContract> affectedRows = crmContractMapper.selectExpectedSignDatesForRollover();
            int affected = crmContractMapper.clearExpectedSignDatesForRollover();
            Map<Long, Integer> changedByUser = new HashMap<>();
            Map<Long, String> userNames = new HashMap<>();
            for (CrmContract row : affectedRows)
            {
                Long userId = row.getResponsibleUserId();
                if (userId == null)
                    userId = CrmResponsibleUserUtils.resolveUserIdByNickName(row.getResponsible());
                if (userId == null) continue;
                changedByUser.merge(userId, 1, Integer::sum);
                userNames.putIfAbsent(userId, row.getResponsible());
            }
            for (Map.Entry<Long, Integer> entry : changedByUser.entrySet())
                weeklyReportService.recordUpdate(entry.getKey(), userNames.get(entry.getKey()),
                    "contract", entry.getValue());
            crmContractMapper.finishExpectedSignRolloverLog(weekKey, affected, "成功", null);
            log.info("合同预计签署时间周四清理完成，weekKey={}，affected={}", weekKey, affected);
        }
        catch (Exception ex)
        {
            String message = ex.getMessage();
            if (message != null && message.length() > 500)
            {
                message = message.substring(0, 500);
            }
            crmContractMapper.finishExpectedSignRolloverLog(weekKey, 0, "失败", message);
            log.error("合同预计签署时间周四清理失败，weekKey={}", weekKey, ex);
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
