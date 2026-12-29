package com.ruoyi.common.utils.poi;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.text.ParseException;
import java.time.YearMonth;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoField;
import java.time.ZoneId;
import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;

/** CRM 业务日期：宽容识别常见输入，严格校验日历，输出统一为年月日。 */
public final class CrmExcelDates
{
    private CrmExcelDates() {}
    public static final String FORMAT = "yyyy-MM-dd";
    public static final String EXCEL_FORMAT = "yyyy-mm-dd";
    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final Pattern CALENDAR_DATE = Pattern.compile(
            "([0-9]{4})[-/.年 ]([0-9]{1,2})[-/.月 ]([0-9]{1,2})日?(?:[ T].*)?");
    private static final DateTimeFormatter INPUT_FORMAT = new DateTimeFormatterBuilder()
        .appendPattern("uuuu-M-d")
        .optionalStart().appendLiteral(' ').appendPattern("H:m")
        .optionalStart().appendPattern(":s")
        .optionalStart().appendFraction(ChronoField.NANO_OF_SECOND, 1, 9, true).optionalEnd()
        .optionalEnd().optionalEnd()
        .toFormatter(java.util.Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);

    /** 区分日历上不存在的日期与格式错误，供各模块导入共用。 */
    public static void validateCalendarDate(String value, String fieldName)
    {
        Matcher match = CALENDAR_DATE.matcher(normalizeDateText(value));
        if (!match.matches()) return; // 格式错误仍由各入口按其支持的格式提示
        int year = Integer.parseInt(match.group(1));
        int month = Integer.parseInt(match.group(2));
        int day = Integer.parseInt(match.group(3));
        String reason;
        if (year == 0) reason = "年份应大于0";
        else if (month < 1 || month > 12) reason = "月份应为1至12月";
        else {
            int days = YearMonth.of(year, month).lengthOfMonth();
            if (day >= 1 && day <= days) return;
            reason = year + "年" + month + "月只有" + days + "天，日期应为1至" + days + "日";
        }
        throw new IllegalArgumentException("「" + fieldName + "」日期不存在：当前填写“" + value
                + "”，" + reason + "，请修改后重试");
    }

    /**
     * 解析日期单元格；非空但日期无效时抛出明确提示。空单元格返回 null。
     */
    public static Date read(Cell cell, String fieldName)
    {
        if (cell == null) return null;
        String location = "工作表“" + cell.getSheet().getSheetName() + "”第" + (cell.getRowIndex() + 1) + "行";
        CellType type;
        try {
            type = cell.getCellType() == CellType.FORMULA
                ? cell.getSheet().getWorkbook().getCreationHelper().createFormulaEvaluator().evaluateFormulaCell(cell)
                : cell.getCellType();
        } catch (RuntimeException e) {
            throw new IllegalArgumentException(location + "「" + fieldName + "」日期公式“" + cell.getCellFormula() + "”计算失败：" + e.getMessage(), e);
        }
        if (type == CellType.BLANK || type == CellType._NONE) return null;
        String input = type == CellType.STRING ? cell.getStringCellValue().trim()
            : new DataFormatter().formatCellValue(cell).trim();
        if (input.isEmpty()) return null;
        try {
            if (type == CellType.NUMERIC) {
                double serial = cell.getNumericCellValue();
                input = BigDecimal.valueOf(serial).stripTrailingZeros().toPlainString();
                if (!input.matches("[0-9]{8}")) {
                    var workbook = cell.getSheet().getWorkbook();
                    boolean use1904 = workbook instanceof Date1904Support support && support.isDate1904()
                        || workbook instanceof HSSFWorkbook hssf && hssf.getInternalWorkbook().isUsing1904DateWindowing();
                    if (!DateUtil.isValidExcelDate(serial) || serial >= (use1904 ? 2957004 : 2958466))
                        throw new IllegalArgumentException("「" + fieldName + "」日期超出Excel支持范围：当前填写“" + input + "”");
                    return DateUtil.getJavaDate(serial, use1904, java.util.TimeZone.getTimeZone(ZONE));
                }
            }
            if (type == CellType.STRING || type == CellType.NUMERIC) {
                return parse(input, fieldName);
            }
            throw new ParseException("不是日期或日期文本", 0);
        } catch (ParseException e) {
            throw new IllegalArgumentException(location + "「" + fieldName + "」日期格式不正确：当前填写“" + input
                + "”，支持Excel日期、2026-10-28、2026.10.28、2026/10/28、20261028等格式", e);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(location + e.getMessage(), e);
        }
    }

