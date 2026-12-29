package com.ruoyi.system.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.core.domain.BaseEntity;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.domain.CrmBusinessLead;
import com.ruoyi.system.domain.CrmCompletedData;
import com.ruoyi.system.domain.CrmCompletedUpload;
import com.ruoyi.system.domain.CrmContract;
import com.ruoyi.system.mapper.CrmDashboardMapper;
import com.ruoyi.system.service.ICrmCompletedService;
import com.ruoyi.system.service.ICrmDashboardDetailService;
import com.ruoyi.system.utils.CrmBusinessLeadPermissionUtils;
import com.ruoyi.system.utils.CrmBusinessPromotionPermissionUtils;
import com.ruoyi.system.utils.CrmCompletedCategoryUtils;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.system.utils.CrmContractDashboardScope;
import com.ruoyi.system.utils.CrmDashboardQueryScope;
import com.ruoyi.system.utils.CrmRoleLevelUtils;
import com.ruoyi.system.utils.CrmNamedDataExemption;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/** 首页看板明细查询实现，统计与明细共用实时业务筛选和数据权限。 */
@Service
public class CrmDashboardDetailServiceImpl implements ICrmDashboardDetailService
{
    private static final String HISTORY_STATUS_PREFIX = "历史导入-";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    @Autowired
    private CrmDashboardMapper dashboardMapper;

    @Autowired
    private com.ruoyi.system.service.ICrmDashboardService dashboardService;

    @Autowired
    private ICrmCompletedService completedService;

    @Autowired private com.ruoyi.system.service.CrmMarketResearchService marketPromotionService;

