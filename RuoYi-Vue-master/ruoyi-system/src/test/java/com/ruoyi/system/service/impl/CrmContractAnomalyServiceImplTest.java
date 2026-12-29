package com.ruoyi.system.service.impl;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.ruoyi.system.domain.CrmContract;
import com.ruoyi.system.domain.CrmContractAnomaly;
import com.ruoyi.system.mapper.CrmContractMapper;
import com.ruoyi.system.mapper.CrmContractAnomalyMapper;

/** 直接运行 main：验证60天分档、移除金额规则后的分类和人工处理记录保护。 */
public class CrmContractAnomalyServiceImplTest
{
    public static void main(String[] args) throws Exception
    {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        List<CrmContract> contracts = List.of(contract(1, today.minusDays(61)), contract(2, today.minusDays(60)),
            contract(3, today.minusDays(61)), contract(4, today.minusDays(61)), contract(5, LocalDate.of(2026, 8, 29)),
            contract(6, today.plusDays(50)), contract(7, today.minusDays(30)), contract(8, today.minusDays(30)));
        contracts.get(5).setFocus("60天内");
        Map<Long, CrmContractAnomaly> existing = new HashMap<>();
        existing.put(1L, anomaly(1, "待提交", "已超期但未超过2个月"));
        existing.put(3L, anomaly(3, "待提交", "人工指定明细"));
        existing.put(4L, anomaly(4, "已提交", "已超期但未超过2个月"));
        existing.put(7L, anomaly(7, "已提交", "预计/实际签署金额低于预测维护金额"));
        existing.get(7L).setProgress("保留已提交的人工进度");
        existing.get(7L).setLeaderNote("保留领导批注");
        existing.put(8L, anomaly(8, "已批注", "预计/实际签署金额低于预测金额"));
        Map<Long, CrmContractAnomaly> result = new HashMap<>();
        CrmContractAnomalyServiceImpl service = new CrmContractAnomalyServiceImpl();
        field(service, "contractMapper", Proxy.newProxyInstance(CrmContractMapper.class.getClassLoader(),
            new Class<?>[]{CrmContractMapper.class}, (p, m, a) -> contracts));
        field(service, "anomalyMapper", Proxy.newProxyInstance(CrmContractAnomalyMapper.class.getClassLoader(),
            new Class<?>[]{CrmContractAnomalyMapper.class}, (p, m, a) -> {
                if (m.getName().equals("selectActiveByContractId")) return existing.get(a[0]);
                if (m.getName().equals("updateAnomaly")) {
                    CrmContractAnomaly row = (CrmContractAnomaly) a[0];
                    if (row.getStatus() != null || row.getProgress() != null || row.getLeaderNote() != null)
                        throw new AssertionError("分档更新不得修改提交状态、进度或批注");
                    result.put(row.getId(), row);
                }
                if (m.getName().equals("batchInsert"))
                    for (Object item : (List<?>) a[0]) {
                        CrmContractAnomaly row = (CrmContractAnomaly) item; result.put(row.getContractId(), row);
                    }
                return 1;
            }));
        service.generateAnomalies();
        check("超期2个月未签署", result.get(1L).getAnomalyDetail());
        check("一类", result.get(1L).getAnomalyCategory());
        check("已超期但未超过2个月", result.get(2L).getAnomalyDetail());
        check("二类", result.get(2L).getAnomalyCategory());
        check("超期2个月未签署", result.get(5L).getAnomalyDetail());
        check("没有按照90/60/30/0的期限跟进新签任务", result.get(6L).getAnomalyDetail());
        check("三类", result.get(6L).getAnomalyCategory());
        check("已超期但未超过2个月", result.get(7L).getAnomalyDetail());
        check("二类", result.get(7L).getAnomalyCategory());
        check("已超期但未超过2个月", result.get(8L).getAnomalyDetail());
        if (result.containsKey(3L) || result.containsKey(4L)) throw new AssertionError("不得覆盖人工明细或已提交记录");
        System.out.println("Contract anomaly classification and retired amount rule checks passed");
    }

    private static CrmContract contract(long id, LocalDate start)
    {
        CrmContract row = new CrmContract(); row.setId(id); row.setFocus("已超期");
        row.setCanSign("是"); row.setMaintainStart(java.sql.Date.valueOf(start));
        row.setActualAmount(new BigDecimal("80")); row.setEstimatedAmount(new BigDecimal("100")); return row;
    }
    private static CrmContractAnomaly anomaly(long id, String status, String detail)
    {
        CrmContractAnomaly row = new CrmContractAnomaly(); row.setId(id); row.setStatus(status);
        row.setAnomalyCategory("二类"); row.setAnomalyDetail(detail); return row;
    }
    private static void field(Object target, String name, Object value) throws Exception
    {
        Field field = target.getClass().getDeclaredField(name); field.setAccessible(true); field.set(target, value);
    }
    private static void check(Object expected, Object actual)
    {
        if (!expected.equals(actual)) throw new AssertionError("expected=" + expected + ", actual=" + actual);
    }
}
