package com.ruoyi.system.service.impl;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import com.ruoyi.system.service.CrmFridayRefreshTask;
import com.ruoyi.system.utils.CrmFridayRefreshPolicy;

/** 每周五 01:00 串行执行各模块的时间字段刷新。 */
@Component
public class CrmFridayRefreshCoordinator
{
    private static final Logger log = LoggerFactory.getLogger(CrmFridayRefreshCoordinator.class);
    private final List<CrmFridayRefreshTask> tasks;

    public CrmFridayRefreshCoordinator(List<CrmFridayRefreshTask> tasks)
    {
        this.tasks = new ArrayList<>(tasks);
        this.tasks.sort(Comparator.comparingInt(CrmFridayRefreshTask::order));
    }

    @Scheduled(cron = "0 0 1 * * FRI", zone = "Asia/Shanghai")
    public void refreshFridayData()
    {
        LocalDate friday = CrmFridayRefreshPolicy.today();
        for (CrmFridayRefreshTask task : tasks)
        {
            long startedAt = System.currentTimeMillis();
            try
            {
                task.refreshFriday(friday);
                log.info("周五数据刷新完成，module={}，耗时={}ms",
                    task.moduleName(), System.currentTimeMillis() - startedAt);
            }
            catch (Exception e)
            {
                // 单个模块失败不阻断后续模块，避免一次异常造成整批周五任务全部缺失。
                log.error("周五数据刷新失败，module={}，继续执行后续模块", task.moduleName(), e);
            }
        }
    }
}
