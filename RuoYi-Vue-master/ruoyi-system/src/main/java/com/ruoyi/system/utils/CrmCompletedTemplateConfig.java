package com.ruoyi.system.utils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * “已完成”导入模板的唯一配置源。
 * <p>
 * 工作表名称、表头、业务主键、日期列和下拉选项均来自
 * {@code 需求文档/已完成新签开票回款模板.xlsx}。后端导入、模板下载和数据导出
 * 共用本配置，避免三套口径漂移。
 * </p>
 */
public final class CrmCompletedTemplateConfig
{
    public static final String XINQIAN_STANDARD = "xinqian_standard";
    public static final String XINQIAN_PRODUCT = "xinqian_product";
    public static final String XINQIAN_WORK_ORDER = "xinqian_work_order";
    public static final String XINQIAN_COMMERCE = "xinqian_commerce";
    public static final String KAIPIAO = "kaipiao";
    public static final String HUIKUAN = "huikuan";

    private static final LinkedHashMap<String, String> SHEET_NAMES = new LinkedHashMap<>();
    private static final Map<String, String> SHEET_TYPES_BY_NAME = new LinkedHashMap<>();
    private static final Map<String, String[]> HEADERS = new LinkedHashMap<>();
    private static final Map<String, String> RESPONSIBLE_FIELDS = new LinkedHashMap<>();
    private static final Map<String, String[]> PRIMARY_KEY_FIELDS = new LinkedHashMap<>();
    private static final Map<String, Set<String>> DATE_FIELDS = new LinkedHashMap<>();
    private static final Set<String> NUMBER_FIELDS = setOf("维护金额", "售卖金额", "全年可开票金额",
        "合同金额", "合同毛利", "A价", "应付比例", "应付金额", "支付时间差", "开票金额", "回款金额");
    private static final Map<String, Set<String>> REQUIRED_FIELDS = new LinkedHashMap<>();
    private static final Map<String, LinkedHashMap<String, List<String>>> OPTIONS = new LinkedHashMap<>();

