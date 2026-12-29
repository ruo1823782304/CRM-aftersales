package com.ruoyi.system.service.impl;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.system.domain.CrmCustomerService;
import com.ruoyi.system.domain.CrmCustomerServiceDone;
import com.ruoyi.system.domain.CrmDispatchContract;
import com.ruoyi.system.domain.CrmDispatchTask;
import com.ruoyi.system.mapper.CrmCustomerServiceDoneMapper;
import com.ruoyi.system.mapper.CrmCustomerServiceMapper;
import com.ruoyi.system.mapper.CrmDispatchAlertSnoozeMapper;
import com.ruoyi.system.mapper.CrmDispatchContractMapper;
import com.ruoyi.system.mapper.CrmDispatchTaskMapper;
import com.ruoyi.system.domain.CrmDispatchAlertSnooze;
import com.ruoyi.system.service.ICrmDispatchService;
import com.ruoyi.system.utils.CrmCustomerServiceTaskPlanner;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.system.utils.CrmNamedDataExemption;

/**
 * 任务下发Service业务层处理
 */
@Service
public class CrmDispatchServiceImpl implements ICrmDispatchService
{
    private static final Logger log = LoggerFactory.getLogger(CrmDispatchServiceImpl.class);

    @Autowired private CrmDispatchContractMapper contractMapper;
    @Autowired private CrmDispatchTaskMapper taskMapper;
    @Autowired private CrmDispatchAlertSnoozeMapper snoozeMapper;
    @Autowired private CrmCustomerServiceMapper customerServiceMapper;
    @Autowired private CrmCustomerServiceDoneMapper doneMapper;
    @Autowired private com.ruoyi.system.service.ICrmCustomerServiceDoneService customerServiceDoneService;

    private static final String SRC_CONTRACT = "新签";
    private static final String SRC_SERVICE = "客户服务";

    /** 新签四节点：节点 -> 提前天数 */
    private static final String[] NODES = {"90D", "60D", "30D", "0D"};
    private static final int[] NODE_DAYS = {90, 60, 30, 0};

    /** 客户服务类型 -> done 表 service_type 写值 */
    private static final String[] SVC_TYPES = {"回访", "巡检", "问题追踪", "服务报告"};
    private static final String[] SVC_DONE_TYPES = {"回访", "巡检", "问题追踪记录表", "服务报告"};

    private static String nodeDesc(String node)
    {
        switch (node)
        {
            case "90D": return "完成新签意向确认（确认客户新签意向及流程安排，包括邮件通知续费、沟通确认意向等）";
            case "60D": return "确认最终维护价格（邮件通知续费、沟通确认维护价格，提供报价单等）";
            case "30D": return "磋商维护合同内容（邮件通知续费、确认合同模板，合同初审）";
            default:    return "完成合同签署流程（邮件续费成功通知、预售等）";
        }
    }

    private static LocalDate toLocal(Date d)
    {
        return d == null ? null : d.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }

    private static Date toDate(LocalDate d)
    {
        return d == null ? null : Date.from(d.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    // ============================ 新签任务源 ============================

    @Override
    public List<CrmDispatchContract> selectContractList(CrmDispatchContract query)
    {
        return contractMapper.selectList(query);
    }

    @Override
    @Transactional
    public int importContracts(List<CrmDispatchContract> list)
    {
        if (list == null || list.isEmpty()) return 0;
        for (CrmDispatchContract c : list)
            c.setCustomerName(com.ruoyi.system.utils.CrmCustomerNames.require(c.getCustomerName()));
        int n = 0;
        for (CrmDispatchContract c : list)
        {
            CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(c.getResponsibleUserId(), c.getResponsible()));
            if (StringUtils.isEmpty(c.getTaskName()) || StringUtils.isEmpty(c.getCustomerName())) continue;
            CrmDispatchContract exist = contractMapper.selectByUk(
                    c.getTaskName(), nz(c.getProductMode()), nz(c.getContractNo()));
            if (exist == null)
            {
                contractMapper.insert(c);
            }
            else
            {
                CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(exist.getResponsibleUserId(), exist.getResponsible()));
                c.setId(exist.getId());
                contractMapper.update(c);
            }
            n++;
        }
        return n;
    }

    private static String nz(String s) { return s == null ? "" : s; }

    // ============================ 分析 ============================

