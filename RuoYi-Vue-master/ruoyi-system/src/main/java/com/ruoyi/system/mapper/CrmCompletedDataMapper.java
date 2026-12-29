package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmCompletedData;
import org.apache.ibatis.annotations.Param;

/**
 * 已完成数据明细Mapper接口
 */
public interface CrmCompletedDataMapper
{
    public List<CrmCompletedData> selectByUploadIdAndSheet(@Param("uploadId") Long uploadId,
                                                            @Param("sheetType") String sheetType);

    public List<CrmCompletedData> selectByBatchNoAndSheet(@Param("batchNo") String batchNo,
                                                           @Param("sheetType") String sheetType);

    public List<CrmCompletedData> selectByUploadId(@Param("uploadId") Long uploadId);

    public int insertCrmCompletedData(CrmCompletedData data);

    public int updateCrmCompletedData(CrmCompletedData data);

    public int moveToUpload(CrmCompletedData data);

    public int batchInsert(@Param("list") List<CrmCompletedData> list);

    public int deleteByUploadId(@Param("uploadId") Long uploadId);

    public int deleteByIds(@Param("ids") List<Long> ids);

    public int deleteByBatchNo(@Param("batchNo") String batchNo);
}
