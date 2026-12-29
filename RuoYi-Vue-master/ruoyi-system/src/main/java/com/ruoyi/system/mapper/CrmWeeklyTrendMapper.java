package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmWeeklyTrend;
import org.apache.ibatis.annotations.Param;

/**
 * 周数据趋势Mapper接口
 */
public interface CrmWeeklyTrendMapper
{
    public List<java.util.Map<String, Object>> selectPersonalSummary(@Param("userId") Long userId,
        @Param("nickName") String nickName, @Param("weekStart") String weekStart, @Param("weekEnd") String weekEnd);

    public List<CrmWeeklyTrend> selectTrendList(@Param("startWeek") String startWeek,
                                                 @Param("endWeek") String endWeek);

    public CrmWeeklyTrend selectByWeekAndModule(@Param("weekKey") String weekKey,
                                                 @Param("moduleType") String moduleType);

    public int insertCrmWeeklyTrend(CrmWeeklyTrend trend);

    public int updateCrmWeeklyTrend(CrmWeeklyTrend trend);

    /** 统计各模块总数 */
    public int countContractTotal();
    public int countInvoiceTotal();
    public int countPaymentTotal();
    public int countIssueTotal();
    public int countPatchTotal();
    public int countCustomerServiceTotal();
    public int countHandoverTotal();
    public int countMojiadiTotal();
    public int countBusinessPromotionTotal();
    public int countBusinessLeadTotal();
    public int countProjectForecastTotal();

    /** 摸家底本周新增数（关注标识=本周新增） */
    public int countMojiadiThisWeekAdjust();

    /** 统计各模块本周新增 */
    public int countContractNewByWeek(@Param("weekStart") String weekStart, @Param("weekEnd") String weekEnd);
    public int countInvoiceNewByWeek(@Param("weekStart") String weekStart, @Param("weekEnd") String weekEnd);
    public int countPaymentNewByWeek(@Param("weekStart") String weekStart, @Param("weekEnd") String weekEnd);
    public int countIssueNewByWeek(@Param("weekStart") String weekStart, @Param("weekEnd") String weekEnd);
    public int countPatchNewByWeek(@Param("weekStart") String weekStart, @Param("weekEnd") String weekEnd);
    public int countCustomerServiceNewByWeek(@Param("weekStart") String weekStart, @Param("weekEnd") String weekEnd);
    public int countHandoverNewByWeek(@Param("weekStart") String weekStart, @Param("weekEnd") String weekEnd);
    public int countBusinessPromotionNewByWeek(@Param("weekStart") String weekStart, @Param("weekEnd") String weekEnd);
    public int countBusinessLeadNewByWeek(@Param("weekStart") String weekStart, @Param("weekEnd") String weekEnd);
    public int countProjectForecastNewByWeek(@Param("weekStart") String weekStart, @Param("weekEnd") String weekEnd);

    /** 统计各模块本周变更 */
    public int countContractChangedByWeek(@Param("weekStart") String weekStart, @Param("weekEnd") String weekEnd);
    public int countInvoiceChangedByWeek(@Param("weekStart") String weekStart, @Param("weekEnd") String weekEnd);
    public int countPaymentChangedByWeek(@Param("weekStart") String weekStart, @Param("weekEnd") String weekEnd);
    public int countIssueChangedByWeek(@Param("weekStart") String weekStart, @Param("weekEnd") String weekEnd);
    public int countPatchChangedByWeek(@Param("weekStart") String weekStart, @Param("weekEnd") String weekEnd);
    public int countCustomerServiceChangedByWeek(@Param("weekStart") String weekStart, @Param("weekEnd") String weekEnd);
    public int countHandoverChangedByWeek(@Param("weekStart") String weekStart, @Param("weekEnd") String weekEnd);
    public int countBusinessPromotionChangedByWeek(@Param("weekStart") String weekStart, @Param("weekEnd") String weekEnd);
    public int countBusinessLeadChangedByWeek(@Param("weekStart") String weekStart, @Param("weekEnd") String weekEnd);
    public int countProjectForecastChangedByWeek(@Param("weekStart") String weekStart, @Param("weekEnd") String weekEnd);
}
