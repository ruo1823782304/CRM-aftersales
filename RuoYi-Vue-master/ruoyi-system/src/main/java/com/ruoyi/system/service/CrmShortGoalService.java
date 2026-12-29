package com.ruoyi.system.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.system.utils.CrmRoleLevelUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Date;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.IsoFields;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/** 个人周目标快照。JSON 仅作内部存储，HTTP 返回普通集合和记录类型。 */
@Service
public class CrmShortGoalService
{
    public record Goal(String content, String startDate, String endDate,
                       Boolean completed, Boolean delayed, Boolean submittable, String delayKey, Boolean continued)
    {
        public Goal(String content, String startDate, String endDate, Boolean completed, Boolean delayed, Boolean submittable)
        { this(content, startDate, endDate, completed, delayed, submittable, null, false); }
        public Goal(String content, String startDate, String endDate, Boolean completed, Boolean delayed, Boolean submittable, String delayKey)
        { this(content, startDate, endDate, completed, delayed, submittable, delayKey, false); }
    }
    public record SaveRequest(String weekStart, Long revision, List<Goal> current, List<Goal> next) {}
    public record Week(String start, String end, String label) {}
    public record HistoryWeek(Week week, List<Goal> goals) {}
    private record Snapshot(LocalDate start, long revision, List<Goal> current, List<Goal> next) {}

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final Logger LOG = LoggerFactory.getLogger(CrmShortGoalService.class);
    private final JdbcTemplate jdbc;
    private final SysUserMapper users;
    private final TransactionTemplate transactions;
    private final ObjectMapper json = new ObjectMapper();

    public CrmShortGoalService(DataSource source, SysUserMapper users, PlatformTransactionManager manager)
    {
        this.jdbc = new JdbcTemplate(source);
        this.users = users;
        this.transactions = new TransactionTemplate(manager);
    }

