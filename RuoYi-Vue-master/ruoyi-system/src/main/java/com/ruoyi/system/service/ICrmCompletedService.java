package com.ruoyi.system.service;

import java.util.List;
import java.util.Map;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.system.domain.CrmCompletedUpload;
import com.ruoyi.system.domain.CrmCompletedData;

/**
 * 已完成数据Service接口
 */
public interface ICrmCompletedService
{
    /** 上传并解析已完成数据Excel */
    public Map<String, Object> importData(MultipartFile file, Long userId, String userName, Long deptId);

    /** 导入历史年份已完成数据，不覆盖当前快照 */
    public Map<String, Object> importHistoryData(MultipartFile file, Integer year, Long userId, String userName, Long deptId);

    /** 获取上传记录列表 */
    public List<CrmCompletedUpload> getUploadList(Long userId, Long deptId);

    /** 用于跨已完成填报重导识别同一合同项的业务键。 */
    record LeadContract(String contractNo, String customer, String product) {}

    List<LeadContract> findLeadContracts(String keyword, boolean visibleOnly);

    /** 获取某上传记录下某sheet的数据 */
    public List<CrmCompletedData> getSheetData(Long uploadId, String sheetType);

    /** 获取某sheet的列定义 */
    public List<Map<String, String>> getSheetColumns(String sheetType);

    /** 汇总下级数据 */
    public CrmCompletedUpload consolidate(Long userId, String userName, Long deptId);

    /** 将最新已上传的已完成数据同步到开票/回款关注标识 */
    public Map<String, Object> syncCompleted(String type, Long userId);

    /** 获取当前用户最新的上传记录 */
    public CrmCompletedUpload getLatestUpload(Long userId);

    /** 获取全局最新的当前已完成上传记录（排除历史导入） */
    public CrmCompletedUpload getLatestCurrentUpload();

    /** 优先读取指定历史快照，未归档年度从当前快照按业务日期取数。 */
    CrmCompletedUpload getUploadForYear(int year);

    List<CrmCompletedData> getYearData(int year, String sheetType);
}
