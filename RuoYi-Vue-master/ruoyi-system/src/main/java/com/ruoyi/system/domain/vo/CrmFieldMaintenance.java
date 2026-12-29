package com.ruoyi.system.domain.vo;

import java.util.ArrayList;
import java.util.List;

/** 字段目录只由服务端发布；客户端只能提交目录中的键。 */
public final class CrmFieldMaintenance
{
    private CrmFieldMaintenance() {}

    public static class Table
    {
        public String key;
        public String module;
        public String label;
        public String table;
        public String route;
        public String api;
        public String permission;
        public List<Field> fields = new ArrayList<>();
    }

    public static class Field
    {
        public String key;
        public String label;
        public String ruleKey;
        public String column;
        public List<String> excelLabels = new ArrayList<>();
        public List<String> sheetNames = new ArrayList<>();
        public boolean displayed = true;
        public String storage;
        public int length;
        public int precision;
        public int scale;
        public String format = "yyyy-MM-dd";
        public String type = "NONE";
        public List<Option> options = new ArrayList<>();
        public boolean required;
        public boolean requiredLocked;
        public boolean editable;
        /** 导出中提示不建议修改，不改变导入权限或锁定单元格。 */
        public boolean excelReadOnly;
        public List<String> excelEditableRoles = new ArrayList<>();
        public String reason;
        public String requirements;
        public List<String> writePaths = new ArrayList<>();
        public List<Target> targets = new ArrayList<>();
        public Rule configured;
    }

    public static class Target
    {
        public String table;
        public String column;
        public String label;
        /** JSON 数据只允许目录登记的顶层键，绝不按字段同名猜测。 */
        public String jsonKey;
        public String sheetType;
        public boolean required;
    }

    public static class Option
    {
        public String id;
        public String value;
        public Option() {}
        public Option(String id, String value) { this.id = id; this.value = value; }
    }

    public static class Rule
    {
        public String fieldKey;
        public String type = "NONE";
        public boolean required;
        public List<Option> options = new ArrayList<>();
    }

}
