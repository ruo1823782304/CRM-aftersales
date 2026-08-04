package com.ruoyi.system.service.impl;

import java.time.LocalDate;

/** 无测试框架依赖的结项转售后周窗口测试。 */
public class CrmProjectHandoverServiceImplTest
{
    public static void main(String[] args)
    {
        LocalDate[] window = CrmProjectHandoverServiceImpl.adjustTypeWindow(LocalDate.of(2026, 7, 24));
        if (!LocalDate.of(2026, 7, 17).equals(window[0])
            || !LocalDate.of(2026, 7, 24).equals(window[1]))
        {
            throw new AssertionError("预期窗口为[2026-07-17, 2026-07-24)，实际为["
                + window[0] + ", " + window[1] + ")");
        }
    }
}
