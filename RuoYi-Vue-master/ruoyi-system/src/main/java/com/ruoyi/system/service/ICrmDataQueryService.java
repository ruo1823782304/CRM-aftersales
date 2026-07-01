package com.ruoyi.system.service;

import java.io.IOException;
import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import com.ruoyi.system.domain.vo.CrmDataQueryRequest;
import com.ruoyi.system.domain.vo.CrmDataQueryResult;
import com.ruoyi.system.domain.vo.CrmDataQueryTable;

/**
 * CRM 数据查询服务。
 */
public interface ICrmDataQueryService
{
    List<CrmDataQueryTable> listTables();

    CrmDataQueryResult query(CrmDataQueryRequest request, boolean paged);

    void export(HttpServletResponse response, CrmDataQueryRequest request) throws IOException;
}
