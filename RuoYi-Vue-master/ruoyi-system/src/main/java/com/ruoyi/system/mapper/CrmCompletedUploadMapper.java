package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmCompletedUpload;
import org.apache.ibatis.annotations.Param;

/**
 * 已完成数据上传记录Mapper接口
 */
public interface CrmCompletedUploadMapper
{
    public Long lockImport();
    public CrmCompletedUpload selectById(Long id);

    public CrmCompletedUpload selectByBatchNo(@Param("batchNo") String batchNo);

    public List<CrmCompletedUpload> selectByUploaderId(@Param("uploaderId") Long uploaderId);

    public CrmCompletedUpload selectLatestByUploaderIdAndStatus(@Param("uploaderId") Long uploaderId,
                                                                @Param("status") String status);

    public CrmCompletedUpload selectLatestCurrent();

    public int insertImportNotice(CrmCompletedUpload notice);

    public CrmCompletedUpload selectLatestImportNotice(@Param("uploadId") Long uploadId,
                                                       @Param("viewerId") Long viewerId);

    public CrmCompletedUpload selectLatestCurrentConsolidated();

    public List<CrmCompletedUpload> selectList(CrmCompletedUpload upload);

    public int insertCrmCompletedUpload(CrmCompletedUpload upload);

    public int updateCrmCompletedUpload(CrmCompletedUpload upload);

    /** 更新共享快照的最后导入人及文件信息，不创建用户副本。 */
    public int updateSharedSnapshot(CrmCompletedUpload upload);

    public int deleteByUploaderId(@Param("uploaderId") Long uploaderId);

    public int deleteCurrentByUploaderId(@Param("uploaderId") Long uploaderId);

    /** 删除全部非历史当前快照。 */
    public int deleteAllCurrent();

    public int deleteByUploaderIdAndStatus(@Param("uploaderId") Long uploaderId,
                                           @Param("status") String status);
}
