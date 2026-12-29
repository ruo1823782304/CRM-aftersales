package com.ruoyi.system.service.impl;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.ruoyi.system.service.CrmFridayRefreshTask;

/** 无测试框架依赖的串行顺序回归测试。 */
public class CrmFridayRefreshCoordinatorTest
{
    public static void main(String[] args)
    {
        List<Integer> executed = new ArrayList<>();
        CrmFridayRefreshCoordinator coordinator = new CrmFridayRefreshCoordinator(Arrays.asList(
            task(70, executed), task(10, executed), task(40, executed)));
        coordinator.refreshFridayData();
        if (!executed.equals(Arrays.asList(10, 40, 70)))
        {
            throw new AssertionError("周五刷新没有按模块顺序串行执行：" + executed);
        }
    }

    private static CrmFridayRefreshTask task(int order, List<Integer> executed)
    {
        return new CrmFridayRefreshTask()
        {
            @Override public int order() { return order; }
            @Override public String moduleName() { return String.valueOf(order); }
            @Override public void refreshFriday(LocalDate friday) { executed.add(order); }
        };
    }
}
