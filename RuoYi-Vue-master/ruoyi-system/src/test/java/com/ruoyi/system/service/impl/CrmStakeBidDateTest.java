package com.ruoyi.system.service.impl;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.system.domain.CrmBidInfo;
import com.ruoyi.system.domain.CrmBusinessLead;
import com.ruoyi.system.mapper.CrmBidInfoMapper;
import com.ruoyi.system.mapper.CrmBusinessLeadMapper;

/** 直接运行 main；两边编辑、导入必须在写库前拒绝日期不一致。 */
public class CrmStakeBidDateTest
{
    public static void main(String[] args) throws Exception
    {
        LocalDate day = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        CrmBusinessLead lead = new CrmBusinessLead();
        lead.setId(1L);
        lead.setLeadNumber("0001");
        lead.setCurrentStage("投果-中标");
        lead.setStakeDate(java.sql.Date.valueOf(day));
        CrmBidInfo bid = new CrmBidInfo();
        bid.setId(2L);
        bid.setLeadNumber("0001");
        bid.setBidTimeType("本周中标");
        bid.setBidDate(java.sql.Date.valueOf(day.minusDays(1)));
        bid.setCustomerName("客户");
        bid.setCustomerRelationOwner("负责人");
        bid.setBidAmount(BigDecimal.ONE);
        CrmBusinessLeadServiceImpl leads = new CrmBusinessLeadServiceImpl();
        CrmBidInfoServiceImpl bids = new CrmBidInfoServiceImpl();
        Object[] pair = {lead, bid};
        CrmBusinessLeadMapper leadMapper = (CrmBusinessLeadMapper) Proxy.newProxyInstance(
            CrmBusinessLeadMapper.class.getClassLoader(), new Class<?>[] {CrmBusinessLeadMapper.class}, (proxy, method, values) -> {
                if (method.getName().equals("selectByLeadNumberForUpdate")) {
                    if (!"0001".equals(values[0])) throw new AssertionError("必须按线索编号关联");
                    return pair[0];
                }
                if (method.getName().equals("selectByIdForUpdate")) return lead;
                throw new AssertionError("校验前不应执行：" + method.getName());
            });
        CrmBidInfoMapper bidMapper = (CrmBidInfoMapper) Proxy.newProxyInstance(
            CrmBidInfoMapper.class.getClassLoader(), new Class<?>[] {CrmBidInfoMapper.class}, (proxy, method, values) -> {
                if (method.getName().equals("selectByLeadNumberForUpdate")) {
                    if (!"0001".equals(values[0])) throw new AssertionError("必须按线索编号关联");
                    return pair[1];
                }
                throw new AssertionError("校验前不应执行：" + method.getName());
            });
        inject(leads, "mapper", leadMapper);
        inject(leads, "bidInfoMapper", bidMapper);
        inject(bids, "leadMapper", leadMapper);
        inject(bids, "mapper", bidMapper);

        rejects(() -> leads.updateEditable(lead));
        rejects(() -> leads.importUpsert(lead));
        rejects(() -> bids.insert(bid));
        rejects(() -> bids.update(bid));
        rejects(() -> bids.importCurrent(bid, day.getYear()));
        bid.setBidDate(java.sql.Date.valueOf(day.minusYears(1)));
        rejects(() -> bids.importHistorical(bid, day.getYear() - 1));

        // 同一上海日期，java.sql.Date 与含时分秒的 Date 应视为一致。
        bid.setBidDate(Date.from(day.atTime(23, 59).atZone(ZoneId.of("Asia/Shanghai")).toInstant()));
        leads.validateImport(lead);
        validateBid(bids, bid);
        lead.setStakeDate(null);
        rejects(() -> leads.validateImport(lead));
        rejects(() -> validateBid(bids, bid));
        lead.setCurrentStage("投标");
        leads.validateImport(lead);
        validateBid(bids, bid);
        pair[0] = null;
        validateBid(bids, bid);
        pair[1] = null;
        lead.setCurrentStage("投果-中标");
        leads.validateImport(lead);
        System.out.println("Stake/bid date checks passed: both edit/import paths, missing dates, matching days and unpaired records");
    }

    private static void inject(Object target, String name, Object value) throws Exception
    {
        var field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static void validateBid(CrmBidInfoServiceImpl service, CrmBidInfo bid) throws Exception
    {
        var method = CrmBidInfoServiceImpl.class.getDeclaredMethod("validateRequired", CrmBidInfo.class);
        method.setAccessible(true);
        try { method.invoke(service, bid); }
        catch (InvocationTargetException e) { throw (Exception) e.getCause(); }
    }

    private interface Check { void run() throws Exception; }

    private static void rejects(Check check) throws Exception
    {
        try { check.run(); }
        catch (ServiceException e) {
            if (!e.getMessage().contains("打桩日期") || !e.getMessage().contains("中标日期")) throw e;
            return;
        }
        throw new AssertionError("日期不一致或缺失应拒绝保存");
    }
}