    @Override
    public Map<String, Object> analysis(Integer year)
    {
        CrmDispatchContract q = new CrmDispatchContract();
        q.setTaskYear(year);
        CrmDataScopeUtils.setResponsibleScope(q);
        List<CrmDispatchContract> contracts = contractMapper.selectList(q);

        // 指标
        java.util.Set<String> taskNames = new java.util.HashSet<>();
        java.util.Set<String> customers = new java.util.HashSet<>();
        java.util.Set<String> modules = new java.util.HashSet<>();
        BigDecimal estTotal = BigDecimal.ZERO, actTotal = BigDecimal.ZERO;
        // 模块汇总
        Map<String, long[]> moduleCount = new TreeMap<>();      // module -> [taskCnt, custCnt placeholder]
        Map<String, BigDecimal[]> moduleAmt = new TreeMap<>();  // module -> [est, act]
        Map<String, java.util.Set<String>> moduleCust = new HashMap<>();
        // 责任人汇总
        Map<String, java.util.Set<String>> ownerCust = new HashMap<>();
        Map<String, java.util.Set<String>> ownerModule = new HashMap<>();
        Map<String, Integer> ownerTask = new HashMap<>();
        Map<String, BigDecimal[]> ownerAmt = new HashMap<>();
        // 按客户名称汇总（增补-2）：产品数(模块去重)/预计签署月份(去重)/预测维护金额(求和)
        Map<String, java.util.Set<String>> custModules = new TreeMap<>();
        Map<String, java.util.Set<Integer>> custMonths = new TreeMap<>();
        Map<String, BigDecimal> custEst = new TreeMap<>();

        for (CrmDispatchContract c : contracts)
        {
            taskNames.add(c.getTaskName());
            if (StringUtils.isNotEmpty(c.getCustomerName())) customers.add(c.getCustomerName());
            if (StringUtils.isNotEmpty(c.getProductMode())) modules.add(c.getProductMode());
            BigDecimal est = c.getEstimatedAmount() == null ? BigDecimal.ZERO : c.getEstimatedAmount();
            BigDecimal act = c.getActualAmount() == null ? BigDecimal.ZERO : c.getActualAmount();
            estTotal = estTotal.add(est);
            actTotal = actTotal.add(act);

            String m = nz(c.getProductMode());
            moduleCount.computeIfAbsent(m, k -> new long[]{0, 0})[0]++;
            BigDecimal[] ma = moduleAmt.computeIfAbsent(m, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            ma[0] = ma[0].add(est); ma[1] = ma[1].add(act);
            moduleCust.computeIfAbsent(m, k -> new java.util.HashSet<>()).add(nz(c.getCustomerName()));

            String o = nz(c.getResponsible());
            ownerCust.computeIfAbsent(o, k -> new java.util.HashSet<>()).add(nz(c.getCustomerName()));
            ownerModule.computeIfAbsent(o, k -> new java.util.HashSet<>()).add(m);
            ownerTask.merge(o, 1, Integer::sum);
            BigDecimal[] oa = ownerAmt.computeIfAbsent(o, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            oa[0] = oa[0].add(est); oa[1] = oa[1].add(act);

            // 按客户名称汇总
            if (StringUtils.isNotEmpty(c.getCustomerName()))
            {
                String cust = c.getCustomerName();
                if (StringUtils.isNotEmpty(c.getProductMode()))
                    custModules.computeIfAbsent(cust, k -> new java.util.HashSet<>()).add(c.getProductMode());
                else
                    custModules.computeIfAbsent(cust, k -> new java.util.HashSet<>());
                if (c.getSignDate() != null)
                {
                    LocalDate sd = toLocal(c.getSignDate());
                    custMonths.computeIfAbsent(cust, k -> new java.util.TreeSet<>()).add(sd.getMonthValue());
                }
                else
                {
                    custMonths.computeIfAbsent(cust, k -> new java.util.TreeSet<>());
                }
                custEst.merge(cust, est, BigDecimal::add);
            }
        }

        // 客户服务
        CrmCustomerService sq = new CrmCustomerService();
        sq.setServiceYear(year);
        CrmDataScopeUtils.setResponsibleScope(sq);
        List<CrmCustomerService> services = customerServiceMapper.selectList(sq);
        java.util.Set<String> svcCustomers = new java.util.HashSet<>();
        int[] freqTotals = new int[4];
        Map<String, java.util.Set<String>> ownerSvcCust = new HashMap<>();
        Map<String, Integer> ownerSvcTask = new HashMap<>();
        for (CrmCustomerService s : services)
        {
            if (year != null && s.getServiceYear() != null && !year.equals(s.getServiceYear())) continue;
            svcCustomers.add(nz(s.getCustomerName()));
            int[] freqs = freqsOf(s);
            int sum = 0;
            for (int i = 0; i < 4; i++) { freqTotals[i] += freqs[i]; sum += freqs[i]; }
            String o = nz(s.getResponsible());
            ownerSvcCust.computeIfAbsent(o, k -> new java.util.HashSet<>()).add(nz(s.getCustomerName()));
            ownerSvcTask.merge(o, sum, Integer::sum);
        }

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("contractTaskCount", contracts.size());
        r.put("customerCount", customers.size());
        r.put("moduleCount", modules.size());
        r.put("estimatedTotal", estTotal);
        r.put("actualTotal", actTotal);
        r.put("serviceCustomerCount", svcCustomers.size());
        int svcTaskTotal = freqTotals[0] + freqTotals[1] + freqTotals[2] + freqTotals[3];
        r.put("serviceTaskCount", svcTaskTotal);
        r.put("pendingNodeCount", contracts.size() * 4);

        // 模块汇总表
        List<Map<String, Object>> moduleRows = new ArrayList<>();
        for (Map.Entry<String, long[]> e : moduleCount.entrySet())
        {
            String m = e.getKey();
            BigDecimal[] ma = moduleAmt.get(m);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("module", m);
            row.put("taskCount", e.getValue()[0]);
            row.put("customerCount", moduleCust.get(m).size());
            row.put("estimated", ma[0]);
            row.put("actual", ma[1]);
            row.put("diff", ma[1].subtract(ma[0]));
            moduleRows.add(row);
        }
        r.put("moduleSummary", moduleRows);

        // 责任人汇总表
        List<Map<String, Object>> ownerRows = new ArrayList<>();
        java.util.Set<String> owners = new java.util.LinkedHashSet<>();
        owners.addAll(ownerTask.keySet());
        owners.addAll(ownerSvcTask.keySet());
        for (String o : owners)
        {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("owner", o);
            row.put("customerCount", ownerCust.getOrDefault(o, java.util.Collections.emptySet()).size());
            row.put("moduleCount", ownerModule.getOrDefault(o, java.util.Collections.emptySet()).size());
            row.put("contractTaskCount", ownerTask.getOrDefault(o, 0));
            BigDecimal[] oa = ownerAmt.getOrDefault(o, new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            row.put("estimated", oa[0]);
            row.put("actual", oa[1]);
            row.put("serviceCustomerCount", ownerSvcCust.getOrDefault(o, java.util.Collections.emptySet()).size());
            row.put("serviceTaskCount", ownerSvcTask.getOrDefault(o, 0));
            ownerRows.add(row);
        }
        r.put("ownerSummary", ownerRows);

        // 客户服务频率汇总
        List<Map<String, Object>> svcRows = new ArrayList<>();
        for (int i = 0; i < 4; i++)
        {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("type", SVC_TYPES[i]);
            row.put("yearlyTaskCount", freqTotals[i]);
            row.put("rule", "按" + SVC_TYPES[i] + "频率均摊到月生成年度任务");
            svcRows.add(row);
        }
        r.put("serviceSummary", svcRows);

        // 按客户名称分析表（增补-2）
        List<Map<String, Object>> custRows = new ArrayList<>();
        for (String cust : custEst.keySet())
        {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("customerName", cust);
            row.put("productCount", custModules.getOrDefault(cust, java.util.Collections.emptySet()).size());
            java.util.Set<Integer> months = custMonths.getOrDefault(cust, java.util.Collections.emptySet());
            StringBuilder mb = new StringBuilder();
            for (Integer mo : months)
            {
                if (mb.length() > 0) mb.append("、");
                mb.append(mo).append("月");
            }
            row.put("signMonths", mb.toString());
            row.put("estimated", custEst.getOrDefault(cust, BigDecimal.ZERO));
            custRows.add(row);
        }
        r.put("customerSummary", custRows);

        return r;
    }

    private static int[] freqsOf(CrmCustomerService s)
    {
        return new int[]{
            s.getVisitFreq() == null ? 0 : s.getVisitFreq(),
            s.getInspectionFreq() == null ? 0 : s.getInspectionFreq(),
            s.getIssueTrackingFreq() == null ? 0 : s.getIssueTrackingFreq(),
            s.getServiceReportFreq() == null ? 0 : s.getServiceReportFreq()
        };
    }

    // ============================ 节点生成 ============================

    @Override
    @Transactional
    public int generateNodes(Integer year)
    {
        return generateContractNodes(year);
    }

    @Override
    @Transactional
    public int regenerateServiceNodes(Integer year, Set<Long> serviceIds)
    {
        // 客户关怀任务已迁移至“客户服务总览-任务预览-正式生成任务”。
        return 0;
    }

    private int generateContractNodes(Integer year)
    {
        int count = 0;
        int skipped = 0;
        List<String> taskNames = contractMapper.selectDistinctTaskNames(year);
        for (String taskName : taskNames)
        {
            // 单组异常隔离：一个任务名称分组生成失败，不连累其余分组（增补-3 弹性）
            try
            {
                List<CrmDispatchContract> group = contractMapper.selectByTaskName(taskName, year);
                if (group == null || group.isEmpty()) continue;
                // ponytail: 跨部同名任务拒绝部门级重算；共享任务需将部门加入业务键后再支持。
                for (CrmDispatchContract row : group)
                    CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(row.getResponsibleUserId(), row.getResponsible()));
                // 基准：组内最早维护开始时间（剔除空值）
                LocalDate base = null;
                for (CrmDispatchContract c : group)
                {
                    LocalDate ms = toLocal(c.getMaintainStart());
                    if (ms != null && (base == null || ms.isBefore(base))) base = ms;
                }
                if (base == null) continue; // 无维护开始时间，无法计划

                CrmDispatchContract head = group.get(0);
                // 产品模块（多模块合并展示，过多时截断为"前N个…等M个模块"）
                java.util.Set<String> mods = new java.util.LinkedHashSet<>();
                BigDecimal est = BigDecimal.ZERO;
                for (CrmDispatchContract c : group)
                {
                    if (StringUtils.isNotEmpty(c.getProductMode())) mods.add(c.getProductMode());
                    if (c.getEstimatedAmount() != null) est = est.add(c.getEstimatedAmount());
                }
                String moduleDisplay = moduleDisplay(mods);
                String amountText = "预计 " + est.stripTrailingZeros().toPlainString();

                // 签署阶段裁剪（Bug2）：合同已签时，签署阶段之后的节点不再下发，已存在的待下发节点删除
                int cutoff = computeSignCutoff(group);
                boolean signed = isSigned(group);

                for (int i = 0; i < NODES.length; i++)
                {
                    String node = NODES[i];
                    LocalDate dispatch = base.minusDays(NODE_DAYS[i]);
                    LocalDate winStart = dispatch;
                    LocalDate winEnd = (i < NODES.length - 1) ? base.minusDays(NODE_DAYS[i + 1]) : base;

                    CrmDispatchTask exist = taskMapper.selectByUk(SRC_CONTRACT, taskName, node);
                    if (exist != null) CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(exist.getResponsibleUserId(), exist.getResponsible()));
                    if (i > cutoff)
                    {
                        // 签署阶段之后：不生成；撤回旧节点（待下发 + 已下发待处理都删除，仅保留已处理）
                        if (exist != null && !"已处理".equals(exist.getStatus()))
                        {
                            taskMapper.deleteByIds(new Long[]{ exist.getId() });
                        }
                        continue;
                    }
                    if (exist != null && "已处理".equals(exist.getStatus())) continue; // 冻结
                    // 已签且该节点源标记“是”：保留为已处理记录，不再下发/提醒（源端完成信号回灌任务实例）
                    boolean nodeDone = signed && groupNodeDone(group, i);
                    CrmDispatchTask t = exist != null ? exist : new CrmDispatchTask();
                    t.setSource(SRC_CONTRACT);
                    t.setRefId(head.getId());
                    t.setRefKey(taskName);
                    t.setTaskName(taskName);
                    t.setNode(node);
                    t.setCustomerName(head.getCustomerName());
                    t.setProductMode(moduleDisplay);
                    t.setResponsible(head.getResponsible());
                    t.setResponsibleUserId(head.getResponsibleUserId());
                    t.setTaskDesc(nodeDesc(node));
                    t.setAmountOrFreq(amountText);
                    t.setDispatchTime(toDate(dispatch));
                    t.setWindowStart(toDate(winStart));
                    t.setWindowEnd(toDate(winEnd));
                    t.setDueDate(toDate(winEnd));
                    t.setTaskYear(year);
                    if (nodeDone)
                    {
                        // 签署阶段节点：置为已处理记录，保留但不再进待办/提醒
                        t.setStatus("已处理");
                        if (t.getProcessTime() == null) t.setProcessTime(DateUtils.getNowDate());
                        if (exist == null) taskMapper.insert(t); else taskMapper.update(t);
                    }
                    else if (exist == null)
                    {
                        t.setStatus("待下发");
                        taskMapper.insert(t);
                    }
                    else
                    {
                        // 未完成：仅重算时间，保留状态
                        taskMapper.update(t);
                    }
                    count++;
                }
            }
            catch (Exception e)
            {
                skipped++;
                log.error("生成新签下发节点失败，跳过任务名称分组[{}]：{}", taskName, e.getMessage(), e);
            }
        }
        if (skipped > 0) log.warn("新签下发节点生成完成，跳过 {} 个异常分组", skipped);
        return count;
    }

    /** 产品模块展示：≤5 个直接顿号拼接；>5 个显示"前5个…等M个模块"，避免无意义超长串。 */
    private static String moduleDisplay(java.util.Set<String> mods)
    {
        if (mods == null || mods.isEmpty()) return "";
        if (mods.size() <= 5) return String.join("、", mods);
        java.util.Iterator<String> it = mods.iterator();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 5; i++)
        {
            if (i > 0) sb.append("、");
            sb.append(it.next());
        }
        sb.append("…等").append(mods.size()).append("个模块");
        return sb.toString();
    }

