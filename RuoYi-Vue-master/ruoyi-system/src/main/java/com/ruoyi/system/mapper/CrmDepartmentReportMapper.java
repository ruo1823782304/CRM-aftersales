package com.ruoyi.system.mapper;

import java.util.*;
import org.apache.ibatis.annotations.*;

public interface CrmDepartmentReportMapper
{
    @Select("SELECT DATE_FORMAT(archive_date,'%Y-%m-%d') AS archiveDate, DATE_FORMAT(generated_at,'%Y-%m-%d %H:%i:%s') AS generatedAt, DATE_FORMAT(archived_at,'%Y-%m-%d %H:%i:%s') AS archivedAt, operator_name AS operatorName FROM crm_department_report_archive WHERE dept_id=#{deptId} ORDER BY archive_date DESC")
    List<Map<String, Object>> list(Long deptId);

    @Select("SELECT html FROM crm_department_report_archive WHERE dept_id=#{deptId} AND archive_date=#{date}")
    String content(@Param("deptId") Long deptId, @Param("date") String date);

    @Insert("INSERT INTO crm_department_report_archive (dept_id,archive_date,generated_at,archived_at,operator_id,operator_name,html) VALUES (#{deptId},#{date},#{generatedAt},#{archivedAt},#{operatorId},#{operatorName},#{html}) ON DUPLICATE KEY UPDATE generated_at=VALUES(generated_at),archived_at=VALUES(archived_at),operator_id=VALUES(operator_id),operator_name=VALUES(operator_name),html=VALUES(html)")
    int save(Map<String, Object> archive);
}