    @Override
    public Map<String, String> getDetailColumns(String moduleType, String metricKey, Map<String, String> filters)
    {
        if ("market_promotion".equals(moduleType)) return marketPromotionService.detailColumns(filters == null ? Map.of() : filters);
        String metric = metricKey == null ? "" : metricKey;
        if (filters != null && "month".equals(filters.get("period"))
            && Set.of("contract_category_period_forecast", "invoice_period_forecast", "payment_period_forecast").contains(metric))
        {
            Map<String, String> columns = new LinkedHashMap<>();
            for (String pair : "source:预测来源,forecastMonth:预测月份,category:预测分类,rawCategory:原始类型,customerName:客户名称,productName:产品模块,contractNo:合同编号,paymentRound:回款笔次,responsible:客户经理,completeStatus:完成情况,reportingTime:预测填报时间,expectedDate:预计日期,amount:预测金额（元）".split(",")) {
                String[] parts = pair.split(":", 2); columns.put(parts[0], parts[1]);
            }
            if ("invoice".equals(moduleType))
            {
                columns.put("source", "金额来源");
                columns.put("responsible", "责任人");
                columns.put("amount", "done".equals(filters.get("completionGroup")) ? "实际开票金额（元）"
                    : "remaining".equals(filters.get("completionGroup")) ? "剩余开票金额（元）" : "预测金额（元）");
            }
            return columns;
        }
        if ("bid_outlook".equals(metric)) {
            Map<String, String> columns = new LinkedHashMap<>();
            for (String pair : "outlookSource:实际 / 预测来源,customerName:客户名称,leadNumber:线索编号,productName:产品名称,bidAmount:已中标实际金额（元）,amount:待中标预计金额（元）,bidDate:中标日期,expectedDate:预计投果日期".split(",")) {
                String[] parts = pair.split(":", 2); columns.put(parts[0], parts[1]);
            }
            return columns;
        }
        if ("contract_category_period_forecast".equals(metric) || "bid_forecast".equals(metric)) {
            Map<String, String> columns = new LinkedHashMap<>();
            for (String pair : ("source:来源,category:分类,customerName:客户名称,productName:产品/推广分类,contractNo:合同编号,leadNumber:线索编号,responsible:责任人,expectedDate:"
                + ("bid_forecast".equals(metric) ? "预计投果日期" : "预计签署日期") + ",amount:预计金额（元）").split(",")) {
                String[] parts = pair.split(":", 2); columns.put(parts[0], parts[1]);
            }
            return columns;
        }
        String columns = switch (moduleType)
        {
            case "contract" -> "contract_completed".equals(metric)
                    ? "customerName:客户名称,productName:产品名称,contractNo:合同编号,amount:实际签署金额,date:实际签署日期,majorCategory:大类,category:分类,responsible:责任人"
                    : Set.of("contract_within90", "contract_overdue", "contract_next_week", "contract_period_forecast", "contract_forecast",
                    "contract_anomaly", "contract_forecast_dimension", "contract_growth", "contract_monthly_estimated").contains(metric)
                    ? "focus:关注标识,customerName:客户名称,responsible:责任人,productModule:产品名称,contractNo:合同编号,estimatedAmount:预测维护金额,expectedSignDate:预计签署时间,maintainStart:维护开始时间,maintainEnd:维护结束时间,"
                        + (Set.of("contract_next_week", "contract_period_forecast", "contract_growth", "contract_forecast_dimension").contains(metric) ? "actualAmount:预计/实际签署金额," : "")
                        + ("contract_growth".equals(metric) ? "diffAmount:差异金额," : "")
                        + ("contract_anomaly".equals(metric) ? "anomalyDetail:异常明细" : "currentStatus:当前状态")
                    : "";
            case "invoice", "payment" -> metric.endsWith("_completed")
                    ? "customerName:客户名称,contractNo:合同编号,"
                        + ("invoice".equals(moduleType) ? "paymentRound:开票笔次,amount:实开票金额,date:实开票日期"
                            : "paymentRound:回款笔次,amount:实回款金额,date:实回款日期")
                        + ",category:分类,rawCategory:原始分类,responsible:"
                        + com.ruoyi.system.utils.CrmCompletedTemplateConfig.responsibleField("invoice".equals(moduleType) ? "kaipiao" : "huikuan")
                    : "category:款项分类,focus:关注标识,responsible:客户经理,customerName:客户名称,paymentRound:开票/回款笔次,amount:金额,"
                        + ("invoice".equals(moduleType) ? "invoiceDueDate:应开票时间,expectedInvoiceTime:预计开票时间"
                            : "paymentDueDate:应回款时间,expectedPaymentTime:预计回款时间")
                        + (metric.endsWith("_anomaly") ? ",anomalyDetail:异常明细" : "");
            case "issue" -> {
                String common = "primaryResponsible:首要责任人,customerName:客户名称,issueNo:问题编号,title:标题,description:问题描述,currentProgress:目前进度";
                yield "issue_classified".equals(metric)
                        ? "anomalySituation:异常情况,cause:原因,followUpPlan:后续计划," + common
                        : common + ",status:问题状态,closeTime:关闭时间,submitTime:实际提出时间,retainNature:问题留存性质,anomalySituation:异常情况";
            }
            case "patch" -> "serviceManager:客服经理,customerName:客户名称,productModule:产品模块,patchVersion:补丁版本,patchNotifyTime:补丁通知时间,suggestUpdateTime:建议更新时间,patchPushTime:补丁推送时间,"
                + "pushStatusLabel:推送状态,noPushReason:不推送原因,receiver:接收人,receiverConfirmed:接收人是否确认,customerUpdateTime:客户更新时间,updated:是否更新,anomalyCategory:异常类别,anomalyDetail:异常明细";
            case "service", "customer_service" -> "responsible:责任人,customerName:客户名称,serviceType:服务类型,planYear:计划年度,"
                + "expectedCompletionTime:预计完成时间,deadlineDate:截止日期,status:状态,focus:关注标识,completionTime:完成时间";
            case "handover" -> "serviceManager:客服经理,customerName:客户名称,projectNo:项目编号,projectName:项目名称,projectManager:项目经理,"
                + "flowArriveTime:流程到达时间,status:状态,returnReason:打回原因,adjustType:关注分类,anomalySituation:异常情况";
            case "mojiadi" -> "serviceManager:客服经理,maintainType:维护类型,adjustContent:调整内容,customerName:客户名称,"
                + "productName:产品模块,createTime:创建时间,updateTime:修改时间";
            case "business_lead" -> "business_lead_changes".equals(metric)
                ? "leadNumber:线索编号,leadName:线索名称,customerName:客户名称,fieldLabel:修改字段,beforeValue:修改前,afterValue:修改后,actor:修改账号,actionTime:修改时间"
                : "business_lead_activity".equals(metric)
                ? "leadNumber:线索编号,leadName:线索名称,customerName:客户名称,customerRelationOwner:客户关系责任人,actionTime:动作时间,actor:操作账号,changes:具体变化"
                : "business_lead_condition".equals(metric)
                ? "customerName:客户名称,leadNumber:线索编号,leadName:线索名称,customerRelationOwner:客户关系责任人,followUpStatus:跟进情况,"
                    + "customerHasBudget:客户是否有预算,ourCompanyIsIntendedVendor:我司是否是意向厂商,projectHasHandshake:工程是否握手,decisionMakerStakeDate:搞清核心决策人打桩日期,competitorStakeDate:搞清最主要竞争对手打桩日期,higherPricePlanStakeDate:谋定更高价格方案打桩日期,winningPlanStakeDate:谋定中标方案打桩日期,influenceDecisionMakerStakeDate:拿谋定方案去影响核心决策人打桩日期"
                : "business_lead_dimension".equals(metric)
                ? "customerRelationOwner:客户关系责任人,customerName:客户名称,promotionProduct:推广产品,leadNumber:线索编号,leadName:线索名称,"
                    + "followUpStatus:跟进情况,statusCategory:状态分类,outputAmount:产出（万元）"
                : "business_lead_active_category".equals(metric)
                ? "customerName:客户名称,leadNumber:线索编号,leadName:线索名称,statusCategory:状态分类,followUpStatus:跟进情况,"
                    + "outputAmount:产出（万元）,customerRelationOwner:客户关系责任人"
                : "statusCategory:状态分类,outputAmount:产出（万元）,customerName:客户名称,"
                    + "leadNumber:线索编号,leadName:线索名称,customerRelationOwner:客户关系责任人,currentStage:当前节点,"
                    + "followUpDescription:跟进情况说明,createTime:创建时间,updateTime:修改时间";
            case "business_promotion" -> "publicationName:发文名称,customerName:客户名称,productModule:产品模块,serviceManager:客服经理,"
                + "notificationDate:通知时间,followStatus:跟进状态,quotation:报价,dealPrice:成交价,lastActionDate:最近跟进日期,progress:跟进进展,nextContactDate:下次联络日期,nextContactPlan:后续联络计划";
            case "market_promotion" -> "promotionProduct:推广产品,customerIntention:客户意向,customerName:客户名称（机构名称）,serviceManager:客户经理,"
                + "institutionNature:机构性质,contactDepartment:对接部门,departmentHead:部门负责人,headPhone:负责人手机,contactPerson:联系人,contactPhone:联系人手机,"
                + "hasContact:是否加上联系方式,followDates:跟进时间,followProgress:跟进进度,followUpCount:所选期间跟进次数,hasSystem:是否有系统,systemVendor:系统厂商,painPoints:目前痛点,nextPlan:后续计划,communicationCount:台账沟通次数";
            case "bid_warning" -> "customerName:客户名称,leadNumber:线索编号,leadName:线索名称,customerRelationOwner:客户关系责任人,"
                + "bidDate:中标日期,deadline:签署截止日,remainingDays:剩余天数,bidAmount:中标金额,contractSigned:是否签署合同";
            case "bid_info" -> "bidTimeType:中标时间,bidDate:中标日期,customerName:客户名称,leadNumber:线索编号,leadName:线索名称,"
                + "customerRelationOwner:客户关系责任人,bidAmount:中标金额,contractSigned:合同是否已签署,contractNo:合同编号,contractSignDate:合同签署日期,productName:产品名称,phaseStatus:前后期状态";
            default -> "";
        };
        if (("invoice".equals(moduleType) || "payment".equals(moduleType))
            && (metric.endsWith("_forecast") || metric.endsWith("_forecast_246")))
        {
            String needChange = filters == null ? null : filters.get("needChange");
            String extra = "";
            if (!"无需变更".equals(needChange)) extra += ",expectedChangeTime:预计变更时间,changeReason:变更原因,changeCount:变更次数";
            columns += extra;
        }
        Map<String, String> result = new LinkedHashMap<>();
        if (!columns.isEmpty())
            for (String column : columns.split(","))
            {
                String[] parts = column.split(":", 2);
                result.put(parts[0], parts[1]);
            }
        return result;
    }

