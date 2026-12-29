package com.ruoyi.system.utils;

import java.io.*;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import com.ruoyi.system.domain.CrmMarketResearch.*;
import com.ruoyi.system.domain.CrmMarketResearch.Record;
import com.ruoyi.system.service.CrmMarketResearchService;

/** Run scripts/check-market-research.ps1; no server or business database writes. */
public class CrmMarketResearchCheck
{
    public static void main(String[] args) throws Exception
    {
        try (var wb = source())
        {
            var parsed = CrmMarketResearchExcel.parse(wb, null);
            equal("调研A", parsed.taskName); equal(1, parsed.rows.size()); equal("0123", parsed.rows.get(0).values.get("f4"));
            equal("  原始内容  ", parsed.rows.get(0).values.get("f5"));
            equal("备注", parsed.fields.get(5).label); equal(false, parsed.fields.get(5).required);
            equal(List.of("是", "否"), parsed.fields.get(3).options);
            equal(List.of("缺少反馈不能为空"), CrmMarketResearchExcel.validate(parsed.fields, parsed.rows.get(0), true));
            equal(List.of(), CrmMarketResearchExcel.validate(parsed.fields, parsed.rows.get(0), false));
            parsed.rows.get(0).values.put("f3", "/");
            check(CrmMarketResearchExcel.validate(parsed.fields, parsed.rows.get(0), false).get(0).contains("不在枚举"));
            parsed.rows.get(0).values.put("f3", "是");
            Task task = new Task(); task.name = parsed.taskName; task.fields = parsed.fields;
            try (var built = CrmMarketResearchExcel.workbook(task, parsed.rows))
            {
                var bytes = new ByteArrayOutputStream(); built.write(bytes);
                try (var loaded = new XSSFWorkbook(new ByteArrayInputStream(bytes.toByteArray())))
                {
                    Sheet sheet = loaded.getSheetAt(0);
                    equal("General", sheet.getColumnStyle(5).getDataFormatString()); equal("@", sheet.getColumnStyle(4).getDataFormatString());
                    equal(CellType.STRING, sheet.getRow(1).getCell(4).getCellType());
                    equal("0123", sheet.getRow(1).getCell(4).getStringCellValue());
                    equal("备注", sheet.getRow(0).getCell(5).getStringCellValue());
                    sheet.getRow(1).getCell(5).setCellFormula("SUM(1,2)+4");
                    equal(7.0, loaded.getCreationHelper().createFormulaEvaluator().evaluate(sheet.getRow(1).getCell(5)).getNumberValue());
                    var imported = CrmMarketResearchExcel.parse(loaded,task.fields);
                    equal(parsed.rows.get(0).values.get("f4"),imported.rows.get(0).values.get("f4"));
                    equal(List.of("是", "否"), imported.fields.get(3).options);
                    sheet.getRow(1).getCell(3).setCellValue("粘贴非法值");
                    check(CrmMarketResearchExcel.validate(CrmMarketResearchExcel.parse(loaded,task.fields).fields,
                        CrmMarketResearchExcel.parse(loaded,task.fields).rows.get(0),false).get(0).contains("不在枚举"));
                    sheet.getRow(0).getCell(5).setCellValue("备注（非必填）");
                    fails(() -> CrmMarketResearchExcel.parse(loaded,task.fields),"非必填标记");
                }
            }
            wb.getSheetAt(0).getRow(0).getCell(5).setCellValue("任务名称（非必填）");
            fails(() -> CrmMarketResearchExcel.parse(wb,null),"重复表头");
        }
        for (String reference : List.of("'辅助表'!$A$1:$A$2", "候选值"))
        {
            try (var wb = source())
            {
                Sheet options = wb.createSheet("辅助表"); options.createRow(0).createCell(0).setCellValue("甲"); options.createRow(1).createCell(0).setCellValue("乙");
                var name = wb.createName(); name.setNameName("候选值"); name.setRefersToFormula("'辅助表'!$A$1:$A$2");
                dropdown(wb.getSheetAt(0),4,reference,2);
                equal(List.of("甲", "乙"),CrmMarketResearchExcel.parse(wb,null).fields.get(4).options);
            }
        }
        try (var wb = source())
        {
            dropdown(wb.getSheetAt(0),3,"\"另一选项,其他\"",3);
            fails(() -> CrmMarketResearchExcel.parse(wb,null),"枚举规则冲突");
        }
        for (String complex : List.of("INDIRECT(A1)", "'[other.xlsx]Sheet1'!$A$1:$A$2"))
            try (var wb = source()) { dropdown(wb.getSheetAt(0),4,complex,1); fails(() -> CrmMarketResearchExcel.parse(wb,null), complex.startsWith("INDIRECT") ? "无法解析" : "外部"); }
        try (var wb = source())
        {
            wb.getSheetAt(0).getRow(0).getCell(0).setCellValue("任务名称(非必填)");
            fails(() -> CrmMarketResearchExcel.parse(wb,null),"主键字段不能");
        }
        try (var wb = source())
        {
            Sheet other = wb.createSheet("另一业务表"); Row header = other.createRow(0);
            for (int c=0;c<3;c++) header.createCell(c).setCellValue(wb.getSheetAt(0).getRow(0).getCell(c).getStringCellValue());
            fails(() -> CrmMarketResearchExcel.parse(wb,null),"恰有一张");
        }
        datesAndNumbers(); periods(); analysis();
        System.out.println("PASS market research: POI schemas, optional markers, explicit/area/name enums, conflicts/external rules, zeros, literal strings, workbook roundtrip, invalid pasted enums, date/number types, periods and deduplication");
    }