    static
    {
        SHEET_NAMES.put(XINQIAN_STANDARD, "新签-标准维护");
        SHEET_NAMES.put(XINQIAN_PRODUCT, "新签制度包-产品维度");
        SHEET_NAMES.put(XINQIAN_WORK_ORDER, "新签-工单");
        SHEET_NAMES.put(XINQIAN_COMMERCE, "新签商务明细表-产品维度");
        SHEET_NAMES.put(KAIPIAO, "开票");
        SHEET_NAMES.put(HUIKUAN, "回款");
        for (Map.Entry<String, String> entry : SHEET_NAMES.entrySet())
        {
            SHEET_TYPES_BY_NAME.put(entry.getValue(), entry.getKey());
        }
        // 兼容旧版模板名称；下载和导出只使用上面的新版名称。
        SHEET_TYPES_BY_NAME.put("新签-商务", XINQIAN_COMMERCE);

        HEADERS.put(XINQIAN_STANDARD, new String[]{"新签性质","客户省份","客户名称","客服专员","产品编码","产品名称","大类","合同编号","维护金额","签署时间","全年可开票金额","维护开始日期","维护结束日期"});
        HEADERS.put(XINQIAN_PRODUCT, new String[]{"客服专员","合同编号","合同名称","客户名称","产品编码","产品名称","前后期状态","售卖金额","客户性质","合同签署时间","新签性质","全年可开票金额"});
        HEADERS.put(XINQIAN_WORK_ORDER, new String[]{"新签性质","客户省份","客户名称","客服专员","产品编码","产品名称","大类","合同编号","售卖金额","签署时间","全年可开票金额","客户性质","前后期状态"});
        HEADERS.put(XINQIAN_COMMERCE, new String[]{"客服专员","合同编号","合同名称","客户名称","产品编码","产品名称","前后期状态","售卖金额","客户性质","合同签署时间","新签性质","全年可开票金额"});
        HEADERS.put(KAIPIAO, new String[]{"开票性质","开票大类","开票类型","客户名称","ERP登记日期","签署日期（原件提交）","合同编号","合同名称","合同类型","合同金额","合同毛利","A价","业务部门","交付部","业务条线","售前经理","客户部","客户经理","项目编号","项目名称","立项时间","项目状态","项目经理","项目总监","免费维护期","免费维护到期日","免费维护开始标志","回款笔次","支付条件","应付比例","应付金额","配置项预期达成日期","配置项实际达成日期","配置项是否达成","支付时间差","达成标志","原始应开票时间","应开票时间","开票金额","实开票时间","送达日期","应回款时间","预计回款时间","回款金额","实回款时间","责任分类","开票责任人","回款责任人","沟通备注","开票REVIEW沟通记录","回款Reivew沟通记录","回款类型","配置项名称","配置项项目","签署时间","合同执行状态","笔次是否坏账","开票调整原因","回款调整原因","配置调整原因"});
        HEADERS.put(HUIKUAN, new String[]{"回款性质","回款大类","回款类型","客户名称","ERP登记日期","签署日期（原件提交）","合同编号","合同名称","合同类型","合同金额","合同毛利","A价","业务部门","交付部","业务条线","售前经理","客户部","客户经理","项目编号","项目名称","立项时间","项目状态","项目经理","项目总监","免费维护期","免费维护到期日","免费维护开始标志","回款笔次","支付条件","应付比例","应付金额","配置项预期达成日期","配置项实际达成日期","配置项是否达成","支付时间差","达成标志","原始应开票时间","应开票时间","开票金额","实开票时间","送达日期","应回款时间","预计回款时间","回款金额","实回款时间","责任分类","开票责任人","回款责任人","沟通备注","开票REVIEW沟通记录","回款Reivew沟通记录","回款类别","配置项名称","配置项项目","签署时间","合同执行状态","笔次是否坏账","开票调整原因","回款调整原因","配置调整原因"});

        RESPONSIBLE_FIELDS.put(XINQIAN_STANDARD, "客服专员");
        RESPONSIBLE_FIELDS.put(XINQIAN_PRODUCT, "客服专员");
        RESPONSIBLE_FIELDS.put(XINQIAN_WORK_ORDER, "客服专员");
        RESPONSIBLE_FIELDS.put(XINQIAN_COMMERCE, "客服专员");
        RESPONSIBLE_FIELDS.put(KAIPIAO, "开票责任人");
        RESPONSIBLE_FIELDS.put(HUIKUAN, "回款责任人");

        PRIMARY_KEY_FIELDS.put(XINQIAN_STANDARD, new String[]{"客户名称", "产品编码", "产品名称", "合同编号"});
        PRIMARY_KEY_FIELDS.put(XINQIAN_PRODUCT, new String[]{"客户名称", "产品编码", "产品名称", "合同编号"});
        PRIMARY_KEY_FIELDS.put(XINQIAN_WORK_ORDER, new String[]{"客户名称", "产品编码", "产品名称", "合同编号"});
        PRIMARY_KEY_FIELDS.put(XINQIAN_COMMERCE, new String[]{"客户名称", "产品编码", "产品名称", "合同编号"});
        PRIMARY_KEY_FIELDS.put(KAIPIAO, new String[]{"开票大类", "开票类型", "回款笔次"});
        PRIMARY_KEY_FIELDS.put(HUIKUAN, new String[]{"回款大类", "回款类型", "回款笔次"});

        DATE_FIELDS.put(XINQIAN_STANDARD, setOf("签署时间", "维护开始日期", "维护结束日期"));
        DATE_FIELDS.put(XINQIAN_PRODUCT, setOf("合同签署时间"));
        DATE_FIELDS.put(XINQIAN_WORK_ORDER, setOf("签署时间"));
        DATE_FIELDS.put(XINQIAN_COMMERCE, setOf("合同签署时间"));
        Set<String> invoicePaymentDates = setOf("ERP登记日期", "签署日期（原件提交）", "立项时间", "免费维护到期日",
                "配置项预期达成日期", "配置项实际达成日期", "原始应开票时间", "应开票时间", "实开票时间",
                "送达日期", "应回款时间", "预计回款时间", "实回款时间", "签署时间");
        DATE_FIELDS.put(KAIPIAO, invoicePaymentDates);
        DATE_FIELDS.put(HUIKUAN, invoicePaymentDates);

        REQUIRED_FIELDS.put(KAIPIAO, setOf("开票大类"));
        REQUIRED_FIELDS.put(HUIKUAN, setOf("回款大类"));

        option(XINQIAN_STANDARD, "新签性质", "本周签署", "历史签署");
        option(XINQIAN_STANDARD, "大类", "监管-UPS", "监管-UPRR", "监管-NUPS", "监管-SUPR", "监管-SUPS",
                "协同办公-信创", "协同办公-传统", "票据", "互联网金融", "其他");
        option(XINQIAN_PRODUCT, "客户性质", "非责任商务客户", "无商务认领客户");
        option(XINQIAN_PRODUCT, "新签性质", "本周签署", "本月签署（非本周）", "历史签署（非本月）");
        option(XINQIAN_WORK_ORDER, "新签性质", "本周签署", "历史签署");
        option(XINQIAN_WORK_ORDER, "客户性质", "责任商务客户", "无商务认领客户", "新客户", "非责任商务客户");
        option(XINQIAN_WORK_ORDER, "前后期状态", "1AA-新建-纯产品销售", "1AB-新建-纯产品销售及部署",
                "1B-新建-含自动化取数实施和开发", "2A-版本升级-技术架构升级", "2B-版本升级-功能升级",
                "3-制度升级（实施）", "4-制度升级（纯制度包销售）", "5-接口改造升级", "6-客户化改造",
                "7-外包及驻场运维", "8-远程运维", "9-业务咨询", "12-技术支持");
        option(XINQIAN_WORK_ORDER, "大类", "监管-UPS", "监管-UPRR", "监管-SUPR", "监管-SUPS",
                "协同办公-信创", "协同办公-传统", "票据", "互联网金融", "其他");
        option(XINQIAN_COMMERCE, "客户性质", "责任商务客户", "无商务认领客户", "新客户", "非责任商务客户");
        option(XINQIAN_COMMERCE, "新签性质", "本周签署", "历史签署（非本月）", "本月签署（非本周）");
        option(KAIPIAO, "开票性质", "本周开票", "历史开票");
        option(KAIPIAO, "开票大类", "制度升级", "标准维护", "文件交换", "商务款项", "项目尾款");
        option(KAIPIAO, "开票类型", "存量维护", "新签维护", "新签制度包", "存量制度包", "新签工单", "存量工单",
                "新签产品推广", "存量产品推广", "新签文件交换", "存量文件交换", "项目尾款", "新签商务开票", "存量商务开票");
        option(HUIKUAN, "回款性质", "本周回款", "历史回款");
        option(HUIKUAN, "回款大类", "标准维护", "制度升级", "文件交换", "商务款项", "项目尾款");
        option(HUIKUAN, "回款类型", "新签商务回款", "存量商务回款", "新签维护", "存量维护", "新签制度包", "存量制度包",
                "新签工单", "存量工单", "新签产品推广", "存量产品推广", "新签文件交换", "存量文件交换", "项目尾款");
    }

