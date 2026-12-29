package com.ruoyi.system.domain;

import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 市场调研任务规则及反馈；动态字段ID不随标题变化。 */
public final class CrmMarketResearch
{
    private CrmMarketResearch() { }

    public static class Field
    {
        public String id;
        public String label;
        public boolean required;
        public String type = "text";
        public List<String> options = new ArrayList<>();
    }

    public static class Task
    {
        public Long id;
        public String name;
        public String displayName;
        public String rulesJson;
        public String rulesVersion;
        public String analysisJson;
        public Analysis analysis;
        public Analysis recommendedAnalysis;
        public boolean canConfigureAnalysis;
        public int recordCount;
        public long completedCount;
        public String status;
        public Long deptId;
        public String requestKey;
        public String createBy;
        public Date createTime;
        public List<Field> fields = new ArrayList<>();
    }

    public static class Record
    {
        public Long id;
        public Long taskId;
        public String taskName;
        public Long responsibleUserId;
        public String serviceManager;
        public String institutionName;
        public String valuesJson;
        public String rulesVersion;
        public Date dispatchedAt;
        public String createBy;
        public Date createTime;
        public String updateBy;
        public Date updateTime;
        public String batchKey;
        public Boolean completed;
        public String completionStatus;
        public Map<String, String> values = new LinkedHashMap<>();
        public int excelRow;
    }

    public static class Preview
    {
        public String token;
        public Long appendTaskId;
        public String rulesVersion;
        public String taskName;
        public String sheet;
        public Analysis analysis;
        public List<Field> fields = new ArrayList<>();
        public List<Record> rows = new ArrayList<>();
        public List<String> errors = new ArrayList<>();
    }

    public static class Analysis
    {
        public String version;
        public String completionMode = "none";
        public String completionField;
        public List<String> completedValues = new ArrayList<>();
        public List<String> incompleteValues = new ArrayList<>();
        public List<AnalysisMetric> metrics = new ArrayList<>();
    }

    public static class AnalysisMetric
    {
        public String label;
        public String fieldId;
        public String kind = "count";
        public List<String> values = new ArrayList<>();
        public boolean completedOnly;
    }

    public static class Confirmation
    {
        public String token;
        public Analysis analysis;
    }

    public static class Rules
    {
        public String version;
        public List<Field> fields = new ArrayList<>();
    }

    public static class Completion
    {
        public List<Long> ids = new ArrayList<>();
        public String status;
        public boolean force;
    }
}