    @Override
    public List<Map<String, Object>> getDetailRows(String moduleType, String metricKey, Map<String, String> filters)
    {
        if (CrmDashboardQueryScope.supports(moduleType)) {
            if (!CrmDashboardQueryScope.active()) {
                try (CrmDashboardQueryScope ignored = new CrmDashboardQueryScope(moduleType, filters)) { return getDetailRows(moduleType, metricKey, filters); }
            }
            List<Map<String, Object>> rows = rawDetailRows(moduleType, metricKey, filters);
            String field = filters == null ? null : filters.get("drillField");
            if (field != null && !CrmDashboardQueryScope.classificationFields(moduleType).contains(field)) throw new com.ruoyi.common.exception.ServiceException("分类字段无效");
            List<Map<String, Object>> selected = field == null ? rows : rows.stream().filter(row -> Objects.toString(row.get(field), "").equals(filters.get("drillValue"))).toList();
            if (filters != null && "true".equals(filters.get("includeTotal")) && !selected.isEmpty()) selected.get(0).put("reportTotal", selected.size());
            return selected;
        }
        if ("contract".equals(moduleType) && !"true".equals(filters == null ? null : filters.get("completedAnalysis"))) {
            if (!CrmContractDashboardScope.active()) {
                try (CrmContractDashboardScope ignored = new CrmContractDashboardScope(filters)) { return getDetailRows(moduleType, metricKey, filters); }
            }
            List<Map<String, Object>> rows = rawDetailRows(moduleType, metricKey, filters);
            String field = filters == null ? null : filters.get("drillField");
            if (field != null && !Set.of("category", "focus", "responsible", "customerName", "productModule", "productName").contains(field))
                throw new com.ruoyi.common.exception.ServiceException("分类字段无效");
            List<Map<String, Object>> selected = field == null ? rows : rows.stream().filter(row -> Objects.toString(row.get(field), "").equals(filters.get("drillValue"))).toList();
            if (filters != null && "true".equals(filters.get("includeTotal")) && !selected.isEmpty())
                selected.get(0).put("reportTotal", selected.size());
            return selected;
        }
        return rawDetailRows(moduleType, metricKey, filters);
    }