    private CrmCompletedTemplateConfig()
    {
    }

    public static List<String> sheetTypes()
    {
        return Collections.unmodifiableList(new ArrayList<>(SHEET_NAMES.keySet()));
    }

    public static String sheetName(String sheetType)
    {
        return SHEET_NAMES.get(sheetType);
    }

    public static String sheetType(String sheetName)
    {
        return SHEET_TYPES_BY_NAME.get(sheetName);
    }

    public static String[] headers(String sheetType)
    {
        String[] values = HEADERS.get(sheetType);
        return values == null ? null : values.clone();
    }

    public static String responsibleField(String sheetType)
    {
        return RESPONSIBLE_FIELDS.get(sheetType);
    }

    public static String[] primaryKeyFields(String sheetType)
    {
        String[] values = PRIMARY_KEY_FIELDS.get(sheetType);
        return values == null ? null : values.clone();
    }

    public static boolean isDateField(String sheetType, String header)
    {
        Set<String> values = DATE_FIELDS.get(sheetType);
        return values != null && values.contains(header);
    }

    public static boolean isNumberField(String sheetType, String header)
    {
        return HEADERS.containsKey(sheetType) && NUMBER_FIELDS.contains(header);
    }

    public static boolean isRequiredField(String sheetType, String header)
    {
        Set<String> values = REQUIRED_FIELDS.get(sheetType);
        return values != null && values.contains(header);
    }

