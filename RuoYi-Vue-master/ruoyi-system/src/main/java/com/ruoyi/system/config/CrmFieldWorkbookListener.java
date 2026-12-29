package com.ruoyi.system.config;

import java.util.List;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import com.ruoyi.common.utils.poi.CrmFieldWorkbookHook;
import com.ruoyi.system.domain.vo.CrmFieldMaintenance.Field;
import com.ruoyi.system.domain.vo.CrmFieldMaintenance.Table;
import com.ruoyi.system.service.CrmFieldMaintenanceService;
import com.ruoyi.system.utils.CrmFieldWorkbookRules;

@Component
public class CrmFieldWorkbookListener
{
    private final CrmFieldMaintenanceService service;
    public CrmFieldWorkbookListener(CrmFieldMaintenanceService service) { this.service = service; }

    @EventListener
    public void customize(CrmFieldWorkbookHook.Export event)
    {
        if (!service.installed() || !(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes context)) return;
        String path = context.getRequest().getServletPath();
        Table table = service.apiTable(path);
        List<Field> fields = table == null ? service.relatedWorkbookFields(path) : service.workbookFields(table.key);
        if (fields.isEmpty()) return;
        String role = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication() == null
            ? "" : com.ruoyi.system.utils.CrmRoleLevelUtils.getCurrentRoleLevel();
        for (Field field : fields)
        {
            field.excelReadOnly = field.excelReadOnly && !path.endsWith("/importTemplate") && !field.excelEditableRoles.contains(role);
            if (event.headers().containsKey(field.column))
            {
                field.excelLabels = new java.util.ArrayList<>(field.excelLabels);
                field.excelLabels.add(event.headers().get(field.column));
            }
        }
        CrmFieldWorkbookRules.apply(event.workbook(), fields, event.sheet());
    }
    @EventListener
    public void normalize(CrmFieldWorkbookHook.Import event)
    {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes context)) return;
        Table table = service.apiTable(context.getRequest().getServletPath());
        if (table != null) CrmFieldWorkbookRules.normalizeImport(event.workbook(), service.workbookFields(table.key));
    }
}