    private List<Map<String, Object>> rawDetailRows(String moduleType, String metricKey, Map<String, String> filters)
    {
        if (filters != null && "month".equals(filters.get("period"))
            && (("contract".equals(moduleType) && "contract_category_period_forecast".equals(metricKey))
                || ("invoice".equals(moduleType) && "invoice_period_forecast".equals(metricKey))
                || ("payment".equals(moduleType) && "payment_period_forecast".equals(metricKey))))
            return dashboardService.getMonthlyForecastRows(moduleType, filters);
        if ("market_promotion".equals(moduleType))
        {
            if (!Set.of("market_promotion_products", "market_promotion_customers", "market_promotion_followup", "market_research_records", "market_research_managers").contains(metricKey == null ? "" : metricKey))
                throw new com.ruoyi.common.exception.ServiceException("市场推广指标无效");
            return marketPromotionService.dashboardRows(filters);
        }
        if ("bid_info".equals(moduleType) && "bid_outlook".equals(metricKey)) {
            Map<String, String> liveFilters = new LinkedHashMap<>(filters == null ? Map.of() : filters);
            liveFilters.put("dashboardYear", String.valueOf(com.ruoyi.system.utils.CrmDashboardYearScope.today().getYear()));
            List<Map<String, Object>> rows;
            try (var live = new com.ruoyi.system.utils.CrmDashboardYearScope(liveFilters))
            {
                rows = new ArrayList<>(rawDetailRows(moduleType, "bid_year_amount", liveFilters));
            }
            rows.forEach(row -> row.put("outlookSource", "已中标实际"));
            for (Map<String, Object> forecast : dashboardService.getSigningForecastRows("bid", Map.of("period", "year"))) {
                Map<String, Object> row = new LinkedHashMap<>(forecast);
                row.put("outlookSource", "待中标预测"); rows.add(row);
            }
            return rows;
        }
        if ("contract".equals(moduleType) && "contract_category_period_forecast".equals(metricKey))
            return dashboardService.getSigningForecastRows("sign", filters);
        if ("bid_info".equals(moduleType) && "bid_forecast".equals(metricKey))
            return dashboardService.getSigningForecastRows("bid", filters);
        if ("business_lead_condition".equals(metricKey)
            && (filters == null || !Set.of("customerHasBudget", "ourCompanyIsIntendedVendor", "projectHasHandshake", "decisionMakerStakeDate", "competitorStakeDate", "higherPricePlanStakeDate", "winningPlanStakeDate", "influenceDecisionMakerStakeDate")
                .contains(Objects.toString(filters.get("conditionKey"), ""))
                || Objects.toString(filters.get("conditionValue"), "").isBlank()))
            throw new com.ruoyi.common.exception.ServiceException("请选择有效的线索条件和统计选项");
        if (metricKey != null && metricKey.endsWith("_completed")
            && ("contract".equals(moduleType) || "invoice".equals(moduleType) || "payment".equals(moduleType)))
        {
            return completedRows(moduleType, filters);
        }

        Map<String, Object> params = "bid_warning".equals(moduleType) ? bidWarningScope() : buildScopeParams(moduleType);
        if (params == null) return Collections.emptyList();
        params.put("moduleType", moduleType == null ? "" : moduleType);
        params.put("reportComplete", CrmDashboardQueryScope.active() || com.ruoyi.system.utils.CrmDepartmentReportScope.active());
        params.put("dashboardTerms", CrmContractDashboardScope.terms());
        params.put("metricKey", metricKey == null ? "" : metricKey);
        if (filters != null)
            filters.forEach((key, value) -> {
                if (!Set.of("userIds", "names", "moduleType", "metricKey", "asOf", "reportComplete", "dashboardTerms", "dashboardQueryTerms", "dashboardComparisonDate").contains(key)) params.put(key, value);
            });
        params.put("asOf", LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")));
        params.putIfAbsent("year", com.ruoyi.system.utils.CrmDashboardYearScope.year());
        if ("bid_info".equals(moduleType) && ("productName".equals(params.get("groupBy")) || "productName".equals(params.get("drillField"))))
            params.put("dimension", "product");
        if ("contract".equals(moduleType) && "contract_forecast".equals(metricKey))
            params.put("focusRanges", CrmDashboardServiceImpl.contractForecastFocusRanges(filters == null ? null : filters.get("focusRanges")));
        List<Map<String, Object>> rows = dashboardMapper.selectDashboardDetailRows(params);
        return rows == null ? Collections.emptyList() : rows;
    }

    static Map<String, Object> bidWarningScope()
    {
        if (!CrmRoleLevelUtils.isLeader() || !SecurityUtils.hasPermi("system:bidInfo:list")) return null;
        Map<String, Object> params = new LinkedHashMap<>();
        Set<Long> ids = CrmDataScopeUtils.getBidInfoTeamLeadUserIds();
        if (ids != null) params.put("userIds", ids);
        params.put("asOf", LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")));
        return params;
    }

    private Map<String, Object> buildScopeParams(String moduleType)
    {
        BaseEntity scope;
        if (CrmNamedDataExemption.MODULE_BUSINESS_LEAD.equals(moduleType))
        {
            scope = new CrmBusinessLead();
            CrmBusinessLeadPermissionUtils.applyReadScope(scope);
        }
        else if (CrmBusinessPromotionPermissionUtils.MODULE.equals(moduleType))
        {
            scope = new CrmContract();
            CrmBusinessPromotionPermissionUtils.applyReadScope(scope);
        }
        else
        {
            scope = new CrmContract();
            CrmDataScopeUtils.setResponsibleScope(scope);
            if ("invoice".equals(moduleType))
            {
                CrmNamedDataExemption.applyReadScope(CrmNamedDataExemption.MODULE_INVOICE, scope, true);
            }
            else if ("payment".equals(moduleType))
            {
                CrmNamedDataExemption.applyReadScope(CrmNamedDataExemption.MODULE_PAYMENT, scope, true);
            }
        }
        Map<String, Object> params = new LinkedHashMap<>();
        Object userIds = scope.getParams().get("responsibleUserIdScope");
        Object names = scope.getParams().get("responsibleScope");
        if (userIds != null) params.put("userIds", userIds);
        if (names != null) params.put("names", names);
        CrmDashboardQueryScope.apply(params);
        return params;
    }

    private List<Map<String, Object>> completedRows(String moduleType, Map<String, String> filters)
    {
        Set<String> visibleNames = visibleNames();
        Long userId = !SecurityUtils.getLoginUser().getUser().isAdmin()
            && visibleNames != null && visibleNames.size() <= 1 ? SecurityUtils.getUserId() : null;
        LocalDate now = LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        String period = filters == null ? "" : trim(filters.get("period"));
        int selectedYear = com.ruoyi.system.utils.CrmDashboardYearScope.year();
        boolean analysis = filters != null && "true".equals(filters.get("completedAnalysis"));
        if (analysis && !com.ruoyi.system.utils.CrmDepartmentReportScope.active())
            throw new com.ruoyi.common.exception.ServiceException("已完成分析明细仅用于本次部门汇报");
        boolean annual = !analysis && !Set.of("thisWeek", "biWeek", "thisMonth").contains(period);
        CrmCompletedUpload upload = annual ? completedService.getUploadForYear("lastYearSamePeriod".equals(period) ? selectedYear - 1 : selectedYear)
            : completedUpload(userId, period, now);
        if (upload == null) return Collections.emptyList();
        if ("lastYearSamePeriod".equals(period)
            && !Objects.equals(upload.getStatus(), HISTORY_STATUS_PREFIX + (selectedYear - 1))
            && com.ruoyi.system.utils.CrmCompletedTemplateConfig.snapshotYear(upload) != selectedYear - 1) return Collections.emptyList();

        List<String> sheetTypes = switch (moduleType == null ? "" : moduleType)
        {
            case "contract" -> List.of("xinqian_standard", "xinqian_product", "xinqian_work_order", "xinqian_commerce");
            case "invoice" -> List.of("kaipiao");
            case "payment" -> List.of("huikuan");
            default -> Collections.emptyList();
        };
        List<Map<String, Object>> result = new ArrayList<>();
        for (String sheetType : sheetTypes)
        {
            for (CrmCompletedData row : annual ? completedService.getYearData("lastYearSamePeriod".equals(period) ? selectedYear - 1 : selectedYear, sheetType)
                : completedService.getSheetData(upload.getId(), sheetType))
            {
                Map<String, String> data = parse(row.getDataJson());
                if (data == null) continue;
                if (!CrmDashboardQueryScope.matchesCompleted(row.getResponsibleUserId(), data,
                    com.ruoyi.system.utils.CrmCompletedTemplateConfig.responsibleField(sheetType))) continue;
                if (CrmContractDashboardScope.active() && row.getResponsibleUserId() != null)
                {
                    Set<Long> ids = CrmContractDashboardScope.userIds();
                    if (ids != null && !ids.contains(row.getResponsibleUserId())) continue;
                }
                else if (!visible(data, sheetType, visibleNames)) continue;
                LocalDate date = completedDate(sheetType, data);
                Object businessYear = row.getParams().get("businessYear");
                if (analysis && ("thisWeek".equals(period) || date == null) && businessYear != null
                    && !Objects.equals(businessYear, now.getYear())) continue;
                if (!analysis && "thisWeek".equals(period) && com.ruoyi.system.utils.CrmCompletedTemplateConfig.snapshotYear(upload) != now.getYear()) continue;
                if (!matchesPeriod(period, sheetType, data, date, annual ? now.withYear(selectedYear) : now)) continue;
                if (filters != null && "true".equals(filters.get("datedOnly")) && date == null) continue;
                if ("contract".equals(moduleType) && !CrmContractDashboardScope.matches(customerName(sheetType, data),
                    data.get("合同编号"), com.ruoyi.system.utils.CrmCompletedTemplateConfig.product(data))) continue;
                String yearMonth = filters == null ? null : filters.get("yearMonth");
                if (yearMonth != null && (date == null || !date.toString().startsWith(yearMonth + "-"))) continue;
                String category = analysis && !sheetType.startsWith("xinqian")
                    ? CrmCompletedCategoryUtils.analysisCategory(data.get("kaipiao".equals(sheetType) ? "开票大类" : "回款大类")) : category(sheetType, data);
                if (category == null) continue;
                String majorCategory = category;
                if (!matches(filters, "category", category) || !matches(filters, "majorCategory", majorCategory)) continue;

                Map<String, Object> detail = new LinkedHashMap<>();
                detail.put("id", row.getId());
                detail.put("responsible", responsible(sheetType, data));
                detail.put("customerName", customerName(sheetType, data));
                detail.put("majorCategory", majorCategory);
                detail.put("category", category);
                if (!sheetType.startsWith("xinqian"))
                    detail.put("rawCategory", data.get("kaipiao".equals(sheetType) ? "开票大类" : "回款大类"));
                if (sheetType.startsWith("xinqian"))
                {
                    detail.put("contractNo", data.get("合同编号"));
                    detail.put("productName", com.ruoyi.system.utils.CrmCompletedTemplateConfig.product(data));
                }
                else
                {
                    detail.put("paymentRound", data.get("回款笔次"));
                    detail.put("contractNo", data.get("合同编号"));
                }
                detail.put("amount", amount(sheetType, data));
                detail.put("date", date);
                result.add(detail);
            }
        }
        result.sort(Comparator.comparing(row -> (LocalDate) row.get("date"),
            Comparator.nullsLast(Comparator.reverseOrder())));
        if (!result.isEmpty() && filters != null && "true".equals(filters.get("includeTotal")))
        {
            result.get(0).put("reportTotal", result.size());
        }
        return result;
    }

    private CrmCompletedUpload completedUpload(Long userId, String period, LocalDate now)
    {
        if (!"lastYearSamePeriod".equals(period)) return completedService.getLatestUpload(userId);
        String status = HISTORY_STATUS_PREFIX + (now.getYear() - 1);
        for (CrmCompletedUpload upload : completedService.getUploadList(null, null))
        {
            if (status.equals(upload.getStatus())) return upload;
        }
        return null;
    }

    /** 与首页“已完成”金额汇总保持完全一致的时间口径。 */
    private boolean matchesPeriod(String period, String sheetType, Map<String, String> data,
                                  LocalDate date, LocalDate now)
    {
        return switch (period)
        {
            case "thisWeek" -> isThisWeekByNature(sheetType, data);
            case "biWeek" -> date != null && isInBiWeek(date, now);
            case "thisMonth" -> date != null
                && date.getYear() == now.getYear() && date.getMonthValue() == now.getMonthValue();
            case "thisYear" -> date == null || date.getYear() == now.getYear();
            case "lastYearSamePeriod" -> date != null && isLastYearSamePeriod(date, now);
            default -> date == null || date.getYear() == now.getYear();
        };
    }

    private boolean isThisWeekByNature(String sheetType, Map<String, String> data)
    {
        String field = "kaipiao".equals(sheetType) ? "开票性质"
            : "huikuan".equals(sheetType) ? "回款性质" : "新签性质";
        String value = trim(data.get(field));
        return value.contains("本周") && !value.contains("非本周");
    }

    private boolean isInBiWeek(LocalDate date, LocalDate now)
    {
        LocalDate friday = CrmDashboardServiceImpl.contractNextWeekStart(now);
        return !date.isBefore(friday.minusWeeks(2)) && date.isBefore(friday);
    }

    private boolean isLastYearSamePeriod(LocalDate date, LocalDate now)
    {
        LocalDate lastFriday = now.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusDays(3);
        int year = now.getYear() - 1;
        int day = Math.min(lastFriday.getDayOfMonth(), YearMonth.of(year, lastFriday.getMonth()).lengthOfMonth());
        LocalDate end = LocalDate.of(year, lastFriday.getMonth(), day);
        return date.getYear() == year && !date.isAfter(end);
    }

    private Set<String> visibleNames()
    {
        CrmContract scope = new CrmContract();
        CrmDataScopeUtils.setResponsibleScope(scope);
        CrmNamedDataExemption.applyReadScope(CrmNamedDataExemption.MODULE_COMPLETED, scope, true);
        if (scope.getParams().get("responsibleUserIdScope") == null) return null;
        Set<String> result = new HashSet<>();
        Object value = scope.getParams().get("responsibleScope");
        if (value instanceof Collection<?> collection)
        {
            for (Object name : collection) if (name != null) result.add(String.valueOf(name).trim());
        }
        return result;
    }

    private boolean visible(Map<String, String> data, String sheetType, Set<String> names)
    {
        return names == null || names.contains(responsible(sheetType, data));
    }

    private String responsible(String sheetType, Map<String, String> data)
    {
        return trim(data.get(com.ruoyi.system.utils.CrmCompletedTemplateConfig.responsibleField(sheetType)));
    }

    private String customerName(String sheetType, Map<String, String> data)
    {
        return com.ruoyi.system.utils.CrmCompletedTemplateConfig.customerName(data);
    }

    private String category(String sheetType, Map<String, String> data)
    {
        return switch (sheetType)
        {
            case "xinqian_standard" -> "标准维护";
            case "xinqian_product" -> "制度升级";
            case "xinqian_work_order", "xinqian_commerce" -> "非专职商务";
            case "kaipiao" -> CrmCompletedCategoryUtils.displayCategory(data.get("开票大类"));
            case "huikuan" -> CrmCompletedCategoryUtils.displayCategory(data.get("回款大类"));
            default -> null;
        };
    }

    private BigDecimal amount(String sheetType, Map<String, String> data)
    {
        String field = switch (sheetType)
        {
            case "xinqian_standard" -> "维护金额";
            case "xinqian_product", "xinqian_work_order", "xinqian_commerce" -> "售卖金额";
            case "kaipiao" -> "开票金额";
            case "huikuan" -> "回款金额";
            default -> "";
        };
        try { return new BigDecimal(trim(data.get(field)).replace(",", "")); }
        catch (Exception ignored) { return BigDecimal.ZERO; }
    }

    private LocalDate completedDate(String sheetType, Map<String, String> data)
    {
        String value = switch (sheetType)
        {
            case "xinqian_standard", "xinqian_work_order", "xinqian_product", "xinqian_commerce" ->
                trim(data.get("合同签署时间")).isEmpty() ? data.get("签署时间") : data.get("合同签署时间");
            case "kaipiao" -> data.get("实开票时间");
            case "huikuan" -> data.get("实回款时间");
            default -> null;
        };
        String normalized = trim(value).replace("/", "-");
        if (normalized.length() > 10) normalized = normalized.substring(0, 10);
        try { return normalized.isEmpty() ? null : LocalDate.parse(normalized, DATE_FORMAT); }
        catch (Exception ignored) { return null; }
    }

    private boolean matches(Map<String, String> filters, String key, String actual)
    {
        if (filters == null) return true;
        String expected = trim(filters.get(key));
        return expected.isEmpty() || expected.equals(actual);
    }

    private Map<String, String> parse(String json)
    {
        try { return MAPPER.readValue(json, new TypeReference<Map<String, String>>() {}); }
        catch (Exception ignored) { return null; }
    }

    private String trim(String value)
    {
        return value == null ? "" : value.trim();
    }
}
