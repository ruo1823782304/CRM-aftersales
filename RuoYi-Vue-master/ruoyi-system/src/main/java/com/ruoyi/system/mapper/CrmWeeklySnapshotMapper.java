package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmWeeklySnapshot;
import org.apache.ibatis.annotations.Param;

/**
 * 周报汇总快照Mapper接口
 */
public interface CrmWeeklySnapshotMapper
{
    public CrmWeeklySnapshot selectById(Long id);

    public List<CrmWeeklySnapshot> selectByCreatorAndWeek(@Param("creatorId") Long creatorId,
                                                           @Param("weekKey") String weekKey);

    public CrmWeeklySnapshot selectLatestByCreator(@Param("creatorId") Long creatorId);

    public List<CrmWeeklySnapshot> selectList(CrmWeeklySnapshot snapshot);

    public int insertCrmWeeklySnapshot(CrmWeeklySnapshot snapshot);

    public int updateCrmWeeklySnapshot(CrmWeeklySnapshot snapshot);

    public int replaceCrmWeeklySnapshot(CrmWeeklySnapshot snapshot);
}