    /** 已签判定：分组内任一行已填合同编号即视为已签。 */
    private static boolean isSigned(List<CrmDispatchContract> group)
    {
        for (CrmDispatchContract c : group)
        {
            if (StringUtils.isNotEmpty(c.getContractNo())) return true;
        }
        return false;
    }

    /** 某节点是否完成：分组内任一行该节点标志为“是”即算完成（0=90D,1=60D,2=30D,3=0D）。 */
    private static boolean groupNodeDone(List<CrmDispatchContract> group, int nodeIndex)
    {
        for (CrmDispatchContract c : group)
        {
            String[] flags = { c.getTask90d(), c.getTask60d(), c.getTask30d(), c.getTask0d() };
            if ("是".equals(StringUtils.trim(flags[nodeIndex]))) return true;
        }
        return false;
    }

    /**
     * 计算新签节点的"签署阶段裁剪点"（Bug2）。
     * <p>返回保留到的最大节点下标（含）：下标 {@code > cutoff} 的节点不再下发。</p>
     * <ul>
     *   <li>合同未签（无任一行已填合同编号）→ 返回 3，不裁剪，四节点照常生成。</li>
     *   <li>合同已签 → 取第一个标记"是"的节点下标作为签署阶段，仅保留 0..该下标。
     *       （90D 是→只留 90D，跳 60/30/0；90D 否、60D 是→留 90/60，跳 30/0；以此类推）</li>
     *   <li>合同已签但无任一节点标记"是" → 返回 -1，全部不生成（即"合同编号已有则不再下发该任务"）。</li>
     * </ul>
     * 已签判定：分组内任一行已填合同编号即视为已签。节点标志按分组聚合：任一模块行该节点为"是"即视为该阶段完成。
     */
    private int computeSignCutoff(List<CrmDispatchContract> group)
    {
        boolean signed = isSigned(group);
        if (!signed) return NODES.length - 1; // 未签：不裁剪

        // 已签：按节点完成标志（分组内任一行"是"即算完成）定位第一个完成的阶段
        boolean[] done = new boolean[NODES.length];
        for (CrmDispatchContract c : group)
        {
            String[] flags = { c.getTask90d(), c.getTask60d(), c.getTask30d(), c.getTask0d() };
            for (int i = 0; i < NODES.length; i++)
            {
                if ("是".equals(StringUtils.trim(flags[i]))) done[i] = true;
            }
        }
        for (int i = 0; i < NODES.length; i++)
        {
            if (done[i]) return i;
        }
        return -1; // 已签但无节点标记完成 → 全部不生成
    }

