package com.ruoyi.system.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 启用 Spring @Scheduled 定时任务（供合同关注标识每日刷新使用）
 */
@Configuration
@EnableScheduling
public class CrmScheduleConfig {
}
