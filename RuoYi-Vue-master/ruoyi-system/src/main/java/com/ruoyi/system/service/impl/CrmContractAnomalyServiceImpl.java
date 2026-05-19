package com.ruoyi.system.service.impl;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.system.domain.CrmContract;
import com.ruoyi.system.domain.CrmContractAnomaly;
import com.ruoyi.system.mapper.CrmContractAnomalyMapper;
import com.ruoyi.system.mapper.CrmContractMapper;
import com.ruoyi.system.service.ICrmContractAnomalyService;
import com.ruoyi.system.service.ICrmContractService;

/**
 * 新签异常Service业务层处理
 */
@Service
public class CrmContractAnomalyServiceImpl implements ICrmContractAnomalyService
{
    @Autowired
    private CrmContractAnomalyMapper anomalyMapper;

    @Autowired
    private CrmContractMapper contractMapper;

    @Autowired
    private ICrmContractService contractService;

    @Override
    public List<CrmContractAnomaly> selectAnomalyList(CrmContractAnomaly query)
    {
        return anomalyMapper.selectAnomalyList(query);
    }

    @Override
    public CrmContractAnomaly selectAnomalyById(Long id)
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
     * 下属提交进度：填写异常类别、异常明细、目前进度，状态变为已提交。
     * 进度追加到历史记录中（带时间戳和用户名）。
     */
    @Override
    public int submitProgress(CrmContractAnomaly anomaly)
    {
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + anomaly.getProgress().trim();
        CrmContractAnomaly existing = anomalyMapper.selectAnomalyById(anomaly.getId());
        anomaly.setProgress(appendHistory(existing != null ? existing.getProgress() : null, entry));
        anomaly.setStatus("已提交");
        anomaly.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(anomaly);
    }

    /**
     * 领导提交批注，追加到历史记录中（带时间戳和用户名），状态变为已批注
     */
    @Override
    public int submitNote(CrmContractAnomaly anomaly)
    {
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + anomaly.getLeaderNote().trim();
        CrmContractAnomaly existing = anomalyMapper.selectAnomalyById(anomaly.getId());
        anomaly.setLeaderNote(appendHistory(existing != null ? existing.getLeaderNote() : null, entry));
        anomaly.setStatus("已批注");
        anomaly.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(anomaly);
    }

    /**
     * 领导办结：
     * 1. 异常记录状态 → 已办结
     * 2. 关联合同 is_concluded → 已办结
     */
    @Override
    @Transactional
    public int conclude(Long id)
    {
        CrmContractAnomaly anomaly = anomalyMapper.selectAnomalyById(id);
        if (anomaly == null) {
            return 0;
        }
        // 1. 办结异常记录
        CrmContractAnomaly upd = new CrmContractAnomaly();
        upd.setId(id);
        upd.setStatus("已办结");
        upd.setUpdateTime(DateUtils.getNowDate());
        anomalyMapper.updateAnomaly(upd);

        // 2. 同时办结关联合同
        CrmContract contract = new CrmContract();
        contract.setId(anomaly.getContractId());
        contract.setIsConcluded("已办结");
        contract.setUpdateTime(DateUtils.getNowDate());
        contractMapper.updateCrmContract(contract);

        return 1;
    }

    /**
     * 领导下发：追加批注，状态回到待提交，用户继续处理
     */
    @Override
    public int dispatch(Long id, String leaderNote)
    {
        CrmContractAnomaly existing = anomalyMapper.selectAnomalyById(id);
        if (existing == null) {
            return 0;
        }
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + leaderNote.trim();

        CrmContractAnomaly upd = new CrmContractAnomaly();
        upd.setId(id);
        upd.setLeaderNote(appendHistory(existing.getLeaderNote(), entry));
        upd.setStatus("待提交");
        upd.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(upd);
    }

    /**
     * 定时任务：每天凌晨 1:05 自动扫描合同，为满足异常条件且无活跃异常记录的合同创建异常记录。
     *
     * 执行步骤：
     * 1. 删除孤儿异常记录（关联合同已被删除）
     * 2. 刷新所有合同的 focus 值（确保基于最新数据判断）
     * 3. 反向清理：删除"未填写空壳"且关联合同已不再满足触发条件的异常
     * 4. 查询满足异常条件的合同并为其创建新异常记录（若不存在活跃记录）
     */
    @Override
    @Scheduled(cron = "0 5 1 * * ?")
    public void generateAnomalies()
    {
        // 1. 清理孤儿异常记录（合同已被删除但异常记录残留）
        anomalyMapper.deleteOrphaned();

        // 2. 刷新所有合同 focus，确保查询条件基于最新值
        contractService.refreshFocusAll();

        // 3. 反向清理：合同已不再满足触发条件且异常仍是空壳（未填写）的，自动删除
        anomalyMapper.deleteStaleShells();

        // 4. 查询并生成
        List<CrmContract> contracts = contractMapper.selectAnomalyContracts();
        List<CrmContractAnomaly> toInsert = new ArrayList<>();
        for (CrmContract c : contracts) {
            CrmContractAnomaly existing = anomalyMapper.selectActiveByContractId(c.getId());
            if (existing == null) {
                CrmContractAnomaly a = new CrmContractAnomaly();
                a.setContractId(c.getId());
                toInsert.add(a);
            }
        }
        if (!toInsert.isEmpty()) {
            anomalyMapper.batchInsert(toInsert);
        }
    }
}
