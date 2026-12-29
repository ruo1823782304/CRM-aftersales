package com.ruoyi.system.service.impl;

import java.text.Collator;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.IsoFields;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.core.domain.entity.SysDept;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.domain.*;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.system.service.ISysDeptService;
import com.ruoyi.system.service.ISysUserService;
import com.ruoyi.system.service.CrmShortGoalService;
import com.ruoyi.system.utils.CrmNamedDataExemption;
import com.ruoyi.system.utils.CrmWorkdayCalendar;
import com.ruoyi.system.utils.CrmWeeklyDataValidator;
import com.ruoyi.system.utils.CrmRoleLevelUtils;
import com.ruoyi.system.utils.CrmDataScopeUtils;

/**
 * 周报汇总Service实现
 */
@Service
public class CrmWeeklyReportServiceImpl implements ICrmWeeklyReportService
{
    @Autowired
    private com.ruoyi.common.core.redis.RedisCache redisCache;

    @Autowired
    private CrmWeeklyUpdateLogMapper updateLogMapper;

    @Autowired
    private CrmWeeklyTrendMapper trendMapper;

    @Autowired
    private ISysDeptService deptService;

    @Autowired
    private ISysUserService userService;

    @Autowired
    private SysUserMapper sysUserMapper;

    @Autowired
    private CrmContractMapper contractMapper;

    @Autowired
    private CrmInvoiceMapper invoiceMapper;

    @Autowired
    private CrmPaymentMapper paymentMapper;

    @Autowired
    private CrmProjectHandoverMapper projectHandoverMapper;

    @Autowired
    private CrmIssueMapper issueMapper;

    @Autowired
    private CrmPatchMapper patchMapper;

    @Autowired
    private CrmCustomerServiceDoneMapper customerServiceDoneMapper;

    @Autowired
    private CrmMojiadiMapper mojiadiMapper;

    @Autowired
    private CrmBusinessPromotionMapper businessPromotionMapper;

    @Autowired
    private com.ruoyi.system.service.CrmMarketResearchService marketResearchService;

    @Autowired
    private CrmBusinessLeadMapper businessLeadMapper;

    @Autowired
    private CrmBidInfoMapper bidInfoMapper;

    @Autowired
    private CrmProjectForecastMapper projectForecastMapper;

    @Autowired
    private CrmWorkdayCalendar workdayCalendar;

    @Autowired
    private CrmShortGoalService shortGoals;

    private static final String[] MODULE_TYPES = {"contract", "invoice", "payment", "issue", "patch", "customer_service", "handover", "mojiadi", "business_promotion", "business_lead", "bid_info", "project_forecast", "market_research"};
    private static final String[] MODULE_NAMES = {"合同新签", "开票管理", "回款管理", "售后问题", "补丁推送", "客户关怀", "结项转售后", "摸家底", "制度升级推广", "线索跟进", "中标信息", "线索动作预测", "市场调研推广"};

    /** 周报"周"的切换时点：每周第一个工作日 20:00（之前仍归上一周，矩阵不变红、数据不清零） */
    private static final LocalTime WEEK_ROLLOVER_TIME = LocalTime.of(20, 0);

    /**
     * 当前"报告周"对应的自然周周一。
     *
     * <p>报告周 N 的有效区间为 [第一个工作日(N) 20:00, 第一个工作日(N+1) 20:00)。
     * 在本自然周第一个工作日 20:00 之前，仍算作上一报告周（提交矩阵保持上周状态，
     * 便于在切换前完成汇总快照）；到点后翻入本周 → 矩阵变红、计数清零。</p>
     */
    private LocalDate reportingWeekMonday()
    {
        LocalDateTime now = LocalDateTime.now(java.time.ZoneId.of("Asia/Shanghai"));
        LocalDate isoMonday = now.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate firstWorkday = workdayCalendar.firstWorkdayOfWeek(isoMonday);
        LocalDateTime rollover = LocalDateTime.of(firstWorkday, WEEK_ROLLOVER_TIME);
        // 尚未到本周切换时点 → 归属上一自然周
        return now.isBefore(rollover) ? isoMonday.minusWeeks(1) : isoMonday;
    }

    @Override
    public String getCurrentWeekKey()
    {
        LocalDate ref = reportingWeekMonday();
        int weekNum = ref.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
        int year = ref.get(IsoFields.WEEK_BASED_YEAR);
        return String.format("%d-W%02d", year, weekNum);
    }

