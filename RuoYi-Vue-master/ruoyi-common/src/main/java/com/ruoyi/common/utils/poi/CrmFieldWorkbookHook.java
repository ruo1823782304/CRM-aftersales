package com.ruoyi.common.utils.poi;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import java.util.Map;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/** 在原工作簿生成点发布事件，保持既有流式写出，不缓存或重新解析导出文件。 */
@Component
public final class CrmFieldWorkbookHook implements ApplicationContextAware
{
    private static volatile ApplicationEventPublisher publisher;

    @Override public void setApplicationContext(ApplicationContext context) { publisher = context; }

    public static void apply(Workbook workbook) { publish(new Export(workbook, null, null, Map.of())); }
    public static void apply(Workbook workbook, Sheet sheet) { publish(new Export(workbook, sheet, null, Map.of())); }
    public static void apply(Workbook workbook, String physicalTable, Map<String, String> headers) { publish(new Export(workbook, null, physicalTable, headers)); }

    public static void normalizeImport(Workbook workbook)
    {
        if (publisher != null) publisher.publishEvent(new Import(workbook));
    }

    public record Import(Workbook workbook) {}

    private static void publish(Export event)
    {
        if (publisher != null) publisher.publishEvent(event);
    }

    public record Export(Workbook workbook, Sheet sheet, String physicalTable, Map<String, String> headers) {}
}