    private int generateServiceNodes(Integer year)
    {
        CrmCustomerService sq = new CrmCustomerService();
        sq.setServiceYear(year);
        List<CrmCustomerService> services = customerServiceMapper.selectList(sq);
        return generateServiceNodes(year, services);
    }

    private int generateServiceNodes(Integer year, List<CrmCustomerService> services)
    {
        int count = 0;
        if (services == null || services.isEmpty()) return count;
        int skipped = 0;
        for (CrmCustomerService s : services)
        {
            if (year != null && s.getServiceYear() != null && !year.equals(s.getServiceYear())) continue;
            // 单条客户服务异常隔离，不连累其余（增补-3 弹性）
            try
            {
            int[] freqs = freqsOf(s);
            for (int ti = 0; ti < 4; ti++)
            {
                int n = freqs[ti];
                if (n <= 0) continue;
                int[] months = spreadMonths(n);
                for (int k = 0; k < n; k++)
                {
                    int month = months[k];
                    LocalDate dispatch = LocalDate.of(year, month, 1);
                    int nextMonth = (k < n - 1) ? months[k + 1] : 13;
                    LocalDate winEnd = n == 1
                            ? LocalDate.of(year, 6, 30)
                            : (nextMonth <= 12
                                ? LocalDate.of(year, nextMonth, 1).minusDays(1)
                                : LocalDate.of(year, 12, 31));
                    String node = SVC_TYPES[ti] + "#" + (k + 1);
                    String refKey = "svc:" + s.getId() + ":" + SVC_TYPES[ti];

                    CrmDispatchTask exist = taskMapper.selectByUk(SRC_SERVICE, refKey, node);
                    if (exist != null && "已处理".equals(exist.getStatus())) continue;
                    CrmDispatchTask t = exist != null ? exist : new CrmDispatchTask();
                    t.setSource(SRC_SERVICE);
                    t.setRefId(s.getId());
                    t.setRefKey(refKey);
                    t.setTaskName(SVC_TYPES[ti]);
                    t.setNode(node);
                    t.setCustomerName(s.getCustomerName());
                    t.setProductMode(SVC_TYPES[ti] + " " + n + " 次/年");
                    t.setResponsible(s.getResponsible());
                    t.setResponsibleUserId(s.getResponsibleUserId());
                    t.setTaskDesc("完成" + SVC_TYPES[ti]);
                    t.setAmountOrFreq("频率 " + n);
                    t.setDispatchTime(toDate(dispatch));
                    t.setWindowStart(toDate(dispatch));
                    t.setWindowEnd(toDate(winEnd));
                    t.setDueDate(toDate(winEnd));
                    t.setTaskYear(year);
                    if (exist == null)
                    {
                        t.setStatus("待下发");
                        taskMapper.insert(t);
                    }
                    else
                    {
                        taskMapper.update(t);
                    }
                    count++;
                }
                reconcileServiceCompletions(s.getCustomerName(), SVC_TYPES[ti], year);
            }
            }
            catch (Exception e)
            {
                skipped++;
                log.error("生成客户服务下发节点失败，跳过客户[{}]：{}", s.getCustomerName(), e.getMessage(), e);
            }
        }
        if (skipped > 0) log.warn("客户服务下发节点生成完成，跳过 {} 个异常客户", skipped);
        return count;
    }

