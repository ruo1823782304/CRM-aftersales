package com.ruoyi.system.service;

import java.util.List;
import java.util.Map;
import java.util.Set;
import com.ruoyi.system.domain.CrmCustomerServiceDone;
import com.ruoyi.system.domain.CrmDispatchContract;
import com.ruoyi.system.domain.CrmDispatchTask;

/**
 * 任务下发Service接口
 */
public interface ICrmDispatchService
{
    // ===== 新签任务源 =====
    List<CrmDispatchContract> selectContractList(CrmDispatchContract query);

    /** 增量 upsert 新签任务源（按 任务名称+产品模块+合同编号） */
    int importContracts(List<CrmDispatchContract> list);

    // ===== 分析 =====
    Map<String, Object> analysis(Integer year);

    // ===== 节点生成 / 下发计划 =====
    /** 生成/重生成任务节点（幂等：已处理冻结，未完成可重算）。返回新生成或更新的节点数。 */
    int generateNodes(Integer year);

    /**
     * 客户服务任务重导：保留已处理任务，删除本次导入记录对应的未处理任务，
     * 再按最新频率重新生成待下发节点。
     */
    int regenerateServiceNodes(Integer year, Set<Long> serviceIds);

    /** 将新增的客户服务已完成数据匹配到原客户服务任务，并同步为已处理台账。 */
    int syncCompletedServiceTask(CrmCustomerServiceDone done);

    /** 下发计划聚合（按来源+节点分批） */
    List<Map<String, Object>> selectPlan(Integer year, String source, String status);

    /** 年份选项：服务端当前年度 + 任务库已有年度列表（供前端年份下拉，避免前端按浏览器时钟取年） */
    Map<String, Object> taskYearOptions();

    /** 一键下发：到达下发时间的待下发任务 -> 待处理。返回下发条数。 */
    int dispatchNow();

    // ===== 任务处理 =====
    List<CrmDispatchTask> selectMyTasks(CrmDispatchTask query);

    CrmDispatchTask selectTaskById(Long id);

    /** 处理任务：填状态/时间/描述/路径 + 回灌。 */
    int processTask(CrmDispatchTask task, java.util.Set<Long> operableUserIds);

    int deleteTasks(Long[] ids);

    // ===== 登录到期弹窗 =====
    /** 当前用户已到期未完成任务，按来源分组（尊重 snooze）。 */
    List<Map<String, Object>> overdueAlert(Long userId);

    /** 设置某来源"xx 天后提醒"。 */
    int snooze(Long userId, String source, int days);

    // ===== 定时任务 =====
    /** 每日定时：下发到点任务 + 越窗未完成新签节点回灌"否"触发异常。 */
    void scheduledTick();
}
