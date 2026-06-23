package com.ruoyi.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.ruoyi.system.domain.CrmDispatchAlertSnooze;

/**
 * 任务到期弹窗提醒设置Mapper接口
 */
public interface CrmDispatchAlertSnoozeMapper
{
    CrmDispatchAlertSnooze selectByUserSource(@Param("userId") Long userId,
                                              @Param("source") String source);

    List<CrmDispatchAlertSnooze> selectByUser(@Param("userId") Long userId);

    int upsert(CrmDispatchAlertSnooze snooze);
}
