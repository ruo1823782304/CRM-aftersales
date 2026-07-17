package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmCompletedUpload;
import org.apache.ibatis.annotations.Param;

/**
 * 已完成数据上传记录Mapper接口
 */
public interface CrmCompletedUploadMapper
{
    public CrmCompletedUpload selectById(Long id);

    public CrmCompletedUpload selectByBatchNo(@Param("batchNo") String batchNo);

    public List<CrmCompletedUpload> selectByUploaderId(@Param("uploaderId") Long uploaderId);

    public CrmCompletedUpload selectLatestByUploaderIdAndStatus(@Param("uploaderId") Long uploaderId,
                                                                @Param("status") String status);

    public CrmCompletedUpload selectLatestCurrent();

    public CrmCompletedUpload selectLatestCurrentConsolidated();

    public List<CrmCompletedUpload> selectList(CrmCompletedUpload upload);

    public int insertCrmCompletedUpload(CrmCompletedUpload upload);

    public int updateCrmCompletedUpload(CrmCompletedUpload upload);

    public int deleteByUploaderId(@Param("uploaderId") Long uploaderId);

    public int deleteCurrentByUploaderId(@Param("uploaderId") Long uploaderId);

    public int deleteByUploaderIdAndStatus(@Param("uploaderId") Long uploaderId,
                                           @Param("status") String status);
}
