package com.ruoyi.system.utils;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * CRM 工作日日历。
 *
 * <p>判定某一天是否工作日，用于周报"提交矩阵"的重置时点（每周第一个工作日 20:00）。</p>
 *
 * <p>节假日/调休来源为服务器上的外部配置文件（默认 {@code holidays.txt}，可由
 * {@code crm.holiday-file} 配置覆盖为绝对路径）。文件每行一条：</p>
 * <pre>
 *   # 注释行
 *   holiday=2026-01-01   法定放假日（即使周一~周五也算非工作日）
 *   workday=2026-02-14   调休补班日（即使周六/周日也算工作日）
 * </pre>
 *
 * <p>未在文件中列出的日期按默认规则：周一~周五=工作日，周六/周日=非工作日。
 * 因此即使某一年的数据尚未补充，逻辑仍可运行（仅在该年节假日周略有偏差），
 * 满足"明年仍能生效"的诉求；每年官方公布安排后，仅需更新本文件，无需改代码、无需重新打包。</p>
 *
 * <p>文件修改后最多 60 秒内自动重载，无需重启后端。</p>
 */
@Component
public class CrmWorkdayCalendar
{
    private static final Logger log = LoggerFactory.getLogger(CrmWorkdayCalendar.class);

    private static final DateTimeFormatter DF = DateTimeFormatter.ISO_LOCAL_DATE;

    /** 重载节流：两次文件检查的最小间隔（毫秒） */
    private static final long RELOAD_THROTTLE_MS = 60_000L;

    @Value("${crm.holiday-file:holidays.txt}")
    private String holidayFile;

    private volatile Set<String> holidays = Collections.emptySet();
    private volatile Set<String> workdays = Collections.emptySet();

    private volatile long lastModified = -1L;
    private volatile long lastCheckAt = 0L;

    /** 该天是否为工作日 */
    public boolean isWorkday(LocalDate date)
    {
        ensureFresh();
        String key = date.format(DF);
        if (workdays.contains(key)) return true;   // 调休补班
        if (holidays.contains(key)) return false;  // 法定放假
        DayOfWeek dow = date.getDayOfWeek();
        return dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY;
    }

    /**
     * 返回 {@code monday} 所在自然周（周一~周日）的第一个工作日。
     * 整周无工作日时（极端情况）回退为周一。
     */
    public LocalDate firstWorkdayOfWeek(LocalDate monday)
    {
        for (int i = 0; i < 7; i++)
        {
            LocalDate d = monday.plusDays(i);
            if (isWorkday(d)) return d;
        }
        return monday;
    }

    /** 距离上次检查超过节流间隔时，按文件修改时间判断是否需要重载 */
    private void ensureFresh()
    {
        long now = System.currentTimeMillis();
        if (now - lastCheckAt < RELOAD_THROTTLE_MS) return;
        synchronized (this)
        {
            if (now - lastCheckAt < RELOAD_THROTTLE_MS) return;
            lastCheckAt = now;
            try
            {
                File f = resolveFile();
                if (f == null || !f.exists())
                {
                    if (lastModified != 0L)
                    {
                        log.warn("CRM 工作日日历文件不存在：{}（按周一~周五默认规则判定工作日）",
                            f == null ? holidayFile : f.getAbsolutePath());
                        holidays = Collections.emptySet();
                        workdays = Collections.emptySet();
                        lastModified = 0L;
                    }
                    return;
                }
                long mtime = f.lastModified();
                if (mtime == lastModified) return;
                load(f);
                lastModified = mtime;
            }
            catch (Exception e)
            {
                log.error("加载 CRM 工作日日历失败：{}", e.getMessage(), e);
            }
        }
    }

    private File resolveFile()
    {
        if (holidayFile == null || holidayFile.trim().isEmpty()) return null;
        File f = new File(holidayFile);
        if (f.isAbsolute()) return f;
        return new File(System.getProperty("user.dir"), holidayFile);
    }

    private void load(File f) throws Exception
    {
        Set<String> h = new HashSet<>();
        Set<String> w = new HashSet<>();
        List<String> lines = Files.readAllLines(f.toPath(), StandardCharsets.UTF_8);
        for (String raw : lines)
        {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String type = line.substring(0, eq).trim().toLowerCase();
            String value = line.substring(eq + 1).trim();
            // 去除行内注释
            int hash = value.indexOf('#');
            if (hash >= 0) value = value.substring(0, hash).trim();
            try
            {
                LocalDate.parse(value, DF); // 校验格式
            }
            catch (Exception ex)
            {
                log.warn("CRM 工作日日历忽略非法日期行：{}", raw);
                continue;
            }
            if ("holiday".equals(type)) h.add(value);
            else if ("workday".equals(type)) w.add(value);
        }
        holidays = h;
        workdays = w;
        log.info("已加载 CRM 工作日日历：{} 个放假日 / {} 个调休补班日（来源 {}）",
            h.size(), w.size(), f.getAbsolutePath());
    }
}
