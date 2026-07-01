package com.ruoyi.system.service.impl;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import com.ruoyi.system.service.ISysOperLogService;

/**
 * CRM 操作日志定时清理
 */
@Service
public class CrmOperationLogCleanupService
{
    @Autowired
    private ISysOperLogService operLogService;

    /** 每周二 00:00 清空操作日志 */
    @Scheduled(cron = "0 0 0 ? * TUE", zone = "Asia/Shanghai")
    public void cleanWeeklyOperationLogs()
    {
        operLogService.cleanOperLog();
    }
}
