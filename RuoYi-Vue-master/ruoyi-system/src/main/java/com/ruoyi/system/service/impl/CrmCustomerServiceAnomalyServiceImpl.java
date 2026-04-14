package com.ruoyi.system.service.impl;

import java.text.SimpleDateFormat;
import java.util.*;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import com.ruoyi.system.domain.CrmCustomerService;
import com.ruoyi.system.domain.CrmCustomerServiceAnomaly;
import com.ruoyi.system.mapper.CrmCustomerServiceAnomalyMapper;
import com.ruoyi.system.mapper.CrmCustomerServiceMapper;
import com.ruoyi.system.mapper.CrmCustomerServiceDoneMapper;
import com.ruoyi.system.service.ICrmCustomerServiceAnomalyService;

/**
 * 客户服务异常Service业务层处理
 */
@Service
public class CrmCustomerServiceAnomalyServiceImpl implements ICrmCustomerServiceAnomalyService
{
    @Autowired
    private CrmCustomerServiceAnomalyMapper anomalyMapper;

    @Autowired
    private CrmCustomerServiceMapper serviceMapper;

    @Autowired
    private CrmCustomerServiceDoneMapper doneMapper;

    @Override
    public List<CrmCustomerServiceAnomaly> selectAnomalyList(CrmCustomerServiceAnomaly query)
    {
        return anomalyMapper.selectAnomalyList(query);
    }

    @Override
    public CrmCustomerServiceAnomaly selectAnomalyById(Long id)
    {
        return anomalyMapper.selectAnomalyById(id);
    }

    private String nowStr() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date());
    }

    private String appendHistory(String existing, String newEntry) {
        if (existing != null && !existing.isEmpty()) {
            return newEntry + "\n" + existing;
        }
        return newEntry;
    }

    @Override
    public int submitProgress(CrmCustomerServiceAnomaly anomaly)
    {
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + anomaly.getProgress().trim();
        CrmCustomerServiceAnomaly existing = anomalyMapper.selectAnomalyById(anomaly.getId());
        anomaly.setProgress(appendHistory(existing != null ? existing.getProgress() : null, entry));
        anomaly.setStatus("已提交");
        anomaly.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(anomaly);
    }

    @Override
    public int submitNote(CrmCustomerServiceAnomaly anomaly)
    {
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + anomaly.getLeaderNote().trim();
        CrmCustomerServiceAnomaly existing = anomalyMapper.selectAnomalyById(anomaly.getId());
        anomaly.setLeaderNote(appendHistory(existing != null ? existing.getLeaderNote() : null, entry));
        anomaly.setStatus("已批注");
        anomaly.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(anomaly);
    }

    @Override
    public int conclude(Long id)
    {
        CrmCustomerServiceAnomaly upd = new CrmCustomerServiceAnomaly();
        upd.setId(id);
        upd.setStatus("已办结");
        upd.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(upd);
    }

    @Override
    public int dispatch(Long id, String leaderNote)
    {
        CrmCustomerServiceAnomaly existing = anomalyMapper.selectAnomalyById(id);
        if (existing == null) {
            return 0;
        }
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + leaderNote.trim();

        CrmCustomerServiceAnomaly upd = new CrmCustomerServiceAnomaly();
        upd.setId(id);
        upd.setLeaderNote(appendHistory(existing.getLeaderNote(), entry));
        upd.setStatus("待提交");
        upd.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(upd);
    }

    /**
     * 定时任务：每天凌晨 1:10 自动扫描客户服务要求，生成异常记录。
     *
     * 异常条件：
     * - 一级：已过截止日且完成数 < 应完成数（超期未完成）
     * - 二级：距截止日 ≤ 7天（服务到期前一周还未完成）/ ≤ 14天（服务到期前两周还未完成）
     */
    @Override
    @Scheduled(cron = "0 10 1 * * ?")
    public void generateAnomalies()
    {
        anomalyMapper.deleteOrphaned();

        int year = Calendar.getInstance().get(Calendar.YEAR);
        Date today = new Date();

        List<CrmCustomerService> services = serviceMapper.selectAllForYear(year);
        List<CrmCustomerServiceAnomaly> toInsert = new ArrayList<>();

        String[] types = { "回访", "巡检", "问题追踪记录表", "服务报告" };

        for (CrmCustomerService svc : services) {
            Integer[] freqs = {
                svc.getVisitFreq(), svc.getInspectionFreq(),
                svc.getIssueTrackingFreq(), svc.getServiceReportFreq()
            };
            for (int t = 0; t < types.length; t++) {
                checkAndCreateAnomaly(svc, types[t], freqs[t], year, today, toInsert);
            }
        }

        if (!toInsert.isEmpty()) {
            anomalyMapper.batchInsert(toInsert);
        }
    }

    private void checkAndCreateAnomaly(CrmCustomerService svc, String serviceType,
            Integer freq, int year, Date today, List<CrmCustomerServiceAnomaly> toInsert)
    {
        if (freq == null || freq <= 0) return;

        List<Date> deadlines = calcDeadlines(year, freq);
        int actualCount = doneMapper.countByCustomerAndTypeAndYear(svc.getCustomerName(), serviceType, year);

        for (int k = 0; k < deadlines.size(); k++) {
            Date deadline = deadlines.get(k);
            int expectedByDeadline = k + 1;

            if (actualCount >= expectedByDeadline) continue;

            // Check if anomaly already exists for this deadline
            CrmCustomerServiceAnomaly existing = anomalyMapper.selectActiveByServiceIdAndType(
                    svc.getId(), serviceType, deadline);
            if (existing != null) continue;

            long diffMs = deadline.getTime() - today.getTime();
            long diffDays = diffMs / (1000 * 60 * 60 * 24);

            CrmCustomerServiceAnomaly a = new CrmCustomerServiceAnomaly();
            a.setServiceId(svc.getId());
            a.setServiceType(serviceType);
            a.setDeadlineDate(deadline);
            a.setExpectedCount(expectedByDeadline);
            a.setActualCount(actualCount);

            if (diffDays < 0) {
                // 已过截止日 → 一级
                a.setAnomalyCategory("一级");
                a.setAnomalyDetail("超期未完成");
                toInsert.add(a);
            } else if (diffDays <= 7) {
                // 1周内到期 → 二级
                a.setAnomalyCategory("二级");
                a.setAnomalyDetail("服务到期前一周还未完成");
                toInsert.add(a);
            } else if (diffDays <= 14) {
                // 2周内到期 → 二级
                a.setAnomalyCategory("二级");
                a.setAnomalyDetail("服务到期前两周还未完成");
                toInsert.add(a);
            }
        }
    }

    /**
     * 计算年度内 N 个均匀分布的截止日期。
     * 例：N=2 → 6月30日、12月31日；N=4 → 3月31日、6月30日、9月30日、12月31日
     */
    private List<Date> calcDeadlines(int year, int freq) {
        List<Date> result = new ArrayList<>();
        for (int k = 1; k <= freq; k++) {
            int month = (int) Math.ceil(12.0 * k / freq); // 1-based month
            Calendar cal = Calendar.getInstance();
            cal.set(year, month - 1, 1); // Calendar month is 0-based
            cal.set(Calendar.DAY_OF_MONTH, cal.getActualMaximum(Calendar.DAY_OF_MONTH));
            cal.set(Calendar.HOUR_OF_DAY, 23);
            cal.set(Calendar.MINUTE, 59);
            cal.set(Calendar.SECOND, 59);
            cal.set(Calendar.MILLISECOND, 0);
            result.add(cal.getTime());
        }
        return result;
    }
}
