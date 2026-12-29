package com.ruoyi.system.mapper;

import java.util.List;
import java.util.Map;
import java.util.Date;
import com.ruoyi.system.domain.CrmPaymentChange;
import org.apache.ibatis.annotations.Param;

public interface CrmPaymentChangeMapper
{
    public List<CrmPaymentChange> selectChangeList(CrmPaymentChange query);
    public CrmPaymentChange selectChangeById(Long id);

    /** 按源记录ID或“客户+回款笔次”匹配当前进行中的唯一变更。 */
    public CrmPaymentChange selectOpenByBusinessKey(@Param("paymentId") Long paymentId,
        @Param("customerName") String customerName, @Param("changeRound") String changeRound);

    /** 同一客户 + 回款笔次已通过变更记录的最大次数。 */
    public Integer selectMaxCompletedChangeCountByBusinessKey(@Param("customerName") String customerName,
        @Param("changeRound") String changeRound);

    /** 获取同一客户、同一笔次的首次变更应回款时间。 */
    public Date selectFirstPaymentTimeByBusinessKey(@Param("customerName") String customerName,
        @Param("changeRound") String changeRound);

    /** 单条插入(走 uk_change 唯一键 ON DUPLICATE KEY UPDATE)：生成与导入共用。 */
    public int insertChange(CrmPaymentChange change);

    public int updateChange(CrmPaymentChange change);

    /** 仅删除该笔回款的待提交草稿。 */
    public int deleteAbandoned(@Param("paymentId") Long paymentId,
        @Param("customerName") String customerName, @Param("changeRound") String changeRound);

    /** 清理同一业务笔次的重复草稿，待审批记录永不作为删除对象。 */
    public int deleteDuplicateOpenByBusinessKey(@Param("paymentId") Long paymentId,
        @Param("customerName") String customerName, @Param("changeRound") String changeRound);

    /** 批量生成前清除源数据已经改为不生成的草稿。 */
    public int deleteIneligibleOpenChanges();

    /** 按 id 批量删除（admin 可删任意状态，权限由 Controller 校验）。 */
    public int deleteByIds(Long[] ids);

    /** 按状态分组计数（用于首页变更统计卡片） */
    public List<Map<String, Object>> selectChangeStatusCount(CrmPaymentChange query);

    /** 按月分组计数，近 6 个月（用于首页变更趋势折线图） */
    public List<Map<String, Object>> selectChangeMonthlyCount(CrmPaymentChange query);
}
