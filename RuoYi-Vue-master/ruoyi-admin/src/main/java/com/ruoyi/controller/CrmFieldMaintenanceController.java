package com.ruoyi.system.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.framework.web.service.PermissionService;
import com.ruoyi.system.domain.vo.CrmFieldMaintenance.Field;
import java.util.List;
import com.ruoyi.system.domain.vo.CrmFieldMaintenance.Table;
import com.ruoyi.system.service.CrmFieldMaintenanceService;
import com.ruoyi.system.utils.CrmRoleLevelUtils;

@RestController
@RequestMapping("/crm/tableSettings")
public class CrmFieldMaintenanceController
{
    private final CrmFieldMaintenanceService service;
    private final PermissionService permissions;

    public CrmFieldMaintenanceController(CrmFieldMaintenanceService service, PermissionService permissions)
    {
        this.service = service;
        this.permissions = permissions;
    }

    private void requireAdmin()
    {
        // 页面维护权限不改变业务数据范围。
        if (!"admin".equals(com.ruoyi.common.utils.SecurityUtils.getUsername())
            && !CrmRoleLevelUtils.isDataEntry(CrmRoleLevelUtils.getCurrentResolvedUser()))
            throw new ServiceException("只有admin可以修改表头及下拉设置", 403);
    }

    @GetMapping("/effective")
    public AjaxResult effective(@RequestParam String tableKey)
    {
        readableTable(tableKey);
        return AjaxResult.success(service.effective(tableKey));
    }

    private Table readableTable(String tableKey)
    {
        Table table = service.table(tableKey);
        if (!permissions.hasPermi(table.permission)) throw new ServiceException("无权访问该模块字段规则", 403);
        if (table.key.equals("bidInfo") && !CrmRoleLevelUtils.isLeader()) throw new ServiceException("无权访问中标信息", 403);
        return table;
    }

    public record WeeklyDraft(String tableKey, java.util.Map<String, Object> values) {}

    /** 仅预览现有周提交条件；不保存、不提交、不读取业务记录。 */
    @PostMapping("/weeklyRequired")
    public AjaxResult weeklyRequired(@RequestBody WeeklyDraft draft)
    {
        Table table = readableTable(draft.tableKey());
        return AjaxResult.success(weeklyRequiredFields(table.key, draft.values()));
    }

    static java.util.Set<String> weeklyRequiredFields(String tableKey, java.util.Map<String, Object> values)
    {
        String module = switch (tableKey) {
            case "customerServiceDone" -> "customer_service";
            case "projectHandover" -> "handover";
            case "businessPromotion" -> "business_promotion";
            case "businessLead" -> "business_lead";
            case "bidInfo" -> "bid_info";
            default -> tableKey;
        };
        Class<?> type = switch (module) {
            case "contract" -> com.ruoyi.system.domain.CrmContract.class;
            case "invoice" -> com.ruoyi.system.domain.CrmInvoice.class;
            case "payment" -> com.ruoyi.system.domain.CrmPayment.class;
            case "issue" -> com.ruoyi.system.domain.CrmIssue.class;
            case "patch" -> com.ruoyi.system.domain.CrmPatch.class;
            case "customer_service" -> com.ruoyi.system.domain.CrmCustomerServiceDone.class;
            case "handover" -> com.ruoyi.system.domain.CrmProjectHandover.class;
            case "mojiadi" -> com.ruoyi.system.domain.CrmMojiadi.class;
            case "business_promotion" -> com.ruoyi.system.domain.CrmBusinessPromotion.class;
            case "business_lead" -> com.ruoyi.system.domain.CrmBusinessLead.class;
            case "bid_info" -> com.ruoyi.system.domain.CrmBidInfo.class;
            default -> null;
        };
        if (type == null) return java.util.Set.of();
        Object row;
        try
        {
            row = com.alibaba.fastjson2.JSON.parseObject(com.alibaba.fastjson2.JSON.toJSONString(
                values == null ? java.util.Map.of() : values), type);
        }
        catch (com.alibaba.fastjson2.JSONException invalidDraft)
        {
            // 输入过程中尚未组成有效数字或日期，保留上一次提示；保存仍执行原有校验。
            return null;
        }
        if (row instanceof com.ruoyi.system.domain.CrmBusinessLead lead && lead.getFollowUpStatus() != null)
        {
            String status = lead.getFollowUpStatus();
            lead.setLeadDisposition(status.startsWith("中标") ? "中标" : "线索放弃".equals(status) ? "放弃" : null);
            lead.setContractSigned("中标已签署合同".equals(status) ? "是" : "中标未签署合同".equals(status) ? "否" : null);
        }
        return com.ruoyi.system.utils.CrmWeeklyDataValidator.requiredFields(module, row);
    }

    public record Settings(String tableKey, long version, List<Field> fields) {}

    @PostMapping
    public AjaxResult save(@RequestBody Settings settings)
    {
        requireAdmin();
        return AjaxResult.success(service.settings(settings.tableKey(), settings.version(), settings.fields()));
    }
}
