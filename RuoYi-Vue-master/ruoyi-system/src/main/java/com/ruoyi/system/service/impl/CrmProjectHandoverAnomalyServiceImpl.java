package com.ruoyi.system.service.impl;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.time.LocalDate;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import com.ruoyi.system.domain.CrmProjectHandover;
import com.ruoyi.system.domain.CrmProjectHandoverAnomaly;
import com.ruoyi.system.mapper.CrmProjectHandoverAnomalyMapper;
import com.ruoyi.system.mapper.CrmProjectHandoverMapper;
import com.ruoyi.system.service.ICrmProjectHandoverAnomalyService;
import com.ruoyi.system.utils.CrmHandoverAnomalyUtils;

/**
 * 结项转售后异常Service业务层处理
 */
@Service
public class CrmProjectHandoverAnomalyServiceImpl implements ICrmProjectHandoverAnomalyService
{
    @Autowired
    private CrmProjectHandoverAnomalyMapper anomalyMapper;

    @Autowired
    private CrmProjectHandoverMapper handoverMapper;

    @Override
    public List<CrmProjectHandoverAnomaly> selectAnomalyList(CrmProjectHandoverAnomaly query)
    {
        return anomalyMapper.selectAnomalyList(query);
    }

    @Override
    public CrmProjectHandoverAnomaly selectAnomalyById(Long id)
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

    /**
     * 下属提交进度：填写目前进度，状态变为已提交。进度追加到历史记录中（带时间戳和用户名）。
     */
    @Override
    public int submitProgress(CrmProjectHandoverAnomaly anomaly)
    {
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + anomaly.getProgress().trim();
        CrmProjectHandoverAnomaly existing = anomalyMapper.selectAnomalyById(anomaly.getId());
        anomaly.setProgress(appendHistory(existing != null ? existing.getProgress() : null, entry));
        anomaly.setStatus("已提交");
        anomaly.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(anomaly);
    }

    /**
     * 领导提交批注，追加到历史记录中（带时间戳和用户名），状态变为已批注
     */
    @Override
    public int submitNote(CrmProjectHandoverAnomaly anomaly)
    {
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + anomaly.getLeaderNote().trim();
        CrmProjectHandoverAnomaly existing = anomalyMapper.selectAnomalyById(anomaly.getId());
        anomaly.setLeaderNote(appendHistory(existing != null ? existing.getLeaderNote() : null, entry));
        anomaly.setStatus("已批注");
        anomaly.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(anomaly);
    }

    /**
     * 领导下发：追加批注，状态回到待提交，用户继续处理
     */
    @Override
    public int dispatch(Long id, String leaderNote)
    {
        CrmProjectHandoverAnomaly existing = anomalyMapper.selectAnomalyById(id);
        if (existing == null) {
            return 0;
        }
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + leaderNote.trim();

        CrmProjectHandoverAnomaly upd = new CrmProjectHandoverAnomaly();
        upd.setId(id);
        upd.setLeaderNote(appendHistory(existing.getLeaderNote(), entry));
        upd.setStatus("待提交");
        upd.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(upd);
    }

    /**
     * 定时任务：每天凌晨 1:05 自动扫描，为满足异常条件且无活跃异常记录的记录创建异常。
     *
     * 执行步骤：
     * 1. 删除孤儿异常记录（关联记录已被删除）
     * 2. 反向清理：删除"未填写空壳"且关联记录已不再满足触发条件的异常
     * 3. 查询满足异常条件的记录并为其创建新异常（若不存在活跃记录），异常说明按条件计算
     */
    @Override
    @Scheduled(cron = "0 0 9 * * MON", zone = "Asia/Shanghai")
    public synchronized void generateAnomalies()
    {
        // 1. 清理孤儿异常记录
        anomalyMapper.deleteOrphaned();

        // 2. 反向清理：已不再满足触发条件且异常仍是空壳的，自动删除
        anomalyMapper.deleteStaleShells();

        // 3. 查询并生成
        List<CrmProjectHandover> handovers = handoverMapper.selectAnomalyHandovers();
        List<CrmProjectHandoverAnomaly> toInsert = new ArrayList<>();
        for (CrmProjectHandover h : handovers) {
            CrmProjectHandoverAnomaly existing = anomalyMapper.selectActiveByHandoverId(h.getId());
            if (existing == null) {
                String situation = calcSituation(h);
                if (situation.isEmpty()) continue;
                CrmProjectHandoverAnomaly a = new CrmProjectHandoverAnomaly();
                a.setHandoverId(h.getId());
                a.setAnomalySituation(situation);
                toInsert.add(a);
            }
        }
        if (!toInsert.isEmpty()) {
            anomalyMapper.batchInsert(toInsert);
        }
    }

    /**
     * 异常说明计算：仅待处理且超期返回“超期未处理”。
     */
    private String calcSituation(CrmProjectHandover h)
    {
        return CrmHandoverAnomalyUtils.situation(h.getFlowStatus(), h.getFlowArriveTime(), LocalDate.now());
    }
}
