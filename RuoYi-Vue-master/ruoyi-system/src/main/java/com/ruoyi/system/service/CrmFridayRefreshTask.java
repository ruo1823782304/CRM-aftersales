package com.ruoyi.system.service;

import java.time.LocalDate;

/**
 * 周五业务字段刷新任务。
 *
 * <p>所有实现由统一调度器按 {@link #order()} 顺序执行，模块自身不再声明周五定时器。</p>
 */
public interface CrmFridayRefreshTask
{
    int order();

    String moduleName();

    void refreshFriday(LocalDate friday);
}
