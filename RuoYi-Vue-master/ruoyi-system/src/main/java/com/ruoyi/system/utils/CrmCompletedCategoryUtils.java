package com.ruoyi.system.utils;

/** “已完成”开票/回款分类的统一业务口径。 */
public final class CrmCompletedCategoryUtils
{
    public static final String STANDARD_MAINTENANCE = "标准维护";
    public static final String SYSTEM_UPGRADE = "制度升级";
    public static final String FILE_EXCHANGE = "文件交换";
    public static final String BUSINESS_PAYMENT = "商务款项";
    public static final String PROJECT_FINAL_PAYMENT = "项目尾款";

    public static final String MAINTENANCE_MAJOR = "维护类";
    public static final String BUSINESS_MAJOR = "商务类";
    public static final String PROJECT_MAJOR = "项目类";

    private CrmCompletedCategoryUtils()
    {
    }

    /** 看板展示口径；不改变模板和导入接受的原始分类。异常值保留独立入口。 */
    public static String displayCategory(String raw)
    {
        String category = normalize(raw);
        if (category == null) return "异常分类：" + (raw == null || raw.isBlank() ? "未填写" : raw.trim());
        return switch (category)
        {
            case FILE_EXCHANGE -> STANDARD_MAINTENANCE;
            case BUSINESS_PAYMENT -> "商务款";
            default -> category;
        };
    }

    /**
     * 只接受模板定义的五种分类；空值和历史非法值返回 null，不再产生兜底分类。
     */
    public static String normalize(String raw)
    {
        if (raw == null) return null;
        String value = raw.trim();
        return switch (value)
        {
            case STANDARD_MAINTENANCE -> STANDARD_MAINTENANCE;
            case SYSTEM_UPGRADE -> SYSTEM_UPGRADE;
            case FILE_EXCHANGE -> FILE_EXCHANGE;
            case BUSINESS_PAYMENT -> BUSINESS_PAYMENT;
            case PROJECT_FINAL_PAYMENT -> PROJECT_FINAL_PAYMENT;
            default -> null;
        };
    }

    /** 文件交换与商务款项均归入商务类。 */
    public static String majorCategory(String category)
    {
        return switch (category == null ? "" : category)
        {
            case STANDARD_MAINTENANCE, SYSTEM_UPGRADE -> MAINTENANCE_MAJOR;
            case FILE_EXCHANGE, BUSINESS_PAYMENT -> BUSINESS_MAJOR;
            case PROJECT_FINAL_PAYMENT -> PROJECT_MAJOR;
            default -> null;
        };
    }

    /** 兼容旧“已完成分析”页面的单层分类口径。 */
    public static String analysisCategory(String raw)
    {
        if (raw == null || raw.isEmpty()) return null;
        return FILE_EXCHANGE.equals(raw) || BUSINESS_PAYMENT.equals(raw) ? "非专职商务" : raw;
    }
}