    /** 把 N 次任务均摊到 12 个月，返回每次任务的月份(1..12)。freq=12→每月,4→季度,2→半年,1→年初。 */
    private static int[] spreadMonths(int n)
    {
        int[] months = new int[n];
        for (int k = 0; k < n; k++)
        {
            int monthIndex = (int) Math.round((double) k * 12 / n); // 0-based
            if (monthIndex > 11) monthIndex = 11;
            months[k] = monthIndex + 1;
        }
        return months;
    }

    // ============================ 下发计划 ============================

    @Override
    public List<Map<String, Object>> selectPlan(Integer year, String source, String status)
    {
        CrmDispatchTask q = new CrmDispatchTask();
        q.setTaskYear(year);
        q.setSource(SRC_CONTRACT);
        CrmDataScopeUtils.setResponsibleScope(q);
        List<CrmDispatchTask> all = taskMapper.selectList(q);

        // 下发计划仅保留新签来源。
        Map<String, Map<String, Object>> batches = new LinkedHashMap<>();
        for (CrmDispatchTask t : all)
        {
            if (!SRC_CONTRACT.equals(t.getSource()))
            {
                continue;
            }
            String batchKey;
            String nodeLabel;
            nodeLabel = t.getNode();
            batchKey = t.getSource() + "|" + nodeLabel;
            Map<String, Object> b = batches.computeIfAbsent(batchKey, k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("source", t.getSource());
                m.put("node", nodeLabel);
                m.put("taskCount", 0);
                m.put("_customers", new java.util.HashSet<String>());
                m.put("_owners", new java.util.HashSet<String>());
                m.put("dispatchedCount", 0);
                return m;
            });
            b.put("taskCount", (int) b.get("taskCount") + 1);
            ((java.util.Set<String>) b.get("_customers")).add(nz(t.getCustomerName()));
            ((java.util.Set<String>) b.get("_owners")).add(nz(t.getResponsible()));
            if (!"待下发".equals(t.getStatus())) b.put("dispatchedCount", (int) b.get("dispatchedCount") + 1);
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> b : batches.values())
        {
            int total = (int) b.get("taskCount");
            int dispatched = (int) b.get("dispatchedCount");
            String st = dispatched == 0 ? "待下发" : (dispatched >= total ? "已下发" : "部分下发");
            if (StringUtils.isNotEmpty(status) && !status.equals(st)) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("source", b.get("source"));
            row.put("node", b.get("node"));
            row.put("taskCount", total);
            row.put("customerCount", ((java.util.Set<?>) b.get("_customers")).size());
            row.put("ownerCount", ((java.util.Set<?>) b.get("_owners")).size());
            row.put("status", st);
            rows.add(row);
        }