    public static Map<String, List<String>> options(String sheetType)
    {
        Map<String, List<String>> values = OPTIONS.get(sheetType);
        return values == null ? Collections.emptyMap() : Collections.unmodifiableMap(values);
    }

    public static List<String> options(String sheetType, String header)
    {
        Map<String, List<String>> values = OPTIONS.get(sheetType);
        return values == null ? Collections.emptyList() : values.getOrDefault(header, Collections.emptyList());
    }

    public static String businessKey(String sheetType, Map<?, ?> row)
    {
        String[] fields = PRIMARY_KEY_FIELDS.get(sheetType);
        if (fields == null) return "";
        List<String> parts = new ArrayList<>(fields.length);
        for (String field : fields)
        {
            Object value = "客户名称".equals(field) ? customerName(row)
                : "产品名称".equals(field) ? product(row) : row.get(field);
            String text = value == null ? "" : String.valueOf(value).trim();
            if (text.isEmpty()) return "";
            parts.add(text);
        }
        return String.join("\u001F", parts);
    }

    /** 新表统一客户名称；兼容已保存快照中的旧表头。 */
    public static String customerName(Map<?, ?> row)
    {
        String customer = text(row.get("客户名称"));
        return customer.isEmpty() ? text(row.get("实际客户名称")) : customer;
    }

    /** 与合同/预测表的“编码-名称”一致；兼容旧维护、工单已含编码的产品名称。 */
    public static String product(Map<?, ?> row)
    {
        String name = text(row.get("产品名称"));
        String code = text(row.get("产品编码"));
        if (code.isEmpty() || name.isEmpty()) return name;
        // 沿用预测表口径，恢复 Excel 数字编码丢失的一个前导 0。
        code = code.startsWith("0") ? code : "0" + code;
        return name.startsWith(code + "-") ? name : code + (name.startsWith("-") ? "" : "-") + name;
    }

    /** 快照无日期记录沿用该批次最后维护年度，避免跨年后自动漂移。 */
    public static int snapshotYear(com.ruoyi.system.domain.CrmCompletedUpload upload)
    {
        String status = upload == null ? "" : text(upload.getStatus());
        if (status.startsWith("历史导入-")) return Integer.parseInt(status.substring("历史导入-".length()));
        java.util.Date date = upload == null ? null : upload.getUpdateTime() == null ? upload.getCreateTime() : upload.getUpdateTime();
        return date == null ? java.time.LocalDate.now(com.ruoyi.common.utils.poi.CrmExcelDates.ZONE).getYear()
            : java.time.Instant.ofEpochMilli(date.getTime()).atZone(com.ruoyi.common.utils.poi.CrmExcelDates.ZONE).getYear();
    }

    public static java.time.LocalDate completedDate(String sheetType, Map<?, ?> row)
    {
        String field = switch (sheetType)
        {
            case "kaipiao" -> "实开票时间";
            case "huikuan" -> "实回款时间";
            case "xinqian_product", "xinqian_commerce" -> text(row.get("合同签署时间")).isEmpty() ? "签署时间" : "合同签署时间";
            default -> "签署时间";
        };
        java.util.Date date = com.ruoyi.common.utils.poi.CrmExcelDates.parse(text(row.get(field)), field);
        return date == null ? null : java.time.Instant.ofEpochMilli(date.getTime())
            .atZone(com.ruoyi.common.utils.poi.CrmExcelDates.ZONE).toLocalDate();
    }

    private static String text(Object value)
    {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static Set<String> setOf(String... values)
    {
        return Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(values)));
    }

    private static void option(String sheetType, String header, String... values)
    {
        OPTIONS.computeIfAbsent(sheetType, key -> new LinkedHashMap<>())
                .put(header, Collections.unmodifiableList(Arrays.asList(values)));
    }
}