    private static XSSFWorkbook source()
    {
        var wb = new XSSFWorkbook(); Sheet sheet=wb.createSheet("调研"); Row header=sheet.createRow(0),row=sheet.createRow(1);
        String[] labels={"任务名称","客户经理","机构名称","是否联系","机构编号","备注（非必填）","缺少反馈"};
        String[] values={"调研A","测试经理","潜在机构","是","0123","  原始内容  ",""};
        for(int c=0;c<labels.length;c++){header.createCell(c).setCellValue(labels[c]);row.createCell(c).setCellValue(values[c]);}
        var helper=sheet.getDataValidationHelper(); sheet.addValidationData(helper.createValidation(helper.createExplicitListConstraint(new String[]{"是","否"}),new CellRangeAddressList(1,100,3,3)));
        return wb;
    }

    private static void dropdown(Sheet sheet,int column,String formula,int row)
    {
        var helper=sheet.getDataValidationHelper(); sheet.addValidationData(helper.createValidation(helper.createFormulaListConstraint(formula),new CellRangeAddressList(row,row,column,column)));
    }

    private static void datesAndNumbers() throws Exception
    {
        try(var wb=source())
        {
            var parsed=CrmMarketResearchExcel.parse(wb,null); Task task=new Task(); task.name=parsed.taskName; task.fields=parsed.fields;
            task.fields.get(5).type="date"; task.fields.get(5).label="跟进日期"; task.fields.get(6).type="number";
            Record row=parsed.rows.get(0); row.values.put("f5",""); row.values.put("f6","12.50");
            try(var exported=CrmMarketResearchExcel.workbook(task,List.of(row)))
            {
                var sheet=exported.getSheetAt(0); equal("yyyy-mm-dd",sheet.getColumnStyle(5).getDataFormatString());
                equal("yyyy-mm-dd",sheet.getRow(1).getCell(5).getCellStyle().getDataFormatString());
                equal(CellType.NUMERIC,sheet.getRow(1).getCell(6).getCellType());
                for(String value:List.of("2024/2/29 9:10:11","2024-02-29","2024年2月29日"))
                {
                    sheet.getRow(1).getCell(5).setCellValue(value);
                    var imported=CrmMarketResearchExcel.parse(exported,task.fields); check(imported.errors.isEmpty());
                    check(imported.rows.get(0).values.get("f5").startsWith("2024-02-29"));
                    if(value.contains("9:10")) check(imported.rows.get(0).values.get("f5").contains("09:10:11"));
                }
                sheet.getRow(1).getCell(5).setCellFormula("DATE(2024,2,29)+TIME(9,10,11)");
                exported.getCreationHelper().createFormulaEvaluator().evaluateAll();
                check(CrmMarketResearchExcel.parse(exported,task.fields).rows.get(0).values.get("f5").contains("09:10:11"));
                sheet.getRow(1).getCell(5).removeFormula(); sheet.getRow(1).getCell(5).setCellValue("2026-02-29");
                check(CrmMarketResearchExcel.parse(exported,task.fields).errors.get(0).contains("第2行"));
            }
        }
    }