        return rows;
    }

    @Override
    @Transactional
    public int dispatchNow()
    {
        Date today = DateUtils.getNowDate();
        Set<Long> owners = com.ruoyi.common.utils.SecurityUtils.getAuthentication() == null ? null : CrmDataScopeUtils.getOperableUserIds();
        return taskMapper.markDispatched(today, owners == null ? null : owners.isEmpty() ? List.of(-1L) : new ArrayList<>(owners));
    }

    @Override
    public Map<String, Object> taskYearOptions()
    {
        int currentYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR);
        List<Integer> years = taskMapper.selectDistinctYears();
        if (years == null) years = new ArrayList<>();
        // 始终把服务端当前年度纳入下拉，保证默认年份可选
        if (!years.contains(currentYear))
        {
            years.add(currentYear);
            years.sort(java.util.Collections.reverseOrder());
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("currentYear", currentYear);
        r.put("years", years);
        return r;
    }

    // ============================ 任务处理 ============================

    @Override
    public List<CrmDispatchTask> selectMyTasks(CrmDispatchTask query)
    {
        // 通用“我的任务”只展示新签；客户关怀任务在客户服务总览内闭环。
        return taskMapper.selectUnifiedMyTasks(query);
    }

    @Override
    public CrmDispatchTask selectTaskById(Long id)
    {
        CrmDispatchTask row = taskMapper.selectById(id);
        if (row != null) CrmNamedDataExemption.checkRead(CrmNamedDataExemption.ownerId(row.getResponsibleUserId(), row.getResponsible()));
        return row;
    }

    @Override
    @Transactional
    public int processTask(CrmDispatchTask input, Set<Long> operableUserIds)
    {
        CrmDispatchTask t = taskMapper.selectByIdForUpdate(input.getId());
        if (t == null) return 0;
        if (!SRC_CONTRACT.equals(t.getSource())) return 0;
        // 写权限校验：只能处理可操作范围内的数据
        if (!CrmDataScopeUtils.isOperable(operableUserIds, t.getResponsibleUserId())) return 0;
        // 只有已经触发、仍待处理的本人任务可以完成；未触发和已完成任务均拒绝。
        if (!"待处理".equals(t.getStatus())) return 0;

        if (SRC_SERVICE.equals(t.getSource()))
        {
            String completionMethod = StringUtils.trim(input.getCompletionMethod());
            if (!"现场".equals(completionMethod) && !"远程".equals(completionMethod))
            {
                throw new IllegalArgumentException("请选择完成方式（现场或远程）");
            }
            if (input.getCompletionTime() == null)
            {
                throw new IllegalArgumentException("请选择完成时间");
            }
            LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
            CrmCustomerServiceDoneServiceImpl.validateCompletionTime(input.getCompletionTime(), today);
            String contact = StringUtils.trim(input.getContact());
            if (StringUtils.isEmpty(contact))
            {
                throw new IllegalArgumentException("请填写客户对接人");
            }
            String remainingIssues = StringUtils.trim(input.getRemainingIssues());
            if (remainingIssues != null && remainingIssues.length() > 1000)
            {
                throw new IllegalArgumentException("遗留事项不能超过1000字");
            }

            t.setStatus("已处理");
            t.setProcessTime(input.getCompletionTime());
            taskMapper.update(t);

            // 任务的只读字段以数据库原任务为准，避免前端篡改后写入已完成台账
            CrmCustomerServiceDone done = new CrmCustomerServiceDone();
            done.setResponsible(t.getResponsible());
            done.setResponsibleUserId(t.getResponsibleUserId());
            done.setCustomerName(t.getCustomerName());
            done.setServiceType(doneTypeOf(t.getTaskName()));
            applyServicePlanningFields(t, done);
            done.setCompletionMethod(completionMethod);
            done.setCompletionTime(input.getCompletionTime());
            // 新完成记录必须带初始关注标识；周五批处理只负责刷新存量记录。
            done.setFocus(CrmCustomerServiceDoneServiceImpl.calculateFridayFocus(input.getCompletionTime(), today));
            done.setContact(contact);
            if (input.getVisitEmailFeedbackTime() != null)
                done.setVisitEmailFeedbackTime(input.getVisitEmailFeedbackTime());
            done.setRemainingIssues(remainingIssues);
            customerServiceDoneService.insert(done);
        }
        else
        {
            // 新签任务继续沿用原处理方式和提交物路径
            t.setStatus("已处理");
            t.setProcessTime(input.getProcessTime() != null ? input.getProcessTime() : DateUtils.getNowDate());
            t.setProcessDesc(input.getProcessDesc());
            t.setSubmitPath(input.getSubmitPath());
            taskMapper.update(t);

            if (!SRC_CONTRACT.equals(t.getSource())) return 1;
            // 回灌：本任务名称分组所有模块行 + crm_contract
            contractMapper.updateGroupTaskFlag(t.getRefKey(), t.getNode(), "是");
            List<CrmDispatchContract> group = contractMapper.selectByTaskName(t.getRefKey(), t.getTaskYear());
            for (CrmDispatchContract c : group)
            {
                contractMapper.updateContractTaskFlagByKey(
                        c.getCustomerName(), c.getProductMode(), c.getContractNo(), t.getNode(), "是");
            }
        }
        return 1;
    }

    private static void applyServicePlanningFields(CrmDispatchTask task, CrmCustomerServiceDone done)
    {
        done.setServiceRequirementId(task.getRefId());
        done.setPlanYear(task.getTaskYear());
        int separator = task.getNode() == null ? -1 : task.getNode().lastIndexOf('#');
        if (separator < 0) return;
        try
        {
            int sequence = Integer.parseInt(task.getNode().substring(separator + 1));
            done.setPlanSequence(sequence);
            String frequencyText = StringUtils.trim(task.getAmountOrFreq());
            int frequency = frequencyText == null ? 0
                : Integer.parseInt(frequencyText.replace("频率", "").trim());
            List<Integer> months = CrmCustomerServiceTaskPlanner.planMonths(frequency);
            if (sequence <= 0 || sequence > months.size()) return;
            int month = months.get(sequence - 1);
            done.setPlanMonth(month);
            CrmCustomerServiceTaskPlanner.PlanPeriod period = CrmCustomerServiceTaskPlanner.planPeriods(task.getTaskYear(), frequency).get(sequence - 1);
            done.setDispatchDate(toDate(period.getDispatchDate()));
            done.setDeadlineDate(toDate(period.getDeadline()));
            done.setTaskStatus("已完成");
            done.setActivatedAt(DateUtils.getNowDate());
            done.setSystemTaskKey(CrmCustomerServiceTaskPlanner.systemTaskKey(
                task.getRefId(), done.getServiceType(), task.getTaskYear(), sequence));
        }
        catch (NumberFormatException ignored)
        {
        }
    }

    private static String doneTypeOf(String svcType)
    {
        for (int i = 0; i < SVC_TYPES.length; i++)
        {
            if (SVC_TYPES[i].equals(svcType)) return SVC_DONE_TYPES[i];
        }
        return svcType;
    }

    private static String taskTypeOf(String doneType)
    {
        String normalized = StringUtils.trim(doneType);
        for (int i = 0; i < SVC_DONE_TYPES.length; i++)
        {
            if (SVC_DONE_TYPES[i].equals(normalized) || SVC_TYPES[i].equals(normalized)) return SVC_TYPES[i];
        }
        return null;
    }

    /**
     * 已完成记录先匹配同客户、同服务类型、同年度的已处理任务；剩余记录再按计划时间
     * 将未处理任务置为已处理，使原任务内容完整进入任务台账。
     * 不按责任人匹配，避免客户转交后重复下发。
     */
    private int reconcileServiceCompletions(String customerName, String taskName, Integer year)
    {
        if (StringUtils.isEmpty(customerName) || StringUtils.isEmpty(taskName) || year == null) return 0;
        List<Date> unmatchedCompletionTimes = new ArrayList<>(
                doneMapper.selectCompletionTimesByCustomerAndTypeAndYear(
                        customerName, doneTypeOf(taskName), year));
        if (unmatchedCompletionTimes.isEmpty()) return 0;

        List<CrmDispatchTask> tasks = taskMapper.selectServiceTasksForReconcile(customerName, taskName, year);
        for (CrmDispatchTask task : tasks)
        {
            if (!"已处理".equals(task.getStatus()) || unmatchedCompletionTimes.isEmpty()) continue;
            int matchedIndex = findCompletionTime(unmatchedCompletionTimes, task.getProcessTime());
            unmatchedCompletionTimes.remove(matchedIndex >= 0 ? matchedIndex : 0);
        }

        int updated = 0;
        for (CrmDispatchTask task : tasks)
        {
            if (!"已处理".equals(task.getStatus()) && !unmatchedCompletionTimes.isEmpty())
            {
                task.setStatus("已处理");
                task.setProcessTime(unmatchedCompletionTimes.remove(0));
                updated += taskMapper.update(task);
            }
        }
        return updated;
    }

    private static int findCompletionTime(List<Date> completionTimes, Date processTime)
    {
        LocalDate processDate = toLocal(processTime);
        if (processDate == null) return -1;
        for (int i = 0; i < completionTimes.size(); i++)
        {
            if (processDate.equals(toLocal(completionTimes.get(i)))) return i;
        }
        return -1;
    }

    @Override
    @Transactional
    public int syncCompletedServiceTask(CrmCustomerServiceDone done)
    {
        // 历史接口保留兼容，但客户关怀完成数据不再同步到通用任务表。
        return 0;
    }

    /** 已明确计划序号时只完成对应任务，避免多频次任务串期。 */
    private int completePlannedServiceTask(CrmCustomerServiceDone done, String taskName)
    {
        Integer year = done.getPlanYear() != null
            ? done.getPlanYear() : toLocal(done.getCompletionTime()).getYear();
        String expectedNode = taskName + "#" + done.getPlanSequence();
        List<CrmDispatchTask> tasks = taskMapper.selectServiceTasksForReconcile(
            done.getCustomerName(), taskName, year);
        for (CrmDispatchTask task : tasks)
        {
            if (!Objects.equals(done.getServiceRequirementId(), task.getRefId())
                || !expectedNode.equals(task.getNode())) continue;
            if ("已处理".equals(task.getStatus())) return 0;
            task.setStatus("已处理");
            task.setProcessTime(done.getCompletionTime());
            return taskMapper.update(task);
        }
        return 0;
    }

    private void reconcileDueServiceCompletions(Date today)
    {
        java.util.Set<String> reconciled = new java.util.HashSet<>();
        for (CrmDispatchTask task : taskMapper.selectToDispatch(today))
        {
            if (!SRC_SERVICE.equals(task.getSource())) continue;
            String key = task.getCustomerName() + "\u0000" + task.getTaskName() + "\u0000" + task.getTaskYear();
            if (reconciled.add(key))
            {
                reconcileServiceCompletions(task.getCustomerName(), task.getTaskName(), task.getTaskYear());
            }
        }
    }

    @Override
    @Transactional
    public int deleteTasks(Long[] ids)
    {
        for (Long id : ids)
        {
            CrmDispatchTask row = taskMapper.selectById(id);
            if (row != null) CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(row.getResponsibleUserId(), row.getResponsible()));
        }
        return taskMapper.deleteByIds(ids);
    }

    // ============================ 登录到期弹窗 ============================

    @Override
    public List<Map<String, Object>> overdueAlert(Long userId)
    {
        Date today = DateUtils.getNowDate();
        List<CrmDispatchTask> overdue = taskMapper.selectOverdueByUser(userId, today);
        // 读取该用户各来源 snooze
        Map<String, Date> snoozeMap = new HashMap<>();
        for (CrmDispatchAlertSnooze s : snoozeMapper.selectByUser(userId))
        {
            snoozeMap.put(s.getSource(), s.getSnoozeUntil());
        }
        LocalDate todayLd = toLocal(today);

        Map<String, List<Map<String, Object>>> bySource = new LinkedHashMap<>();
        for (CrmDispatchTask t : overdue)
        {
            Date until = snoozeMap.get(t.getSource());
            if (until != null && !toLocal(until).isBefore(todayLd)) continue; // snooze_until > 今天则跳过
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("taskName", t.getTaskName());
            item.put("node", t.getNode());
            item.put("customerName", t.getCustomerName());
            item.put("productMode", t.getProductMode());
            item.put("windowEnd", t.getWindowEnd());
            bySource.computeIfAbsent(t.getSource(), k -> new ArrayList<>()).add(item);
        }

        List<Map<String, Object>> result = new ArrayList<>();
        for (Map.Entry<String, List<Map<String, Object>>> e : bySource.entrySet())
        {
            Map<String, Object> grp = new LinkedHashMap<>();
            grp.put("source", e.getKey());
            grp.put("count", e.getValue().size());
            grp.put("tasks", e.getValue());
            result.add(grp);
        }
        return result;
    }

    @Override
    public int snooze(Long userId, String source, int days)
    {
        CrmDispatchAlertSnooze s = new CrmDispatchAlertSnooze();
        s.setUserId(userId);
        s.setSource(source);
        s.setSnoozeUntil(toDate(LocalDate.now().plusDays(days)));
        return snoozeMapper.upsert(s);
    }

    // ============================ 定时任务 ============================

    /** 每天 01:30 执行：下发到点任务 + 越窗回灌触发异常（在 01:00 focus 重算之后） */
    @Scheduled(cron = "0 30 1 * * ?")
    public void dailyDispatchJob()
    {
        scheduledTick();
    }

    @Override
    @Transactional
    public void scheduledTick()
    {
        Date today = DateUtils.getNowDate();
        // 1. 到点下发
        taskMapper.markDispatched(today, null);
        // 2. 越窗未完成的新签节点 -> 回灌"否"触发异常
        List<CrmDispatchTask> overdue = taskMapper.selectOverdueContractTasks(today);
        for (CrmDispatchTask t : overdue)
        {
            contractMapper.updateGroupTaskFlag(t.getRefKey(), t.getNode(), "否");
            List<CrmDispatchContract> group = contractMapper.selectByTaskName(t.getRefKey(), t.getTaskYear());
            for (CrmDispatchContract c : group)
            {
                contractMapper.updateContractTaskFlagByKey(
                        c.getCustomerName(), c.getProductMode(), c.getContractNo(), t.getNode(), "否");
            }
        }
    }
}