    private static String normalizeDateText(String value)
    {
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFKC).trim().replace('−', '-')
            .replaceAll("\\s*([-/.年月])\\s*", "$1").replaceAll("\\s+", " ")
            .replaceFirst("^([0-9]{4})[-/.年 ]([0-9]{1,2})[-/.月 ]([0-9]{1,2})日?", "$1-$2-$3");
        return normalized.matches("[0-9]{8}") ? normalized.substring(0, 4) + "-" + normalized.substring(4, 6) + "-" + normalized.substring(6) : normalized;
    }

    /** 只规范显示格式，不删掉原始时间精度；所有解析均使用 CRM 时区。 */
    public static Date parse(String input, String fieldName)
    {
        if (input == null || input.isBlank()) return null;
        validateCalendarDate(input, fieldName);
        String normalized = normalizeDateText(input);
        try
        {
            var parsed = INPUT_FORMAT.parseBest(normalized.replace('T', ' '), LocalDateTime::from, LocalDate::from);
            return Date.from(parsed instanceof LocalDateTime time ? time.atZone(ZONE).toInstant()
                : ((LocalDate) parsed).atStartOfDay(ZONE).toInstant());
        }
        catch (java.time.format.DateTimeParseException ignored) { }
        try
        {
            return Date.from(java.time.OffsetDateTime.parse(normalized.replace(' ', 'T')).toInstant());
        }
        catch (java.time.format.DateTimeParseException ignored) { }
        throw new IllegalArgumentException("「" + fieldName + "」日期格式不正确：当前填写“" + input
            + "”，支持年月日、带时分秒、Excel日期及常见日期分隔符");
    }

    public static String format(Date value)
    {
        if (value == null) return null;
        return value instanceof java.sql.Date date ? date.toLocalDate().toString()
            : java.time.Instant.ofEpochMilli(value.getTime()).atZone(ZONE).toLocalDate().toString();
    }

    /** 当前台账预计日期以上海日历日比较，保留原时分秒；实际日期和历史实绩不调用。 */
    public static Date requireNotPast(Date value, String fieldName)
    {
        return requireNotPast(value, fieldName, LocalDate.now(ZONE));
    }

    public static Date requireNotPast(Date value, String fieldName, LocalDate today)
    {
        if (value != null && LocalDate.parse(format(value)).isBefore(today))
            throw new IllegalArgumentException("「" + fieldName + "」不能早于当天（" + today + "，当天可选），当前填写“" + format(value) + "”");
        return value;
    }

    public static void write(Cell cell, Date value)
    {
        cell.setCellValue(value instanceof java.sql.Date date ? date.toLocalDate().atStartOfDay()
            : java.time.Instant.ofEpochMilli(value.getTime()).atZone(ZONE).toLocalDateTime());
    }

    /** 自定义工作簿按已声明日期列调用；空白列和已有单元格都设置日期格式。 */
    public static void styleColumn(Sheet sheet, int column, int headerRow)
    {
        Workbook workbook = sheet.getWorkbook();
        java.util.Map<Short, CellStyle> styles = new java.util.HashMap<>();
        java.util.function.Function<CellStyle, CellStyle> dateStyle = original -> styles.computeIfAbsent(original.getIndex(), key -> {
            CellStyle style = workbook.createCellStyle();
            style.cloneStyleFrom(original);
            style.setDataFormat(workbook.createDataFormat().getFormat(EXCEL_FORMAT));
            return style;
        });
        CellStyle original = sheet.getColumnStyle(column);
        sheet.setDefaultColumnStyle(column, dateStyle.apply(original == null ? workbook.getCellStyleAt(0) : original));
        for (Row row : sheet)
        {
            if (row.getRowNum() <= headerRow) continue;
            Cell cell = row.getCell(column);
            if (cell == null) continue;
            if (cell.getCellType() == CellType.STRING && !cell.getStringCellValue().isBlank())
                write(cell, read(cell, sheet.getRow(headerRow).getCell(column).getStringCellValue()));
            cell.setCellStyle(dateStyle.apply(cell.getCellStyle()));
        }
    }
}