    private static void periods()
    {
        var today = java.time.LocalDate.of(2027,1,1);
        equal(true,CrmMarketResearchService.inPeriod(null,"all",today,2026));
        equal(false,CrmMarketResearchService.inPeriod(null,"year",today,2026));
        equal(true,CrmMarketResearchService.inPeriod(com.ruoyi.common.utils.poi.CrmExcelDates.parse("2026-12-25 00:00:00","下发"),"week",today,2026));
        equal(true,CrmMarketResearchService.inPeriod(com.ruoyi.common.utils.poi.CrmExcelDates.parse("2026-12-31 23:59:59","下发"),"week",today,2026));
        equal(false,CrmMarketResearchService.inPeriod(com.ruoyi.common.utils.poi.CrmExcelDates.parse("2027-01-01 00:00:00","下发"),"week",today,2026));
        equal(false,CrmMarketResearchService.inPeriod(com.ruoyi.common.utils.poi.CrmExcelDates.parse("2026-12-24 23:59:59","下发"),"week",today,2026));
        equal(false,CrmMarketResearchService.inPeriod(com.ruoyi.common.utils.poi.CrmExcelDates.parse("2026-12-31","下发"),"month",today,2026));
        equal(true,CrmMarketResearchService.inPeriod(com.ruoyi.common.utils.poi.CrmExcelDates.parse("2026-12-31","下发"),"year",today,2026));
        equal(true,CrmMarketResearchService.inPeriod(java.sql.Date.valueOf("2027-01-01"),"month",today,2026));
        var rows=List.<Map<String,Object>>of(Map.of("taskId",1,"responsibleUserId",2,"institutionName","机构A"),Map.of("taskId",1,"responsibleUserId",3,"institutionName","机构A"),Map.of("taskId",2,"responsibleUserId",2,"institutionName","机构B"));
        var summary=CrmMarketResearchService.summarize(rows);
        equal(2L,summary.get("taskCount"));equal(2L,summary.get("managerCount"));equal(2L,summary.get("customerCount"));equal(3,summary.get("recordCount"));
    }

    private static void equal(Object expected,Object actual){if(!Objects.equals(expected,actual))throw new AssertionError("expected="+expected+", actual="+actual);}

