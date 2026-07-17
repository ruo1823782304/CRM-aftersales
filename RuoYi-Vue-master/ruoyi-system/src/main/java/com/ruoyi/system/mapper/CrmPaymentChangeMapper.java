package com.ruoyi.system.mapper;

import java.util.List;
import java.util.Map;
import com.ruoyi.system.domain.CrmPaymentChange;
import org.apache.ibatis.annotations.Param;

public interface CrmPaymentChangeMapper
{
    public List<CrmPaymentChange> selectChangeList(CrmPaymentChange query);
    public CrmPaymentChange selectChangeById(Long id);

    /** 该笔回款当前未完结(status != '已完结')的一条变更；无则 null。用于"一笔同时只有一条未完结变更"去重。 */
    public CrmPaymentChange selectOpenByPaymentId(Long paymentId);

    /** 该笔回款已有变更记录的最大 change_count；无则 null。生成新变更时 +1。 */
    public Integer selectMaxChangeCount(Long paymentId);

    /** 同一回款笔次已完结变更记录的最大次数；源回款信息填写次数时校验使用。 */
    public Integer selectMaxCompletedChangeCountByRound(@Param("changeRound") String changeRound);

    /** 该笔回款最近一条变更（change_count desc, id desc）；用于继承上一次变更原因。 */
    public CrmPaymentChange selectLatestByPaymentId(Long paymentId);

    /** 单条插入(走 uk_change 唯一键 ON DUPLICATE KEY UPDATE)：生成与导入共用。 */
    public int insertChange(CrmPaymentChange change);

    public int updateChange(CrmPaymentChange change);

    /** 删除该笔回款"待提交且变更后时间/原因皆空"的未触动空记录（源单据改为不需要变更时清理）。 */
    public int deleteAbandoned(Long paymentId);

    /** 按 id 批量删除（admin 可删任意状态，权限由 Controller 校验）。 */
    public int deleteByIds(Long[] ids);

    /** 按状态分组计数（用于首页变更统计卡片） */
    public List<Map<String, Object>> selectChangeStatusCount(CrmPaymentChange query);

    /** 按月分组计数，近 6 个月（用于首页变更趋势折线图） */
    public List<Map<String, Object>> selectChangeMonthlyCount(CrmPaymentChange query);
}
