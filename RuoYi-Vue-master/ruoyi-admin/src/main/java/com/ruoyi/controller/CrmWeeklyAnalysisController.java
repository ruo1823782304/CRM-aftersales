package com.ruoyi.system.controller;

import java.util.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.domain.*;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.service.ICrmPivotConfigService;

/**
 * 周报分析Controller
 */
@RestController
@RequestMapping("/crm/weeklyAnalysis")
public class CrmWeeklyAnalysisController extends BaseController
{
    @Autowired
    private ICrmPivotConfigService pivotConfigService;

    @Autowired
    private CrmContractMapper contractMapper;

    @Autowired
    private CrmInvoiceMapper invoiceMapper;

    @Autowired
    private CrmPaymentMapper paymentMapper;

    @Autowired
    private CrmPatchMapper patchMapper;

    /** 获取模块原始数据（供前端做透视计算） */
    @PreAuthorize("@ss.hasPermi('system:weekly:list')")
    @GetMapping("/pivotData/{moduleType}")
    public AjaxResult getPivotData(@PathVariable String moduleType)
    {
        Object data;
        switch (moduleType)
        {
            case "contract":
                data = contractMapper.selectCrmContractList(new CrmContract());
                break;
            case "invoice":
                data = invoiceMapper.selectCrmInvoiceList(new CrmInvoice());
                break;
            case "payment":
                data = paymentMapper.selectCrmPaymentList(new CrmPayment());
                break;
            case "patch":
                data = patchMapper.selectCrmPatchList(new CrmPatch());
                break;
            default:
                data = Collections.emptyList();
        }
        return success(data);
    }

    /** 获取模块可用字段列表 */
    @PreAuthorize("@ss.hasPermi('system:weekly:list')")
    @GetMapping("/pivotFields/{moduleType}")
    public AjaxResult getPivotFields(@PathVariable String moduleType)
    {
        List<Map<String, String>> fields = new ArrayList<>();
        String[][] fieldDefs;
        switch (moduleType)
        {
            case "contract":
                fieldDefs = new String[][]{
                    {"responsible","负责人","string"},{"customerName","客户名称","string"},
                    {"productMode","产品模块","string"},{"contractNo","合同编号","string"},
                    {"focus","关注标识","string"},{"isSigned","是否签署","string"},
                    {"isConcluded","办结状态","string"},{"currentStatus","当前状态","string"},
                    {"estimatedAmount","预计金额","number"},{"actualAmount","实际金额","number"},
                    {"diffAmount","差异金额","number"},{"signDate","签署日期","date"},
                    {"maintainStart","维护开始","date"},{"maintainEnd","维护结束","date"}
                };
                break;
            case "invoice":
                fieldDefs = new String[][]{
                    {"responsible","负责人","string"},{"customerName","客户名称","string"},
                    {"contractNo","合同编号","string"},{"invoiceAmount","开票金额","number"},
                    {"invoiced","已开票","string"},{"invoiceDate","开票日期","date"},
                    {"focus","关注标识","string"},{"paymentType","款项类型","string"}
                };
                break;
            case "payment":
                fieldDefs = new String[][]{
                    {"responsible","负责人","string"},{"customerName","客户名称","string"},
                    {"contractNo","合同编号","string"},{"amount","回款金额","number"},
                    {"paymentDate","回款日期","date"},{"paymentRound","回款笔次","string"},
                    {"focus","关注标识","string"},{"paymentType","款项类型","string"}
                };
                break;
            case "patch":
                fieldDefs = new String[][]{
                    {"serviceManager","客服经理","string"},{"customerName","客户名称","string"},
                    {"productModule","产品模块","string"},{"version","版本","string"},
                    {"patchVersion","补丁版本","string"},{"receiver","接收人","string"},
                    {"receiverConfirmed","是否确认","string"},{"updated","是否已更新","string"}
                };
                break;
            default:
                fieldDefs = new String[0][];
        }
        for (String[] fd : fieldDefs)
        {
            Map<String, String> f = new LinkedHashMap<>();
            f.put("field", fd[0]);
            f.put("title", fd[1]);
            f.put("type", fd[2]);
            fields.add(f);
        }
        return success(fields);
    }

    /** 加载透视配置 */
    @PreAuthorize("@ss.hasPermi('system:weekly:list')")
    @GetMapping("/pivotConfig/{moduleType}")
    public AjaxResult getPivotConfig(@PathVariable String moduleType)
    {
        Long userId = SecurityUtils.getUserId();
        CrmPivotConfig config = pivotConfigService.getConfig(userId, "weekly_analysis", moduleType);
        return success(config);
    }

    /** 保存透视配置 */
    @PreAuthorize("@ss.hasPermi('system:weekly:list')")
    @PutMapping("/pivotConfig/{moduleType}")
    public AjaxResult savePivotConfig(@PathVariable String moduleType, @RequestBody Map<String, String> body)
    {
        Long userId = SecurityUtils.getUserId();
        pivotConfigService.saveConfig(userId, "weekly_analysis", moduleType, body.get("configJson"));
        return success();
    }
}