    private static void analysis() throws Exception
    {
        Field done = new Field(); done.id="f3"; done.label="是否完成调研"; done.options=List.of("是","否","待确认");
        Field result = new Field(); result.id="f4"; result.label="是否参会"; result.options=List.of("是","否","待确认");
        Field note = new Field(); note.id="f5"; note.label="备注";
        Task task = new Task(); task.id=1L; task.name="培训"; task.status="进行中"; task.fields=List.of(done,result,note);
        Analysis config=CrmMarketResearchAnalysis.recommend(task.fields);
        equal("field",config.completionMode); equal("f3",config.completionField); equal(1,config.metrics.size());
        equal("distribution",config.metrics.get(0).kind); equal(false,config.metrics.get(0).completedOnly);
        CrmMarketResearchAnalysis.validate(task.fields,config); task.analysis=config;
        Record row=new Record(); row.values.put("f3","待确认");
        equal("未完成",CrmMarketResearchAnalysis.completion(task,row));
        row.values.put("f3","否"); equal("未完成",CrmMarketResearchAnalysis.completion(task,row));
        row.values.put("f3","是"); equal("未完成",CrmMarketResearchAnalysis.completion(task,row)); row.completed=true; equal("已完成",CrmMarketResearchAnalysis.completion(task,row));
        config.incompleteValues=List.of("是"); fails(()->CrmMarketResearchAnalysis.validate(task.fields,config),"重叠"); config.incompleteValues=List.of("否");
        config.completedValues=List.of("非法"); fails(()->CrmMarketResearchAnalysis.validate(task.fields,config),"枚举"); config.completedValues=List.of("是");
        AnalysisMetric count=new AnalysisMetric(); count.label="愿意参会"; count.fieldId="f4"; count.values=List.of("是"); count.completedOnly=true;
        config.metrics.add(count); CrmMarketResearchAnalysis.validate(task.fields,config);
        var rows=List.<Map<String,Object>>of(
            Map.of("responsibleUserId",2L,"serviceManager","甲","institutionName","机构A","completionStatus","已完成","f4","是"),
            Map.of("responsibleUserId",3L,"serviceManager","乙","institutionName","机构A","completionStatus","已完成","f4","是"),
            Map.of("responsibleUserId",2L,"serviceManager","甲","institutionName","机构B","completionStatus","未确认","f4","是"),
            Map.of("responsibleUserId",2L,"serviceManager","甲","institutionName","机构C","completionStatus","未完成","f4","待确认"));
        Map<String,Object> summary=CrmMarketResearchAnalysis.summary(task,rows);
        equal(4,summary.get("recordCount")); equal(2L,summary.get("completedCount")); equal(1L,summary.get("unknownCount")); equal(null,summary.get("completionRate"));
        var metrics=(List<Map<String,Object>>)summary.get("metrics"); equal(1L,metrics.get(1).get("count")); equal(2,metrics.get(1).get("scopeCount"));
        equal(true,CrmMarketResearchAnalysis.matches(rows.get(0),count,null,false)); equal(false,CrmMarketResearchAnalysis.matches(rows.get(2),count,null,false));
        equal(true,CrmMarketResearchAnalysis.matches(rows.get(3),config.metrics.get(0),"待确认",true));
        equal(false,CrmMarketResearchAnalysis.matches(rows.get(3),config.metrics.get(0),"否",true));
        equal(true,CrmMarketResearchAnalysis.matches(Map.of("f4","  "),config.metrics.get(0),"",true));
        var http=tools.jackson.databind.json.JsonMapper.builder().build();
        String serialized=http.writeValueAsString(com.ruoyi.common.core.domain.AjaxResult.success(summary));
        check(http.readTree(serialized).path("data").path("completionRate").isNull());
        check(http.readTree(serialized).path("data").path("metrics").get(1).path("count").isNumber());
        task.analysis=com.alibaba.fastjson2.JSON.parseObject(com.alibaba.fastjson2.JSON.toJSONString(config),Analysis.class);
        equal(serialized,http.writeValueAsString(com.ruoyi.common.core.domain.AjaxResult.success(CrmMarketResearchAnalysis.summary(task,rows))));
        config.completionMode="manual"; task.analysis=config; row.completed=null;
        equal("未完成",CrmMarketResearchAnalysis.completion(task,row)); row.completed=false;
        equal("未完成",CrmMarketResearchAnalysis.completion(task,row)); row.completed=true;
        equal("已完成",CrmMarketResearchAnalysis.completion(task,row));
        config.metrics=List.of(); summary=CrmMarketResearchAnalysis.summary(task,rows.subList(0,2)); equal(100.0,summary.get("completionRate"));
        config.completionMode="none"; equal("已完成",CrmMarketResearchAnalysis.completion(task,row));
        equal(null,CrmMarketResearchAnalysis.summary(task,rows).get("completionRate"));
        equal("manual",CrmMarketResearchAnalysis.recommend(List.of(result,note)).completionMode);
        count.fieldId="otherTask"; config.metrics=List.of(count); fails(()->CrmMarketResearchAnalysis.validate(task.fields,config),"不属于");
        System.out.println("PASS task analysis: recommendations, exact matching, two completion states independent of legacy analysis, institution dedup, completed-only scope, null rate and Jackson3/cache roundtrip");
    }
    private static void check(boolean value){if(!value)throw new AssertionError();}
    private static void fails(Runnable action,String expected){try{action.run();throw new AssertionError("Expected "+expected);}catch(RuntimeException error){if(!Objects.toString(error.getMessage(),"").contains(expected))throw new AssertionError(error);}}
}
