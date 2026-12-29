package com.ruoyi.system.utils;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Set;
import com.ruoyi.system.domain.vo.CrmFieldMaintenance.Field;
import com.ruoyi.system.domain.vo.CrmFieldMaintenance.Option;
import com.ruoyi.system.domain.vo.CrmFieldMaintenance.Rule;

/** 无数据库依赖，页面提示、历史检查和写入校验共用的规则。 */
public final class CrmFieldRuleValidator
{
    private CrmFieldRuleValidator() {}

    public static String text(Object value)
    {
        return value == null ? "" : String.valueOf(value);
    }

    public static String definition(Field field, Rule rule)
    {
        if (!field.editable) return field.label + "受系统保护：" + field.reason;
        if (rule == null || rule.type == null || rule.options == null) return "字段规则不完整";
        if (!Set.of("NONE", "ENUM", "AMOUNT", "DATE").contains(rule.type)) return "请选择有效限制类型";
        if (field.requiredLocked && rule.required != field.required) return field.label + "的必填要求受业务规则保护";
        if ("DATE".equals(field.storage) && !Set.of("DATE", "NONE").contains(rule.type))
            return field.label + "是日期字段，只能使用时间或不限制";
        if ("AMOUNT".equals(field.storage) && !Set.of("AMOUNT", "NONE").contains(rule.type))
            return field.label + "必须保留数据库数字类型";
        if ("INTEGER".equals(field.storage) && !Set.of("AMOUNT", "ENUM", "NONE").contains(rule.type))
            return field.label + "必须保留数据库整数类型";
        if ("ENUM".equals(rule.type))
        {
            if (rule.options.isEmpty()) return field.label + "至少需要一个固定选项";
            Set<String> ids = new HashSet<>();
            Set<String> values = new HashSet<>();
            for (Option option : rule.options)
            {
                if (option == null || option.id == null || !option.id.matches("[A-Za-z0-9_-]{1,80}")
                    || !ids.add(option.id)) return "选项标识缺失或重复，请重新加载后编辑";
                if (option.value == null || option.value.isBlank() || !option.value.equals(option.value.strip())
                    || option.value.codePoints().anyMatch(Character::isISOControl)) return "固定选项不能为空或包含首尾空格、控制字符";
                if (!values.add(option.value)) return "固定选项不能重复";
                if (field.length > 0 && option.value.codePointCount(0, option.value.length()) > field.length)
                    return field.label + "的选项超出数据库长度限制";
                if ("INTEGER".equals(field.storage) && !option.value.matches("-?(0|[1-9][0-9]*)"))
                    return field.label + "的选项只能是整数";
            }
        }
        else if (!rule.options.isEmpty()) return "非固定选项类型不能携带选项列表";
        return null;
    }

    public static String validate(Field field, Rule rule, Object raw)
    {
        String value = text(raw);
        if (value.isBlank()) return rule.required ? field.label + "不能为空" : null;
        if (field.length > 0 && value.codePointCount(0, value.length()) > field.length)
            return field.label + "超出数据库长度限制";
        if ("ENUM".equals(rule.type)
            && rule.options.stream().noneMatch(option -> option.value.equals(value)))
            return field.label + "不在允许的固定选项中";
        if ("AMOUNT".equals(rule.type))
        {
            try
            {
                if (!value.matches("-?[0-9]+(?:\\.[0-9]+)?")) return field.label + "请填写金额数字";
                BigDecimal amount = new BigDecimal(value);
                int scale = field.scale;
                if (Math.max(0, amount.stripTrailingZeros().scale()) > scale)
                    return field.label + "最多保留" + scale + "位小数";
                if (field.precision > 0 && amount.precision() - amount.scale() > field.precision - scale)
                    return field.label + "超出数据库金额范围";
            }
            catch (NumberFormatException e) { return field.label + "请填写有效金额"; }
        }
        if ("DATE".equals(rule.type))
        {
            // 原生日期已由原 DTO/Excel 解析器和数据库处理，不把 JDBC 毫秒显示当成额外文本输入。
            if ("DATE".equals(field.storage) && raw instanceof java.util.Date) return null;
            try
            {
                com.ruoyi.common.utils.poi.CrmExcelDates.parse(value, field.label);
            }
            catch (IllegalArgumentException e) { return e.getMessage(); }
        }
        return null;
    }
}
