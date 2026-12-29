package com.ruoyi.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.ruoyi.system.domain.CrmMarketResearch.Task;
import com.ruoyi.system.domain.CrmMarketResearch.Record;

public interface CrmMarketResearchMapper
{
    List<Task> tasks();
    Task task(@Param("id") Long id, @Param("lock") boolean lock);
    Task byRequest(String requestKey);
    int insertTask(Task task);
    int status(@Param("id") Long id, @Param("status") String status);
    int analysis(Task task);
    int rules(Task task);
    int completion(Record row);
    List<Record> records(@Param("taskId") Long taskId, @Param("userIds") List<Long> userIds, @Param("active") boolean active);
    Record record(Long id);
    Record byKey(Record row);
    int insert(Record row);
    int update(Record row);
    int delete(Long id);
    int deleteEmptyTask(Long id);
    int batchCount(String batchKey);
}