    @Override
    public void recordUpdate(Long userId, String userName, String moduleType, int recordCount)
    {
        String weekKey = getCurrentWeekKey();
        CrmWeeklyUpdateLog existing = updateLogMapper.selectByUserModuleWeek(userId, moduleType, weekKey);
        if (existing != null)
        {
            existing.setRecordCount(existing.getRecordCount() + recordCount);
            existing.setHasChange(1);
            // 提交后又修改数据 → 自动回退为未提交，需重新点提交
            existing.setSubmitted(0);
            existing.setSubmitTime(null);
            updateLogMapper.updateCrmWeeklyUpdateLog(existing);
        }
        else
        {
            CrmWeeklyUpdateLog log = new CrmWeeklyUpdateLog();
            log.setUserId(userId);
            log.setUserName(userName);
            log.setModuleType(moduleType);
            log.setWeekKey(weekKey);
            log.setRecordCount(recordCount);
            log.setHasChange(1);
            log.setSubmitted(0);
            updateLogMapper.insertCrmWeeklyUpdateLog(log);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void submitWeek(Long userId, String userName, String moduleType)
    {
        Map<String, Object> result = submitWeek(userId, userName, moduleType, null);
        if (Boolean.TRUE.equals(result.get("needsConfirmation"))) throw new ServiceException(result.get("message").toString());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> submitWeek(Long userId, String userName, String moduleType, String confirmationToken)
    {
        if ("short_goal".equals(moduleType)) return shortGoals.submit(null, null);
        if (!Arrays.asList(MODULE_TYPES).contains(moduleType)) throw new ServiceException("请选择有效的周报模块");
        String weekKey = getCurrentWeekKey();
        List<SysUser> submitters = new ArrayList<>();
        SysUser current = new SysUser();
        current.setUserId(userId);
        current.setNickName(userName);
        submitters.add(current);
        submitters.addAll(CrmNamedDataExemption.currentDelegatedSubmitUsers(moduleType));

        submitters.sort(Comparator.comparing(SysUser::getUserId));
        Map<Long, List<?>> submissionRecords = new LinkedHashMap<>();
        Map<Long, CrmWeeklyUpdateLog> promotionLogs = new LinkedHashMap<>();
        for (SysUser submitter : submitters)
        {
            if (Set.of("business_promotion", "market_research").contains(moduleType))
            {
                CrmWeeklyUpdateLog key = new CrmWeeklyUpdateLog();
                key.setUserId(submitter.getUserId()); key.setUserName(submitter.getNickName());
                key.setModuleType(moduleType); key.setWeekKey(weekKey);
                updateLogMapper.ensureSubmissionLog(key);
                promotionLogs.put(submitter.getUserId(), updateLogMapper.selectSubmissionForUpdate(key));
            }
            List<?> records = getSubmissionRecords(submitter.getUserId(), submitter.getNickName(), moduleType);
            submissionRecords.put(submitter.getUserId(), records);
            List<String> validationErrors = "market_research".equals(moduleType) ? marketResearchService.weeklyErrors(submitter.getUserId()) : CrmWeeklyDataValidator.validate(moduleType, records);
            if (!validationErrors.isEmpty())
            {
                String prefix = Objects.equals(submitter.getUserId(), userId)
                        ? "" : submitter.getNickName() + "：";
                throw new ServiceException(prefix + CrmWeeklyDataValidator.formatMessage(validationErrors));
            }
        }

        if ("business_promotion".equals(moduleType))
        {
            List<Map<String, Object>> reminders = new ArrayList<>();
            Map<Long, String> snapshots = new LinkedHashMap<>();
            for (SysUser submitter : submitters)
            {
                List<CrmBusinessPromotion> rows = submissionRecords.get(submitter.getUserId()).stream()
                    .map(CrmBusinessPromotion.class::cast).toList();
                CrmWeeklyUpdateLog previous = updateLogMapper.selectByUserModuleWeek(submitter.getUserId(), moduleType,
                    com.ruoyi.system.utils.CrmPromotionWeeklySubmission.previousWeek(weekKey));
                reminders.addAll(com.ruoyi.system.utils.CrmPromotionWeeklySubmission.reminders(rows,
                    previous == null ? null : previous.getPromotionSnapshot()));
                snapshots.put(submitter.getUserId(), com.ruoyi.system.utils.CrmPromotionWeeklySubmission.snapshot(rows));
            }
            String binding = com.alibaba.fastjson2.JSON.toJSONString(Arrays.asList(userId, moduleType, weekKey, submissionRecords, snapshots, reminders));
            if (!reminders.isEmpty() && (confirmationToken == null || !confirmationToken.matches("[a-f0-9-]{36}")
                || !binding.equals(redisCache.getCacheObject("crm:promotion:confirm:" + confirmationToken))))
            {
                String token = UUID.randomUUID().toString();
                // Redis 独立保存，首次提醒不保存成功快照；数据库事务回滚也不会误发成功凭据。
                redisCache.setCacheObject("crm:promotion:confirm:" + token, binding, 1, java.util.concurrent.TimeUnit.HOURS);
                return Map.of("submitted", false, "needsConfirmation", true, "reminders", reminders,
                    "confirmationToken", token, "message", reminders.stream().anyMatch(row -> row.containsKey("message"))
                        ? "本周数据存在需核对的提醒，请确认后提交" : "进度很久没更新了，请确认跟进情况");
            }
            for (Map.Entry<Long, CrmWeeklyUpdateLog> entry : promotionLogs.entrySet())
            {
                entry.getValue().setPromotionSnapshot(snapshots.get(entry.getKey()));
                updateLogMapper.savePromotionSubmission(entry.getValue());
            }
        }
        else for (SysUser submitter : submitters)
        {
            markWeekSubmitted(submitter.getUserId(), submitter.getNickName(), moduleType, weekKey);
            if ("customer_service".equals(moduleType))
                updateLogMapper.saveCustomerServiceSubmission(submitter.getUserId(),
                    customerServiceSnapshot(submissionRecords.get(submitter.getUserId())));
        }
        return Map.of("submitted", true, "needsConfirmation", false);
    }

    /** 每人每日保留最后一次成功提交；日期过期清理和后续修改不改写历史计划。 */
    static String customerServiceSnapshot(List<?> records)
    {
        java.text.SimpleDateFormat format = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        format.setTimeZone(java.util.TimeZone.getTimeZone("Asia/Shanghai"));
        List<Map<String, Object>> snapshot = new ArrayList<>();
        for (Object record : records)
        {
            CrmCustomerServiceDone row = (CrmCustomerServiceDone) record;
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("id", row.getId());
            values.put("responsible", row.getResponsible());
            values.put("responsibleUserId", row.getResponsibleUserId());
            values.put("customerName", row.getCustomerName());
            values.put("serviceType", row.getServiceType());
            values.put("planYear", row.getPlanYear());
            values.put("focus", row.getFocus());
            values.put("status", row.getTaskStatus());
            values.put("expectedCompletionTime", row.getExpectedCompletionTime() == null ? null : format.format(row.getExpectedCompletionTime()));
            values.put("deadlineDate", row.getDeadlineDate() == null ? null : format.format(row.getDeadlineDate()));
            values.put("completionTime", row.getCompletionTime() == null ? null : format.format(row.getCompletionTime()));
            snapshot.add(values);
        }
        return com.alibaba.fastjson2.JSON.toJSONString(snapshot);
    }

    private void markWeekSubmitted(Long userId, String userName, String moduleType, String weekKey)
    {
        CrmWeeklyUpdateLog existing = updateLogMapper.selectByUserModuleWeek(userId, moduleType, weekKey);
        if (existing != null)
        {
            existing.setSubmitted(1);
            existing.setSubmitTime(new Date());
            updateLogMapper.updateCrmWeeklyUpdateLog(existing);
        }
        else
        {
            // 本周未改过任何数据也允许提交（确认"本周无变化"）
            CrmWeeklyUpdateLog log = new CrmWeeklyUpdateLog();
            log.setUserId(userId);
            log.setUserName(userName);
            log.setModuleType(moduleType);
            log.setWeekKey(weekKey);
            log.setRecordCount(0);
            log.setHasChange(0);
            log.setSubmitted(1);
            log.setSubmitTime(new Date());
            updateLogMapper.insertCrmWeeklyUpdateLog(log);
        }
    }

    /** 查询当前提交人负责的模块全部记录；兼容仅保存责任人姓名的历史数据。 */
    private List<?> getSubmissionRecords(Long userId, String userName, String moduleType)
    {
        List<Long> userIds = Collections.singletonList(userId);
        List<String> userNames = Collections.singletonList(userName);
        switch (moduleType)
        {
            case "contract":
            {
                CrmContract query = new CrmContract();
                // 非空 forecastStatus 可绕过列表默认隐藏“已完成”，但“应完成”本身不附加过滤条件。
                query.setForecastStatus("应完成");
                setSubmissionScope(query, userIds, userNames);
                return contractMapper.selectCrmContractList(query);
            }
            case "invoice":
            {
                CrmInvoice query = new CrmInvoice();
                setSubmissionScope(query, userIds, userNames);
                return invoiceMapper.selectCrmInvoiceList(query);
            }
            case "payment":
            {
                CrmPayment query = new CrmPayment();
                setSubmissionScope(query, userIds, userNames);
                return paymentMapper.selectCrmPaymentList(query);
            }
            case "issue":
            {
                CrmIssue query = new CrmIssue();
                setSubmissionScope(query, userIds, userNames);
                return issueMapper.selectIssueList(query);
            }
            case "patch":
            {
                CrmPatch query = new CrmPatch();
                setSubmissionScope(query, userIds, userNames);
                return patchMapper.selectCrmPatchList(query);
            }
            case "customer_service":
            {
                CrmCustomerServiceDone query = new CrmCustomerServiceDone();
                query.getParams().put("submissionLock", true);
                setSubmissionScope(query, userIds, userNames);
                return customerServiceDoneMapper.selectList(query);
            }
            case "handover":
            {
                CrmProjectHandover query = new CrmProjectHandover();
                setSubmissionScope(query, userIds, userNames);
                return projectHandoverMapper.selectList(query);
            }
            case "mojiadi":
            {
                CrmMojiadi query = new CrmMojiadi();
                setSubmissionScope(query, userIds, userNames);
                return mojiadiMapper.selectList(query);
            }
            case "business_promotion":
            {
                CrmBusinessPromotion query = new CrmBusinessPromotion();
                query.getParams().put("submissionLock", true);
                setSubmissionScope(query, userIds, userNames);
                return businessPromotionMapper.selectList(query);
            }
            case "business_lead":
            {
                CrmBusinessLead query = new CrmBusinessLead();
                setSubmissionScope(query, userIds, userNames);
                return businessLeadMapper.selectList(query);
            }
            case "bid_info":
            {
                CrmBidInfo query = new CrmBidInfo();
                setSubmissionScope(query, userIds, userNames);
                return bidInfoMapper.selectList(query);
            }
            case "project_forecast":
                return projectForecastMapper.selectList(new CrmProjectForecast(), userIds);
            default:
                return Collections.emptyList();
        }
    }

    private void setSubmissionScope(com.ruoyi.common.core.domain.BaseEntity query,
                                    List<Long> userIds, List<String> userNames)
    {
        query.getParams().put("responsibleUserIdScope", userIds);
        query.getParams().put("responsibleScope", userNames);
    }

    @Override
    public boolean isWeekSubmitted(Long userId, String moduleType)
    {
        if ("short_goal".equals(moduleType)) return shortGoals.isSubmitted(userId, CrmShortGoalService.currentWeekKey());
        CrmWeeklyUpdateLog log = updateLogMapper.selectByUserModuleWeek(userId, moduleType, getCurrentWeekKey());
        return log != null && Integer.valueOf(1).equals(log.getSubmitted());
    }

    @Override
    public List<Map<String, Object>> getMatrix(String weekKey, Long deptId)
    {
        if (StringUtils.isEmpty(weekKey))
        {
            weekKey = getCurrentWeekKey();
        }

        // 本周已"显式提交"的日志：userId -> (已提交 moduleType 集合)
        List<CrmWeeklyUpdateLog> logs = new ArrayList<>(updateLogMapper.selectByWeekKey(weekKey));
        // 当前监控中的短目标独立按自然周切换；查询历史报告周时仍使用所选周。
        String goalWeek = weekKey.equals(getCurrentWeekKey()) ? CrmShortGoalService.currentWeekKey() : weekKey;
        if (!goalWeek.equals(weekKey))
        {
            logs.removeIf(log -> "short_goal".equals(log.getModuleType()));
            updateLogMapper.selectByWeekKey(goalWeek).stream().filter(log -> "short_goal".equals(log.getModuleType())).forEach(logs::add);
        }
        Map<Long, Set<String>> submittedByUser = new HashMap<>();
        for (CrmWeeklyUpdateLog log : logs)
        {
            if (log.getUserId() == null) continue;
            // 二态：仅 submitted=1 才算"已提交"（绿）；改过但未点提交不算
            if (log.getSubmitted() == null || log.getSubmitted() != 1) continue;
            submittedByUser
                .computeIfAbsent(log.getUserId(), k -> new HashSet<>())
                .add(log.getModuleType());
        }

        // admin 监测全部有效账号；其他人员监测本部门及子部门，停用账号不再监测周报。
        List<SysUser> subordinates = getMonitoredUsers(deptId);
        sortMatrixUsers(subordinates, getMatrixRoleRanks(), getDeptMap());

        List<Map<String, Object>> result = new ArrayList<>();
        for (SysUser user : subordinates)
        {
            Set<String> submitted = submittedByUser.getOrDefault(user.getUserId(), Collections.emptySet());

            Map<String, String> modules = new LinkedHashMap<>();
            int greenCount = 0;
            for (int i = 0; i < MODULE_TYPES.length; i++)
            {
                boolean done = submitted.contains(MODULE_TYPES[i]);
                modules.put(MODULE_NAMES[i], done ? "submitted_changed" : "not_submitted");
                if (done) greenCount++;
            }

            boolean goalsDone = submitted.contains("short_goal");
            modules.put("短目标", goalsDone ? "submitted_changed" : "not_submitted");
            if (goalsDone) greenCount++;

            String status;
            if (greenCount == MODULE_TYPES.length + 1) status = "已提交";
            else if (greenCount > 0) status = "部分提交";
            else status = "未提交";

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", user.getNickName());
            row.put("modules", modules);
            row.put("status", status);
            result.add(row);
        }
        return result;
    }

    /**
     * 周报人员顺序：管理员 -> 总监 -> 部门经理 -> 各组组长 -> 各组成员。
     * 组长和成员先按组部门的显示顺序，再按上级部门显示顺序；同组姓名按中文拼音排序。
     */
    static void sortMatrixUsers(List<SysUser> users, Map<Long, Integer> roleRanks,
                                Map<Long, SysDept> deptMap)
    {
        if (users == null || users.size() < 2) return;
        Collator pinyin = Collator.getInstance(Locale.CHINA);
        pinyin.setStrength(Collator.PRIMARY);
        users.sort((left, right) -> {
            int leftRank = roleRanks.getOrDefault(left.getUserId(), 5);
            int rightRank = roleRanks.getOrDefault(right.getUserId(), 5);
            int compared = Integer.compare(leftRank, rightRank);
            if (compared != 0) return compared;

            compared = Integer.compare(matrixDeptOrder(left, leftRank, deptMap, false),
                                       matrixDeptOrder(right, rightRank, deptMap, false));
            if (compared != 0) return compared;

            compared = Integer.compare(matrixDeptOrder(left, leftRank, deptMap, true),
                                       matrixDeptOrder(right, rightRank, deptMap, true));
            if (compared != 0) return compared;

            compared = pinyin.compare(StringUtils.defaultString(left.getNickName()),
                                      StringUtils.defaultString(right.getNickName()));
            if (compared != 0) return compared;
            return Comparator.nullsLast(Long::compareTo).compare(left.getUserId(), right.getUserId());
        });
    }

    private static int matrixDeptOrder(SysUser user, int roleRank, Map<Long, SysDept> deptMap,
                                       boolean parentOrder)
    {
        // admin/总监不按部门排序；经理按所在部门；组长和成员按组部门及其上级部门排序。
        if (roleRank < 2 || user.getDeptId() == null) return 0;
        SysDept dept = deptMap.get(user.getDeptId());
        if (dept == null) return Integer.MAX_VALUE;
        if (!parentOrder) return dept.getOrderNum() == null ? Integer.MAX_VALUE : dept.getOrderNum();
        if (roleRank == 2) return 0;
        SysDept parent = deptMap.get(dept.getParentId());
        return parent == null || parent.getOrderNum() == null ? Integer.MAX_VALUE : parent.getOrderNum();
    }

    private Map<Long, Integer> getMatrixRoleRanks()
    {
        Map<Long, Integer> ranks = new HashMap<>();
        putRoleRank(ranks, 0, "admin", "sysadmin");
        putRoleRank(ranks, 1, "director");
        putRoleRank(ranks, 2, "manager");
        putRoleRank(ranks, 3, "team_lead");
        putRoleRank(ranks, 4, "staff");
        return ranks;
    }

    private void putRoleRank(Map<Long, Integer> ranks, int rank, String... roleKeys)
    {
        for (Long userId : sysUserMapper.selectActiveUserIdsByRoleKeys(Arrays.asList(roleKeys)))
        {
            if (userId != null) ranks.merge(userId, rank, Math::min);
        }
    }

    private Map<Long, SysDept> getDeptMap()
    {
        Map<Long, SysDept> result = new HashMap<>();
        for (SysDept dept : deptService.selectDeptList(new SysDept()))
        {
            if (dept.getDeptId() != null) result.put(dept.getDeptId(), dept);
        }
        return result;
    }

    @Override
    public List<Map<String, Object>> getModuleSummary(String weekKey, Long deptId)
    {
        // 与 getMatrix 口径一致：空字符串/ null 都回退到当前周，避免提交人数恒为 0
        if (StringUtils.isEmpty(weekKey))
        {
            weekKey = getCurrentWeekKey();
        }
        // 报告周的本周一和下周一（切换时点为第一个工作日 20:00，与提交矩阵口径一致）
        LocalDate weekStart = reportingWeekMonday();
        LocalDate weekEnd = weekStart.plusDays(7);
        String wsStr = weekStart.toString() + " 00:00:00";
        String weStr = weekEnd.toString() + " 00:00:00";

        List<Map<String, Object>> result = new ArrayList<>();
        int[][] counts = new int[MODULE_TYPES.length][3]; // [total, new, changed]

        if (!CrmRoleLevelUtils.isLeader())
        {
            SysUser user = CrmRoleLevelUtils.getCurrentResolvedUser();
            if (user != null && CrmDataScopeUtils.getBusinessUnitUserIds(user).contains(user.getUserId()))
            {
                String legacyName = com.ruoyi.system.utils.CrmResponsibleUserUtils.resolveUserIds(
                    sysUserMapper.selectAllRetainedUserBriefs(), user.getNickName()).equals(List.of(user.getUserId())) ? user.getNickName().trim() : "";
                for (Map<String, Object> row : trendMapper.selectPersonalSummary(user.getUserId(), legacyName, wsStr, weStr))
                {
                    int index = Arrays.asList(MODULE_TYPES).indexOf(row.get("moduleType"));
                    if (index < 0) continue;
                    counts[index][0] = ((Number) row.get("stock")).intValue();
                    counts[index][1] = ((Number) row.get("added")).intValue();
                    counts[index][2] = ((Number) row.get("changed")).intValue();
                }
            }
        }
        else
        {
            counts[0][0] = trendMapper.countContractTotal();
            counts[0][1] = trendMapper.countContractNewByWeek(wsStr, weStr);
            counts[0][2] = trendMapper.countContractChangedByWeek(wsStr, weStr);

            counts[1][0] = trendMapper.countInvoiceTotal();
            counts[1][1] = trendMapper.countInvoiceNewByWeek(wsStr, weStr);
            counts[1][2] = trendMapper.countInvoiceChangedByWeek(wsStr, weStr);

            counts[2][0] = trendMapper.countPaymentTotal();
            counts[2][1] = trendMapper.countPaymentNewByWeek(wsStr, weStr);
            counts[2][2] = trendMapper.countPaymentChangedByWeek(wsStr, weStr);

            counts[3][0] = trendMapper.countIssueTotal();
            counts[3][1] = trendMapper.countIssueNewByWeek(wsStr, weStr);
            counts[3][2] = trendMapper.countIssueChangedByWeek(wsStr, weStr);

            counts[4][0] = trendMapper.countPatchTotal();
            counts[4][1] = trendMapper.countPatchNewByWeek(wsStr, weStr);
            counts[4][2] = trendMapper.countPatchChangedByWeek(wsStr, weStr);

            counts[5][0] = trendMapper.countCustomerServiceTotal();
            counts[5][1] = trendMapper.countCustomerServiceNewByWeek(wsStr, weStr);
            counts[5][2] = trendMapper.countCustomerServiceChangedByWeek(wsStr, weStr);

            counts[6][0] = trendMapper.countHandoverTotal();
            counts[6][1] = trendMapper.countHandoverNewByWeek(wsStr, weStr);
            counts[6][2] = trendMapper.countHandoverChangedByWeek(wsStr, weStr);

            // 摸家底：仅统计「本周新增」，计入增量(changed)列
            counts[7][0] = trendMapper.countMojiadiTotal();
            counts[7][1] = 0;
            counts[7][2] = trendMapper.countMojiadiThisWeekAdjust();

            counts[8][0] = trendMapper.countBusinessPromotionTotal();
            counts[8][1] = trendMapper.countBusinessPromotionNewByWeek(wsStr, weStr);
            counts[8][2] = trendMapper.countBusinessPromotionChangedByWeek(wsStr, weStr);

            counts[9][0] = trendMapper.countBusinessLeadTotal();
            counts[9][1] = trendMapper.countBusinessLeadNewByWeek(wsStr, weStr);
            counts[9][2] = trendMapper.countBusinessLeadChangedByWeek(wsStr, weStr);

            counts[10][0] = bidInfoMapper.countTotal();
            counts[10][1] = bidInfoMapper.countCreatedBetween(wsStr, weStr);
            counts[10][2] = bidInfoMapper.countChangedBetween(wsStr, weStr);

            counts[11][0] = trendMapper.countProjectForecastTotal();
            counts[11][1] = trendMapper.countProjectForecastNewByWeek(wsStr, weStr);
            counts[11][2] = trendMapper.countProjectForecastChangedByWeek(wsStr, weStr);
        }

        // 新模块复用相同的部门/人员读取边界，历史周不重算提交记录。
        if (CrmRoleLevelUtils.isLeader()) {
            java.util.Date ws = java.sql.Timestamp.valueOf(wsStr), we = java.sql.Timestamp.valueOf(weStr);
            var research = marketResearchService.tasks(false);
            var records = new java.util.ArrayList<com.ruoyi.system.domain.CrmMarketResearch.Record>();
            for (var task : research) records.addAll(marketResearchService.rows(task.id, Map.of()));
            counts[12][0] = records.size();
            counts[12][1] = (int) records.stream().filter(row -> row.createTime != null && !row.createTime.before(ws) && row.createTime.before(we)).count();
            counts[12][2] = (int) records.stream().filter(row -> row.updateTime != null && !row.updateTime.equals(row.createTime) && !row.updateTime.before(ws) && row.updateTime.before(we)).count();
        }

        // 提交人数与矩阵使用相同的监测人员范围。
        Set<Long> subIds = getMonitoredUsers(deptId).stream()
            .map(SysUser::getUserId)
            .collect(Collectors.toSet());
        int totalPeople = subIds.size();

        List<CrmWeeklyUpdateLog> thisWeekLogs = updateLogMapper.selectByWeekKey(weekKey);

        for (int i = 0; i < MODULE_TYPES.length; i++)
        {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("module", MODULE_NAMES[i]);
            item.put("moduleType", MODULE_TYPES[i]);
            item.put("stock", counts[i][0]);
            item.put("increment", counts[i][1] + counts[i][2]);
            item.put("added", counts[i][1]);
            item.put("changed", counts[i][2]);

            // 本模块本周已"显式提交"的下属人数（去重）
            final int idx = i;
            long submittedCount = thisWeekLogs.stream()
                .filter(l -> MODULE_TYPES[idx].equals(l.getModuleType()) && subIds.contains(l.getUserId())
                    && l.getSubmitted() != null && l.getSubmitted() == 1)
                .map(CrmWeeklyUpdateLog::getUserId)
                .distinct()
                .count();
            item.put("submittedCount", submittedCount);
            item.put("totalCount", totalPeople);

            result.add(item);
        }
        return result;
    }

    @Override
    public List<CrmWeeklyTrend> getTrend(int weeks)
    {
        // 现有历史快照只有全局汇总，没有个人维度，不能作为员工趋势返回。
        if (!CrmRoleLevelUtils.isLeader()) return Collections.emptyList();
        LocalDate now = LocalDate.now();
        LocalDate start = now.minusWeeks(weeks);
        String startWeek = String.format("%d-W%02d",
            start.get(IsoFields.WEEK_BASED_YEAR),
            start.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR));
        String endWeek = getCurrentWeekKey();
        return trendMapper.selectTrendList(startWeek, endWeek);
    }

    @Scheduled(cron = "0 30 17 ? * FRI", zone = "Asia/Shanghai")
    public void snapshotTrend()
    {
        String weekKey = getCurrentWeekKey();
        LocalDate weekStart = reportingWeekMonday();
        LocalDate weekEnd = weekStart.plusDays(7);
        String wsStr = weekStart.toString() + " 00:00:00";
        String weStr = weekEnd.toString() + " 00:00:00";

        int[][] counts = {
            {trendMapper.countContractTotal(), trendMapper.countContractNewByWeek(wsStr, weStr), trendMapper.countContractChangedByWeek(wsStr, weStr)},
            {trendMapper.countInvoiceTotal(), trendMapper.countInvoiceNewByWeek(wsStr, weStr), trendMapper.countInvoiceChangedByWeek(wsStr, weStr)},
            {trendMapper.countPaymentTotal(), trendMapper.countPaymentNewByWeek(wsStr, weStr), trendMapper.countPaymentChangedByWeek(wsStr, weStr)},
            {trendMapper.countIssueTotal(), trendMapper.countIssueNewByWeek(wsStr, weStr), trendMapper.countIssueChangedByWeek(wsStr, weStr)},
            {trendMapper.countPatchTotal(), trendMapper.countPatchNewByWeek(wsStr, weStr), trendMapper.countPatchChangedByWeek(wsStr, weStr)},
            {trendMapper.countCustomerServiceTotal(), trendMapper.countCustomerServiceNewByWeek(wsStr, weStr), trendMapper.countCustomerServiceChangedByWeek(wsStr, weStr)},
            {trendMapper.countHandoverTotal(), trendMapper.countHandoverNewByWeek(wsStr, weStr), trendMapper.countHandoverChangedByWeek(wsStr, weStr)},
            {trendMapper.countMojiadiTotal(), 0, trendMapper.countMojiadiThisWeekAdjust()},
            {trendMapper.countBusinessPromotionTotal(), trendMapper.countBusinessPromotionNewByWeek(wsStr, weStr), trendMapper.countBusinessPromotionChangedByWeek(wsStr, weStr)},
            {trendMapper.countBusinessLeadTotal(), trendMapper.countBusinessLeadNewByWeek(wsStr, weStr), trendMapper.countBusinessLeadChangedByWeek(wsStr, weStr)},
            {bidInfoMapper.countTotal(), bidInfoMapper.countCreatedBetween(wsStr, weStr), bidInfoMapper.countChangedBetween(wsStr, weStr)},
            {trendMapper.countProjectForecastTotal(), trendMapper.countProjectForecastNewByWeek(wsStr, weStr), trendMapper.countProjectForecastChangedByWeek(wsStr, weStr)},
        };

        for (int i = 0; i < MODULE_TYPES.length; i++)
        {
            CrmWeeklyTrend existing = trendMapper.selectByWeekAndModule(weekKey, MODULE_TYPES[i]);
            if (existing != null)
            {
                existing.setTotalCount(counts[i][0]);
                existing.setNewCount(counts[i][1]);
                existing.setChangedCount(counts[i][2]);
                trendMapper.updateCrmWeeklyTrend(existing);
            }
            else
            {
                CrmWeeklyTrend trend = new CrmWeeklyTrend();
                trend.setWeekKey(weekKey);
                trend.setModuleType(MODULE_TYPES[i]);
                trend.setTotalCount(counts[i][0]);
                trend.setNewCount(counts[i][1]);
                trend.setChangedCount(counts[i][2]);
                trendMapper.insertCrmWeeklyTrend(trend);
            }
        }
    }

    private List<SysUser> getSubordinateUsers(Long deptId)
    {
        List<SysUser> result = new ArrayList<>();
        if (deptId == null)
        {
            SysUser userQuery = new SysUser();
            return userService.selectUserList(userQuery);
        }

        // 获取本部门及子部门
        SysDept deptQuery = new SysDept();
        List<SysDept> allDepts = deptService.selectDeptList(deptQuery);

        // 找出本部门和所有子部门的ID
        Set<Long> deptIds = new HashSet<>();
        deptIds.add(deptId);
        for (SysDept dept : allDepts)
        {
            // 按逗号拆分精确匹配祖先ID，避免 contains 误匹配（如 deptId=10 命中 "100"）
            if (dept.getAncestors() != null
                && Arrays.asList(dept.getAncestors().split(",")).contains(String.valueOf(deptId)))
            {
                deptIds.add(dept.getDeptId());
            }
        }

        // 获取这些部门下的用户
        SysUser userQuery = new SysUser();
        List<SysUser> allUsers = userService.selectUserList(userQuery);
        for (SysUser user : allUsers)
        {
            if (user.getDeptId() != null && deptIds.contains(user.getDeptId()))
            {
                result.add(user);
            }
        }
        return result;
    }

    /** 周报只监测有效账号；停用账号不会显示，也不计入应提交人数。 */
    private List<SysUser> getMonitoredUsers(Long deptId)
    {
        if (!CrmRoleLevelUtils.isLeader())
        {
            SysUser user = CrmRoleLevelUtils.getCurrentResolvedUser();
            return user != null && "0".equals(user.getStatus()) && "0".equals(user.getDelFlag())
                && CrmDataScopeUtils.getBusinessUnitUserIds(user).contains(user.getUserId())
                ? new ArrayList<>(List.of(user)) : new ArrayList<>();
        }
        Long monitoredDeptId = SecurityUtils.isAdmin(SecurityUtils.getUserId()) ? null : deptId;
        return filterMonitoredUsers(getSubordinateUsers(monitoredDeptId));
    }

    static List<SysUser> filterMonitoredUsers(List<SysUser> users)
    {
        if (users == null || users.isEmpty()) return new ArrayList<>();
        return users.stream()
            .filter(user -> user != null && "0".equals(user.getStatus()))
            .collect(Collectors.toList());
    }

}
