package com.ruoyi.system.utils;

import com.ruoyi.system.domain.CrmBusinessPromotion;
import java.util.List;

/** 运行 scripts/check-promotion-weekly-reminders.ps1，无数据库依赖。 */
public class CrmPromotionWeeklySubmissionCheck
{
    public static void main(String[] args)
    {
        CrmBusinessPromotion row = new CrmBusinessPromotion();
        row.setId(1L);
        for (String status : List.of("客服跟进", "商务跟进", "停止跟进", "已签署预售", "已签署合同", "", "未知状态"))
        {
            row.setFollowStatus(status);
            String snapshot = CrmPromotionWeeklySubmission.snapshot(List.of(row));
            assert CrmPromotionWeeklySubmission.reminders(List.of(row), snapshot).size()
                == ("客服跟进".equals(status) ? 1 : 0) : status;
        }
        row.setFollowStatus(null);
        assert CrmPromotionWeeklySubmission.reminders(List.of(row), "{\"1\":\"客服跟进\"}").isEmpty();
        row.setFollowStatus("客服跟进");
        for (String snapshot : List.of("", " ", "{}", "{\"1\":\"商务跟进\"}", "{\"2\":\"客服跟进\"}"))
            assert CrmPromotionWeeklySubmission.reminders(List.of(row), snapshot).isEmpty() : snapshot;
        assert CrmPromotionWeeklySubmission.reminders(List.of(row), null).isEmpty();
        System.out.println("PASS: only unchanged customer-service follow-up reminds; other statuses, new records and missing weeks do not");
    }
}