    public static LocalDate monday(LocalDate date)
    { return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)); }

    public static String weekKey(LocalDate start)
    { return String.format(Locale.ROOT, "%d-W%02d", start.get(IsoFields.WEEK_BASED_YEAR), start.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)); }

    public static String currentWeekKey()
    { return weekKey(LocalDate.now(ZONE)); }

    public static Week week(LocalDate start)
    {
        LocalDate thursday = start.plusDays(3);
        LocalDate first = thursday.withDayOfMonth(1)
            .with(TemporalAdjusters.nextOrSame(DayOfWeek.THURSDAY)).minusDays(3);
        long number = ChronoUnit.WEEKS.between(first, start) + 1;
        return new Week(start.toString(), start.plusDays(6).toString(),
            thursday.getYear() + "年" + thursday.getMonthValue() + "月第" + number + "周");
    }

    public Map<String, Object> options(Integer year)
    {
        SysUser viewer = viewer();
        LocalDate current = monday(LocalDate.now(ZONE));
        int selected = year == null ? current.plusDays(3).getYear() : year;
        if (selected < 1900 || selected > 9998) throw new ServiceException("请选择有效年份");
        List<Week> weeks = new ArrayList<>();
        for (LocalDate start = monday(LocalDate.of(selected, 1, 1));
             !start.isAfter(LocalDate.of(selected, 12, 31)); start = start.plusWeeks(1))
        {
            if (start.plusDays(3).getYear() == selected) weeks.add(week(start));
        }
        Set<Long> readable = readable(viewer);
        List<Map<String, Object>> owners = readable == null ? users.selectAllRetainedUserBriefs()
            : users.selectUserBriefsByUserIds(new ArrayList<>(readable));
        return Map.of("currentWeekStart", current.toString(), "currentUserId", viewer.getUserId(),
            "weeks", weeks, "owners", owners);
    }

    public Map<String, Object> read(String weekStart, Long ownerId)
    {
        SysUser viewer = viewer();
        long owner = ownerId == null ? viewer.getUserId() : ownerId;
        Set<Long> readable = readable(viewer);
        if (readable != null && !readable.contains(owner)) throw new ServiceException("无权查看该人员的目标");
        LocalDate selected = parseMonday(weekStart);
        return transactions.execute(status -> {
            lockOwner(owner);
            LocalDate current = monday(LocalDate.now(ZONE));
            ensureWeek(owner, current);
            Snapshot snapshot = load(owner, selected);
            return response(snapshot == null ? new Snapshot(selected, 0, List.of(), List.of()) : snapshot,
                current, owner == viewer.getUserId() && selected.equals(current), owner);
        });
    }

    public Map<String, Object> save(SaveRequest request)
    {
        long owner = viewer().getUserId();
        return transactions.execute(status -> {
            lockOwner(owner);
            return saveWeek(owner, request, monday(LocalDate.now(ZONE)));
        });
    }

    public List<HistoryWeek> history(Long ownerId)
    {
        SysUser viewer = viewer();
        long owner = ownerId == null ? viewer.getUserId() : ownerId;
        Set<Long> readable = readable(viewer);
        if (readable != null && !readable.contains(owner)) throw new ServiceException("无权查看该人员的目标");
        return transactions.execute(status -> {
            lockOwner(owner);
            LocalDate current = monday(LocalDate.now(ZONE));
            ensureWeek(owner, current);
            return jdbc.query("select week_start,current_goals,next_goals from crm_short_goal_week"
                + " where owner_id=? and week_start<? order by week_start desc", (rs, n) -> {
                    LocalDate start = rs.getDate(1).toLocalDate();
                    List<Goal> goals = new ArrayList<>(decode(rs.getString(2)));
                    goals.addAll(decode(rs.getString(3)));
                    goals.sort(Comparator.comparing((Goal goal) -> goal.startDate() == null ? start.toString() : goal.startDate()).reversed());
                    return new HistoryWeek(week(start), goals);
                }, owner, Date.valueOf(current)).stream().filter(row -> !row.goals().isEmpty()).toList();
        });
    }

    // 包内入口供临时表自检使用；所有生产调用均持有账号行锁并处于事务中。
    Map<String, Object> saveWeek(long owner, SaveRequest request, LocalDate current)
    {
        if (request == null) throw new ServiceException("请填写目标后保存");
        LocalDate selected = parseMonday(request.weekStart());
        if (!selected.equals(current)) throw new ServiceException("周次已变化或当前为历史周，请先复制保留输入内容，再重新查询本周");
        if (request.revision() == null || request.revision() < 0) throw new ServiceException("目标版本缺失，请重新查询");
        List<Goal> goals = validate(request.current(), false);
        List<Goal> next = validate(request.next(), true);
        validateCarry(goals, current);
        ensureWeek(owner, current);
        int changed = jdbc.update("update crm_short_goal_week set current_goals=?,next_goals=?,revision=revision+1,"
            + "update_time=now() where owner_id=? and week_start=? and revision=?",
            encode(goals), encode(next), owner, Date.valueOf(current), request.revision());
        if (changed != 1) throw new ServiceException("目标已在其他页面更新，请保留当前内容后重新查询，避免覆盖");
        // 与其它业务模块保持一致：提交后保存修改，必须重新提交。和目标保存处于同一事务。
        jdbc.update("update crm_weekly_update_log set submitted=0,submit_time=null,record_count=?,has_change=1,update_time=now()"
            + " where user_id=? and module_type='short_goal' and week_key=?", goals.size()+next.size(), owner, weekKey(current));
        return response(load(owner, current), current, true, owner);
    }

    /** 提交已保存的本人自然周数据，不要求日期、完成状态或“是否可提交”为是。 */
    public Map<String, Object> submit(String expectedWeekStart, Long expectedRevision)
    {
        if (!SecurityUtils.hasPermi("system:shortGoal:submit")) throw new ServiceException("无短目标提交权限");
        SysUser owner = viewer();
        return transactions.execute(status -> {
            lockOwner(owner.getUserId());
            LocalDate current = monday(LocalDate.now(ZONE));
            if (expectedWeekStart != null && !parseMonday(expectedWeekStart).equals(current))
                throw new ServiceException("周次已变化，历史目标不可提交，请重新查询本周");
            ensureWeek(owner.getUserId(), current);
            Snapshot snapshot = load(owner.getUserId(), current);
            if (expectedRevision != null && expectedRevision != snapshot.revision())
                throw new ServiceException("目标已在其他页面修改，请重新查询并核对后提交");
            List<Goal> goals = validate(snapshot.current(), false), next = validate(snapshot.next(), true);
            validateCarry(goals, current);
            int count = goals.size() + next.size();
            if (count == 0) throw new ServiceException("本周目标或下周目标至少填写并保存一条后才可提交");
            jdbc.update("insert into crm_weekly_update_log(user_id,user_name,module_type,week_key,record_count,has_change,submitted,submit_time,create_time,update_time)"
                + " values(?,?,'short_goal',?,?,1,1,now(),now(),now()) on duplicate key update user_name=values(user_name),"
                + "record_count=values(record_count),has_change=1,submitted=1,submit_time=now(),update_time=now()",
                owner.getUserId(), owner.getNickName(), weekKey(current), count);
            return Map.of("submitted", true, "needsConfirmation", false);
        });
    }

    public boolean isSubmitted(Long owner, String weekKey)
    {
        return jdbc.queryForObject("select count(*) from crm_weekly_update_log where user_id=? and module_type='short_goal'"
            + " and week_key=? and submitted=1", Integer.class, owner, weekKey) > 0;
    }

    private static LocalDate parseMonday(String text)
    {
        LocalDate date = date(text, "目标周期");
        if (date == null || date.getYear() < 1900 || date.getYear() > 9998 || date.getDayOfWeek() != DayOfWeek.MONDAY)
            throw new ServiceException("目标周期必须为周一日期");
        return date;
    }

    private static LocalDate date(String text, String field)
    {
        if (text == null || text.isBlank()) return null;
        try {
            if (!text.matches("\\d{4}-\\d{2}-\\d{2}")) throw new IllegalArgumentException();
            LocalDate value = LocalDate.parse(text);
            if (value.getYear() < 1) throw new IllegalArgumentException();
            return value;
        } catch (RuntimeException e) { throw new ServiceException(field + "无效，请使用 YYYY-MM-DD 格式的真实日期"); }
    }

    static List<Goal> validate(List<Goal> source, boolean next)
    {
        if (source == null) throw new ServiceException("目标列表缺失，请重新查询后保存");
        List<Goal> result = new ArrayList<>();
        Set<String> delayKeys = new HashSet<>();
        for (int i = 0; i < source.size(); i++)
        {
            Goal goal = source.get(i);
            String prefix = (next ? "下周" : "本周") + "目标第" + (i + 1) + "项：";
            if (goal == null || goal.content() == null || goal.content().isBlank())
                throw new ServiceException(prefix + "请填写目标内容，或删除空白项");
            LocalDate start = date(goal.startDate(), prefix + "开始日期");
            LocalDate end = date(goal.endDate(), prefix + "结束日期");
            if (start != null && end != null && end.isBefore(start))
                throw new ServiceException(prefix + "结束日期不能早于开始日期");
            String delayKey = goal.delayKey();
            if (delayKey != null && (delayKey.isBlank() || delayKey.length() > 100 || !delayKeys.add(delayKey)))
                throw new ServiceException(prefix + "延期关联无效，请重新查询后操作");
            boolean completed = !next && Boolean.TRUE.equals(goal.completed());
            result.add(new Goal(goal.content(), start == null ? null : start.toString(), end == null ? null : end.toString(),
                completed, !next && !completed && Boolean.TRUE.equals(goal.delayed()),
                next && Boolean.TRUE.equals(goal.submittable()), delayKey, !next && !completed && Boolean.TRUE.equals(goal.continued())));
        }
        return result;
    }

    static void validateCarry(List<Goal> goals, LocalDate weekStart)
    {
        for (int i = 0; i < goals.size(); i++)
        {
            Goal goal = goals.get(i);
            if (Boolean.TRUE.equals(goal.completed()) || !Boolean.TRUE.equals(goal.delayed()) && !Boolean.TRUE.equals(goal.continued())) continue;
            String prefix = "本周目标第" + (i + 1) + "项：";
            if (Boolean.TRUE.equals(goal.delayed()) && Boolean.TRUE.equals(goal.continued()))
                throw new ServiceException(prefix + "延期情况只能选择一项");
            LocalDate start = date(goal.startDate(), prefix + "开始日期"), end = date(goal.endDate(), prefix + "结束日期");
            if (start == null || end == null || end.isBefore(start) || ChronoUnit.DAYS.between(start, end) > 28)
                throw new ServiceException(prefix + "请先填写有效的开始和结束日期，目标跨度须在28天以内");
            boolean shortGoal = ChronoUnit.DAYS.between(start, end) > 7;
            if (Boolean.TRUE.equals(goal.continued()) && !shortGoal)
                throw new ServiceException(prefix + "周目标请选择“未完成延期到下周”");
            if (Boolean.TRUE.equals(goal.delayed()) && shortGoal && !end.isBefore(weekStart.plusDays(11)))
                throw new ServiceException(prefix + "无需延期，请选择 短目标下周继续完成");
        }
    }

    static List<Goal> rolled(List<Goal> current, List<Goal> next)
    {
        List<Goal> goals = new ArrayList<>();
        for (Goal goal : current)
            if (!Boolean.TRUE.equals(goal.completed()) && (Boolean.TRUE.equals(goal.delayed()) || Boolean.TRUE.equals(goal.continued())))
            {
                if (goal.delayKey() != null && next.stream().anyMatch(plan -> goal.delayKey().equals(plan.delayKey()))) continue;
                if (Boolean.TRUE.equals(goal.continued())) { goals.add(asCurrent(goal)); continue; }
                LocalDate start = date(goal.startDate(), "延期目标开始日期");
                LocalDate end = date(goal.endDate(), "延期目标结束日期");
                goals.add(end == null ? asCurrent(goal) : new Goal(goal.content(), (start == null ? end.plusDays(1) : start.plusWeeks(1)).toString(),
                    end.plusWeeks(1).toString(), false, false, false));
            }
        for (Goal goal : next) goals.add(asCurrent(goal));
        return goals;
    }

    private static Goal asCurrent(Goal goal)
    { return new Goal(goal.content(), goal.startDate(), goal.endDate(), false, false, false); }

    private SysUser viewer()
    {
        SysUser user = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (user != null) user = users.selectUserById(user.getUserId());
        if (user == null || !"0".equals(user.getStatus()) || !"0".equals(user.getDelFlag()))
            throw new ServiceException("请使用有效账号登录");
        return user;
    }

    private Set<Long> readable(SysUser viewer)
    {
        if (CrmRoleLevelUtils.LEVEL_STAFF.equals(CrmRoleLevelUtils.getRoleLevel(viewer)) && !viewer.isAdmin())
            return Set.of(viewer.getUserId());
        Set<Long> scope = CrmDataScopeUtils.getReadableUserIds(viewer);
        if (scope == null) return null;
        Set<Long> result = new LinkedHashSet<>(scope);
        result.add(viewer.getUserId());
        return result;
    }

    private void lockOwner(long owner)
    {
        if (jdbc.queryForList("select user_id from sys_user where user_id=? and del_flag='0' for update",
            Long.class, owner).isEmpty()) throw new ServiceException("目标所属账号不存在");
    }

    void ensureWeek(long owner, LocalDate current)
    {
        List<LocalDate> starts = jdbc.query("select week_start from crm_short_goal_week where owner_id=?"
            + " and week_start<=? order by week_start desc limit 1", (rs, n) -> rs.getDate(1).toLocalDate(), owner, Date.valueOf(current));
        if (starts.isEmpty()) { insert(owner, current, List.of()); return; }
        Snapshot snapshot = load(owner, starts.get(0));
        while (snapshot.start().isBefore(current))
        {
            LocalDate following = snapshot.start().plusWeeks(1);
            insert(owner, following, rolled(snapshot.current(), snapshot.next()));
            snapshot = load(owner, following);
        }
    }

    private void insert(long owner, LocalDate start, List<Goal> current)
    {
        jdbc.update("insert into crm_short_goal_week(owner_id,week_start,current_goals,next_goals,revision,create_time,update_time)"
            + " values(?,?,?,'[]',0,now(),now())", owner, Date.valueOf(start), encode(current));
    }

    private Snapshot load(long owner, LocalDate start)
    {
        List<Snapshot> rows = jdbc.query("select week_start,revision,current_goals,next_goals from crm_short_goal_week"
            + " where owner_id=? and week_start=?", (rs, n) -> new Snapshot(rs.getDate(1).toLocalDate(),
                rs.getLong(2), decode(rs.getString(3)), decode(rs.getString(4))), owner, Date.valueOf(start));
        return rows.isEmpty() ? null : rows.get(0);
    }

    private String encode(List<Goal> goals)
    {
        try { return json.writeValueAsString(goals); }
        catch (Exception e) { throw new ServiceException("目标保存失败，请保留输入内容后重试"); }
    }

    private List<Goal> decode(String text)
    {
        try { return json.readValue(text, new TypeReference<List<Goal>>() {}); }
        catch (Exception e) { throw new ServiceException("目标数据读取失败，请联系管理员检查，未覆盖原数据"); }
    }

    private Map<String, Object> response(Snapshot snapshot, LocalDate current, boolean editable, long owner)
    {
        return Map.of("week", week(snapshot.start()), "nextWeek", week(snapshot.start().plusWeeks(1)),
            "currentWeekStart", current.toString(), "ownerId", owner, "revision", snapshot.revision(),
            "editable", editable, "current", snapshot.current(), "next", snapshot.next(),
            "submitted", isSubmitted(owner, weekKey(snapshot.start())));
    }

    @Scheduled(cron = "0 0 0 * * MON", zone = "Asia/Shanghai")
    public void rollover()
    {
        LocalDate current = monday(LocalDate.now(ZONE));
        List<Long> owners = jdbc.queryForList("select distinct g.owner_id from crm_short_goal_week g"
            + " join sys_user u on u.user_id=g.owner_id where u.del_flag='0' and u.status='0' and g.week_start<?",
            Long.class, Date.valueOf(current));
        for (Long owner : owners)
        {
            try { transactions.executeWithoutResult(status -> { lockOwner(owner); ensureWeek(owner, current); }); }
            catch (Exception e) { LOG.error("短目标周结转失败，ownerId={}; 下次访问将重试", owner, e); }
        }
    }
}
