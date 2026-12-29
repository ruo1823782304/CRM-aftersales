package com.ruoyi.agent;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipInputStream;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.ruoyi.common.exception.ServiceException;

@Component
class CrmAgentAssets {
    private static final int MAX_UPLOAD = 8 * 1024 * 1024;
    private static final int MAX_TEXT = 120_000;
    private static final Set<String> TYPES = Set.of("pdf", "docx", "xlsx", "pptx", "csv", "txt", "md");
    private static final Set<String> OFFICE = Set.of("docx", "xlsx", "pptx");
    private static final String GITHUB_API = "https://api.github.com";
    private static final java.util.regex.Pattern SKILL_HEADER = java.util.regex.Pattern.compile(
        "(?s)\\A\\uFEFF?---[ \\t]*\\R(.*?)\\R---[ \\t]*(?:\\R|\\z)");

    @Value("${crm.agent.attachment-dir:}")
    private String attachmentDir;
    @Value("${ruoyi.profile:}")
    private String publicFiles;
    @Value("${crm.agent.markitdown-command:}")
    private String converter;
    @Value("${crm.agent.skill-online:false}")
    private boolean online;

    record Upload(String name, byte[] bytes) {}
    record Skill(String name, String source, String revision, String instructions) {}

    Upload upload(MultipartFile file) {
        String raw = file.getOriginalFilename();
        String name = raw == null ? "" : raw.replace('\\', '/').replaceAll("^.*/", "").trim();
        if (name.length() > 240 || name.chars().anyMatch(Character::isISOControl)
            || !TYPES.contains(suffix(name)) || file.isEmpty() || file.getSize() > MAX_UPLOAD) {
            throw new ServiceException("请选择支持的非空文件，单个文件不能超过 8 MB");
        }
        try {
            byte[] bytes = file.getBytes();
            String type = suffix(name);
            if (OFFICE.contains(type)) validateArchive(type, bytes);
            if ("pdf".equals(type) && (bytes.length < 5 ||
                !"%PDF-".equals(new String(bytes, 0, 5, StandardCharsets.US_ASCII)))) {
                throw new ServiceException("文件内容与 PDF 类型不一致");
            }
            return new Upload(name, bytes);
        } catch (IOException ex) {
            throw new ServiceException("读取上传文件失败");
        }
    }

    private static void validateArchive(String type, byte[] bytes) throws IOException {
        String mainEntry = switch (type) {
            case "docx" -> "word/document.xml";
            case "xlsx" -> "xl/workbook.xml";
            case "pptx" -> "ppt/presentation.xml";
            default -> throw new IllegalArgumentException();
        };
        int total = 0;
        int count = 0;
        boolean found = false;
        try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            byte[] buffer = new byte[8192];
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                String lower = name.toLowerCase(Locale.ROOT);
                if (++count > 3000 || name.startsWith("/") || name.contains("../") || name.contains("\\")
                    || lower.contains("vbaproject") || lower.contains("/embeddings/") || lower.contains("/activex/")) {
                    throw new ServiceException("Office 文件包含不允许的内容");
                }
                found |= name.equals(mainEntry);
                ByteArrayOutputStream relations = lower.endsWith(".rels") ? new ByteArrayOutputStream() : null;
                int read;
                while ((read = zip.read(buffer)) != -1) {
                    total += read;
                    if (total > 48 * 1024 * 1024) throw new ServiceException("Office 文件解压体积过大");
                    if (relations != null) {
                        if (relations.size() + read > 500_000) throw new ServiceException("Office 文件关系定义过大");
                        relations.write(buffer, 0, read);
                    }
                }
                if (relations != null && relations.toString(StandardCharsets.UTF_8).matches(
                    "(?is).*TargetMode\\s*=\\s*['\"]External['\"].*")) {
                    throw new ServiceException("请移除 Office 文件中的外部链接后再上传");
                }
            }
        }
        if (!found) throw new ServiceException("文件内容与 Office 类型不一致");
    }

    private Path directory() throws IOException {
        if (attachmentDir.isBlank()) throw new ServiceException("请配置 AI 附件独立存储目录");
        Path target = Path.of(attachmentDir).toAbsolutePath().normalize();
        if (publicFiles != null && !publicFiles.isBlank()) {
            Path published = Path.of(publicFiles).toAbsolutePath().normalize();
            if (target.startsWith(published)) throw new ServiceException("AI 附件目录必须独立于公开文件目录");
            if (Files.exists(target) && Files.exists(published) && target.toRealPath().startsWith(published.toRealPath())) {
                throw new ServiceException("AI 附件目录必须独立于公开文件目录");
            }
        }
        return Files.createDirectories(target);
    }

    private Path path(String key) throws IOException {
        if (!UUID.fromString(key).toString().equals(key)) throw new ServiceException("附件存储标识无效");
        return directory().resolve(key);
    }

    void store(String key, byte[] data) {
        try {
            Files.write(path(key), data, java.nio.file.StandardOpenOption.CREATE_NEW);
        } catch (IOException ex) {
            throw new ServiceException("AI 附件保存失败");
        }
    }

    byte[] read(String key) {
        try {
            return Files.readAllBytes(path(key));
        } catch (IOException ex) {
            throw new ServiceException("附件已到期或暂不可用");
        }
    }

    boolean purge(String key) {
        try {
            Files.deleteIfExists(path(key));
            return true;
        } catch (IOException | ServiceException ex) {
            return false;
        }
    }

    void sweepStaleFiles() {
        if (attachmentDir.isBlank()) return;
        try (var files = Files.list(directory())) {
            Instant now = Instant.now();
            for (var iterator = files.iterator(); iterator.hasNext();) {
                Path file = iterator.next();
                String name = file.getFileName().toString();
                boolean conversion = name.startsWith("convert-") && (name.endsWith(".pdf") || name.endsWith(".pptx") || name.endsWith(".txt"));
                if (!conversion && !name.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")) continue;
                if (Files.isRegularFile(file, java.nio.file.LinkOption.NOFOLLOW_LINKS)
                    && Files.getLastModifiedTime(file).toInstant().isBefore(now.minus(Duration.ofHours(conversion ? 1 : 73)))) {
                    Files.deleteIfExists(file);
                }
            }
        } catch (IOException | ServiceException ex) {
            // A later pass retries filesystem cleanup independently of the Agent queue.
        }
    }

    JSONObject extract(String name, byte[] bytes, int offset) {
        String type = suffix(name);
        String text;
        try {
            text = switch (type) {
                case "txt", "md", "csv" -> new String(bytes, StandardCharsets.UTF_8);
                case "docx" -> wordText(bytes);
                case "xlsx" -> workbookText(bytes);
                case "pdf", "pptx" -> convert(type, bytes);
                default -> throw new ServiceException("文件类型不支持分析");
            };
        } catch (IOException ex) {
            throw new ServiceException("附件内容提取失败");
        }
        if (text.isBlank()) throw new ServiceException("附件没有可提取文本，扫描件需先做 OCR");
        int start = Math.max(0, Math.min(offset, Math.min(text.length(), MAX_TEXT)));
        int end = Math.min(start + 10000, Math.min(text.length(), MAX_TEXT));
        return JSONObject.of("file", name, "text", text.substring(start, end), "offset", start,
            "next_offset", end, "has_more", end < Math.min(text.length(), MAX_TEXT), "truncated", text.length() >= MAX_TEXT);
    }

    private static String wordText(byte[] bytes) throws IOException {
        try (var doc = new XWPFDocument(new ByteArrayInputStream(bytes));
             var extractor = new org.apache.poi.xwpf.extractor.XWPFWordExtractor(doc)) {
            return extractor.getText();
        }
    }

    private static String workbookText(byte[] bytes) throws IOException {
        try (var book = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            StringBuilder result = new StringBuilder();
            DataFormatter formatter = new DataFormatter();
            for (var sheet : book) {
                result.append("\n工作表 ").append(sheet.getSheetName()).append('\n');
                for (var row : sheet) {
                    result.append("第 ").append(row.getRowNum() + 1).append(" 行 ");
                    for (var cell : row) {
                        result.append(cell.getAddress().formatAsString()).append('=');
                        if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.FORMULA) {
                            result.append(switch (cell.getCachedFormulaResultType()) {
                                case NUMERIC -> formatter.formatRawCellContents(cell.getNumericCellValue(),
                                    cell.getCellStyle().getDataFormat(), cell.getCellStyle().getDataFormatString());
                                case STRING -> cell.getStringCellValue();
                                case BOOLEAN -> cell.getBooleanCellValue();
                                default -> "";
                            });
                        } else {
                            result.append(formatter.formatCellValue(cell));
                        }
                        result.append('\t');
                    }
                    result.append('\n');
                    if (result.length() >= MAX_TEXT) return result.substring(0, MAX_TEXT);
                }
            }
            return result.toString();
        }
    }

    JSONObject readWorkbook(String name, byte[] bytes, JSONObject args) {
        if (!"xlsx".equals(suffix(name))) throw new ServiceException("结构化对账需要 XLSX 附件");
        try (var book = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            String sheetName = args.getString("sheet", "");
            if (sheetName.isBlank()) {
                var sheets = new ArrayList<JSONObject>();
                for (var sheet : book) sheets.add(JSONObject.of("工作表", sheet.getSheetName(), "末行", sheet.getLastRowNum() + 1));
                return JSONObject.of("file", name, "sheets", sheets, "说明", "请指定工作表、表头行及第一条数据行，说明行不能当作数据。");
            }
            var sheet = book.getSheet(sheetName);
            int headerRow = args.getIntValue("header_row", 1), dataRow = args.getIntValue("data_row", headerRow + 1);
            if (sheet == null || headerRow < 1 || dataRow <= headerRow || dataRow > 1_048_576) throw new ServiceException("工作表或表头、起始行无效");
            var header = sheet.getRow(headerRow - 1);
            if (header == null || header.getLastCellNum() <= 0 || header.getLastCellNum() > 100) throw new ServiceException("表头为空或超过 100 列，请整理附件后核对");
            DataFormatter formatter = new DataFormatter(Locale.CHINA);
            var columns = new ArrayList<String>();
            var dates = new java.util.HashSet<String>();
            if (args.getJSONArray("date_columns") != null) dates.addAll(args.getJSONArray("date_columns").toJavaList(String.class));
            for (int c = 0; c < header.getLastCellNum(); c++) {
                String label = formatter.formatCellValue(header.getCell(c)).strip();
                if (!label.isEmpty() && columns.contains(label)) throw new ServiceException("附件存在重复表头：" + label);
                if (label.equals("附件实际行号")) throw new ServiceException("附件表头不能使用保留名称：附件实际行号");
                columns.add(label);
                if (com.ruoyi.system.utils.CrmCompletedTemplateConfig.sheetTypes().stream()
                    .anyMatch(type -> com.ruoyi.system.utils.CrmCompletedTemplateConfig.isDateField(type, label))) dates.add(label);
            }
            var records = new ArrayList<JSONObject>();
            for (int r = dataRow - 1; r <= sheet.getLastRowNum(); r++) {
                var row = sheet.getRow(r);
                if (row == null) continue;
                var record = new JSONObject();
                for (int c = 0; c < columns.size(); c++) {
                    if (columns.get(c).isBlank()) continue;
                    var cell = row.getCell(c);
                    if (cell == null) continue;
                    if (cell instanceof org.apache.poi.xssf.usermodel.XSSFCell formulaCell
                        && cell.getCellType() == org.apache.poi.ss.usermodel.CellType.FORMULA && !formulaCell.getCTCell().isSetV()) {
                        throw new ServiceException("工作表「" + sheetName + "」第 " + (r + 1) + " 行「" + columns.get(c) + "」公式没有缓存结果，请先在 Excel 计算并保存");
                    }
                    String value = formatter.formatCellValue(cell);
                    var cellType = cell.getCellType() == org.apache.poi.ss.usermodel.CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
                    if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.FORMULA && cellType == org.apache.poi.ss.usermodel.CellType.STRING) value = cell.getStringCellValue();
                    if (cellType == org.apache.poi.ss.usermodel.CellType.BOOLEAN) value = Boolean.toString(cell.getBooleanCellValue());
                    if (cellType == org.apache.poi.ss.usermodel.CellType.ERROR) throw new ServiceException("工作表「" + sheetName + "」第 " + (r + 1) + " 行「" + columns.get(c) + "」单元格或公式结果错误");
                    if (cellType == org.apache.poi.ss.usermodel.CellType.NUMERIC && !dates.contains(columns.get(c))) {
                        value = org.apache.poi.ss.util.NumberToTextConverter.toText(cell.getNumericCellValue());
                    }
                    if (dates.contains(columns.get(c))) {
                        try {
                            value = com.ruoyi.common.utils.poi.CrmExcelDates.format(com.ruoyi.common.utils.poi.CrmExcelDates.read(cell, columns.get(c)));
                        } catch (IllegalArgumentException ex) {
                            throw new ServiceException("工作表「" + sheetName + "」第 " + (r + 1) + " 行：" + ex.getMessage());
                        }
                    }
                    if (value != null && value.length() > 2000) throw new ServiceException("附件单元格过长，请缩小核对字段");
                    if (value != null && !value.isBlank()) record.put(columns.get(c), value);
                }
                if (record.isEmpty()) continue;
                if (records.size() >= CrmAgentData.MAX_EVIDENCE_ROWS) throw new ServiceException("附件工作表超过 20000 条，请拆分后完整核对");
                record.put("附件实际行号", r + 1);
                records.add(record);
            }
            return JSONObject.of("file", name, "sheet", sheetName, "rows", records, "row_count", records.size(), "complete", true,
                "口径", "按指定表头和数据起始行读取全部非空记录；公式使用已有缓存值，不执行附件公式。");
        } catch (IOException ex) { throw new ServiceException("Excel 附件读取失败"); }
    }

    JSONObject sumWorkbookColumn(String name, byte[] bytes, JSONObject args) {
        String column = args.getString("column", "").toUpperCase(Locale.ROOT);
        String sheetName = args.getString("sheet", "");
        int from = args.getIntValue("from_row", 1);
        int to = args.getIntValue("to_row");
        if (!"xlsx".equals(suffix(name)) || !column.matches("[A-Z]{1,3}") || sheetName.isBlank()
            || from < 1 || to < from || to > 1_048_576 || to - from >= 50000) {
            throw new ServiceException("请提供 XLSX 工作表名、列字母和有效的行范围，单次最多 50000 行");
        }
        int index = org.apache.poi.ss.util.CellReference.convertColStringToIndex(column);
        if (index >= 16384) throw new ServiceException("Excel 列字母超出范围");
        try (var book = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            var sheet = book.getSheet(sheetName);
            if (sheet == null) throw new ServiceException("找不到指定工作表");
            BigDecimal sum = BigDecimal.ZERO;
            int numeric = 0;
            int nonNumeric = 0;
            for (int row = from - 1; row < to; row++) {
                var line = sheet.getRow(row);
                var cell = line == null ? null : line.getCell(index);
                if (cell == null) continue;
                var type = cell.getCellType() == org.apache.poi.ss.usermodel.CellType.FORMULA
                    ? cell.getCachedFormulaResultType() : cell.getCellType();
                if (type == org.apache.poi.ss.usermodel.CellType.NUMERIC && !org.apache.poi.ss.usermodel.DateUtil.isCellDateFormatted(cell)) {
                    sum = sum.add(BigDecimal.valueOf(cell.getNumericCellValue()));
                    numeric++;
                } else if (type != org.apache.poi.ss.usermodel.CellType.BLANK) {
                    nonNumeric++;
                }
            }
            return JSONObject.of("sheet", sheetName, "column", column, "from_row", from, "to_row", to,
                "numeric_cells", numeric, "non_numeric_cells", nonNumeric, "sum", sum);
        } catch (IOException ex) {
            throw new ServiceException("无法读取该 Excel 工作表");
        }
    }

    private String convert(String type, byte[] bytes) throws IOException {
        if (converter.isBlank()) throw new ServiceException("PDF/PPTX 文本提取需要部署 MarkItDown 转换程序");
        Path input = Files.createTempFile(directory(), "convert-", "." + type);
        Path output = Files.createTempFile(directory(), "convert-", ".txt");
        Process process = null;
        try {
            Files.write(input, bytes);
            ProcessBuilder command = new ProcessBuilder(converter, input.toString());
            command.environment().clear();
            for (String key : List.of("SystemRoot", "WINDIR", "PATH", "TEMP", "TMP", "LANG")) {
                String value = System.getenv(key);
                if (value != null) command.environment().put(key, value);
            }
            command.environment().put("PYTHONUTF8", "1");
            command.redirectOutput(output.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD);
            process = command.start();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(25);
            while (!process.waitFor(250, TimeUnit.MILLISECONDS)) {
                if (System.nanoTime() >= deadline || Files.size(output) > 800_000) {
                    throw new ServiceException("附件转换超出时间或输出限制");
                }
            }
            if (process.exitValue() != 0 || Files.size(output) > 800_000) {
                throw new ServiceException("附件转换失败或输出过大");
            }
            return Files.readString(output, StandardCharsets.UTF_8);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ServiceException("附件转换已中断");
        } finally {
            if (process != null && process.isAlive()) process.destroyForcibly();
            Files.deleteIfExists(input);
            Files.deleteIfExists(output);
        }
    }

    void validateTemplate(Upload upload) {
        if (!"docx".equals(suffix(upload.name()))) throw new ServiceException("报告模板须为 DOCX 文件");
        try (var doc = new XWPFDocument(new ByteArrayInputStream(upload.bytes()))) {
            if (paragraphs(doc).stream().noneMatch(paragraph -> paragraph.getText().contains("{{body}}"))) {
                throw new ServiceException("请在模板正文或表格中加入 {{body}} 占位符");
            }
        } catch (IOException ex) {
            throw new ServiceException("无法读取报告模板");
        }
    }

    byte[] render(byte[] template, String title, String date, String body, String evidence) throws IOException {
        try (var doc = template == null ? new XWPFDocument()
                : new XWPFDocument(new ByteArrayInputStream(template));
             var output = new ByteArrayOutputStream()) {
            if (template == null) {
                var heading = doc.createParagraph();
                heading.setStyle("Title");
                heading.createRun().setText(title);
                replace(doc.createParagraph(), body + "\n\n" + evidence);
            } else {
                boolean evidenceSlot = false;
                for (var paragraph : paragraphs(doc)) {
                    String text = paragraph.getText();
                    if (!text.contains("{{")) continue;
                    evidenceSlot |= text.contains("{{evidence}}");
                    String filled = text.replace("{{title}}", title).replace("{{date}}", date)
                        .replace("{{body}}", body).replace("{{evidence}}", evidence);
                    if (!filled.equals(text)) replace(paragraph, filled);
                }
                if (!evidenceSlot && !evidence.isBlank()) replace(doc.createParagraph(), evidence);
            }
            doc.write(output);
            return output.toByteArray();
        }
    }

    private static List<XWPFParagraph> paragraphs(XWPFDocument doc) {
        List<XWPFParagraph> result = new ArrayList<>(doc.getParagraphs());
        doc.getHeaderList().forEach(header -> result.addAll(header.getParagraphs()));
        doc.getFooterList().forEach(footer -> result.addAll(footer.getParagraphs()));
        doc.getTables().forEach(table -> table.getRows().forEach(row ->
            row.getTableCells().forEach(cell -> result.addAll(cell.getParagraphs()))));
        return result;
    }

    private static void replace(XWPFParagraph paragraph, String text) {
        // ponytail: placeholders should occupy one formatted paragraph; extend to run-level edits for mixed styles.
        var run = paragraph.getRuns().isEmpty() ? paragraph.createRun() : paragraph.getRuns().get(0);
        for (int i = paragraph.getRuns().size() - 1; i > 0; i--) paragraph.removeRun(i);
        while (run.getCTR().sizeOfTArray() > 0) run.getCTR().removeT(0);
        String[] lines = text.split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) run.addBreak();
            run.setText(lines[i]);
        }
    }

    List<Map<String, Object>> search(String query) {
        requireOnline();
        JSONObject result = CrmAgentModel.request(URI.create(GITHUB_API + "/search/repositories?per_page=10&q="
            + encode(query + " topic:agent-skills")), null, null);
        JSONArray repositories = result.getJSONArray("items");
        List<Map<String, Object>> items = new ArrayList<>();
        if (repositories == null) return items;
        for (int i = 0; i < Math.min(10, repositories.size()); i++) {
            JSONObject row = repositories.getJSONObject(i);
            JSONObject license = row.getJSONObject("license");
            items.add(Map.of("name", row.getString("full_name", ""), "url", row.getString("html_url", ""),
                "description", row.getString("description", ""), "updated", row.getString("updated_at", ""),
                "license", license == null ? "未知" : license.getString("spdx_id", "未知")));
        }
        return items;
    }

    List<Map<String, String>> repositorySkills(String url) {
        requireOnline();
        try {
            URI uri = URI.create(url);
            if (!"https".equals(uri.getScheme()) || !"github.com".equals(uri.getRawAuthority())
                || uri.getRawQuery() != null || uri.getRawFragment() != null) throw new IllegalArgumentException();
            String repo = uri.getPath().replaceAll("^/|/$", "");
            if (!repo.matches("[A-Za-z0-9_-]+/[A-Za-z0-9_.-]+") || repo.contains("..")) throw new IllegalArgumentException();
            JSONObject commit = CrmAgentModel.request(URI.create(GITHUB_API + "/repos/" + repo + "/commits/HEAD"), null, null);
            String ref = commit.getString("sha", "");
            String tree = commit.getJSONObject("commit").getJSONObject("tree").getString("sha", "");
            if (!ref.matches("[a-f0-9]{40}") || !tree.matches("[a-f0-9]{40}")) throw new IllegalArgumentException();
            JSONArray entries = CrmAgentModel.request(URI.create(GITHUB_API + "/repos/" + repo + "/git/trees/" + tree
                + "?recursive=1"), null, null).getJSONArray("tree");
            List<Map<String, String>> found = new ArrayList<>();
            if (entries == null) return found;
            for (int i = 0; i < entries.size() && found.size() < 40; i++) {
                String path = entries.getJSONObject(i).getString("path", "");
                if (path.matches("(?:[A-Za-z0-9_.-]+/)*SKILL\\.md") && !path.contains("..")) {
                    found.add(Map.of("name", path, "url", "https://github.com/" + repo + "/blob/" + ref + "/" + path));
                }
            }
            return found;
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new ServiceException("无法解析该 GitHub 仓库，可直接输入 SKILL.md 链接");
        }
    }

    Skill remoteSkill(String url) {
        requireOnline();
        try {
            URI uri = URI.create(url);
            String path = uri.getPath();
            if (!"https".equals(uri.getScheme()) || !"github.com".equals(uri.getRawAuthority())
                || uri.getRawQuery() != null || uri.getRawFragment() != null || path.contains("..")) {
                throw new IllegalArgumentException();
            }
            String[] parts = path.replaceAll("^/|/$", "").split("/");
            if (parts.length < 2 || !parts[0].matches("[A-Za-z0-9_-]+") || !parts[1].matches("[A-Za-z0-9_.-]+")) {
                throw new IllegalArgumentException();
            }
            String repo = parts[0] + "/" + parts[1];
            String file = "SKILL.md";
            String ref = "";
            if (parts.length > 2) {
                if (parts.length < 5 || !parts[2].equals("blob") || !parts[parts.length - 1].equals("SKILL.md")) {
                    throw new IllegalArgumentException();
                }
                ref = "?ref=" + encode(parts[3]);
                List<String> folders = new ArrayList<>();
                for (int i = 4; i < parts.length; i++) {
                    if (!parts[i].matches("[A-Za-z0-9_.-]+")) throw new IllegalArgumentException();
                    folders.add(parts[i]);
                }
                file = String.join("/", folders);
            }
            JSONObject response = CrmAgentModel.request(URI.create(GITHUB_API + "/repos/" + repo + "/contents/" + file + ref),
                null, null);
            if (!"base64".equals(response.getString("encoding")) || response.getIntValue("size") > 30_000) {
                throw new ServiceException("仅支持导入 30 KB 以内的 SKILL.md");
            }
            byte[] bytes = Base64.getMimeDecoder().decode(response.getString("content"));
            String name = file.contains("/") ? parts[parts.length - 2] : parts[1];
            return skill(name, url, new String(bytes, StandardCharsets.UTF_8));
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new ServiceException("请输入 GitHub 仓库或具体 SKILL.md 的 HTTPS 链接");
        }
    }

    Skill skill(String name, String source, String instructions) {
        if (name.isBlank() || name.length() > 150 || source.length() > 450 || instructions.isBlank()
            || instructions.length() > 30_000) throw new ServiceException("Skill 名称、来源或内容长度无效");
        return new Skill(name, source, CrmAgentData.sha256(instructions), instructions);
    }

    static String skillDescription(String instructions) {
        var header = SKILL_HEADER.matcher(instructions);
        String body = instructions;
        if (header.find()) {
            body = instructions.substring(header.end());
            LoaderOptions options = new LoaderOptions();
            options.setCodePointLimit(30_000);
            options.setMaxAliasesForCollections(0);
            options.setNestingDepthLimit(12);
            try {
                if (new Yaml(new SafeConstructor(options)).load(header.group(1)) instanceof Map<?, ?> fields
                    && fields.get("description") instanceof String description && !description.isBlank()) {
                    return descriptionText(description);
                }
            } catch (YAMLException ex) {
                // Skills with invalid front matter can still show an excerpt for review.
            }
        }
        return body.lines().map(String::strip)
            .filter(line -> !line.isBlank() && !line.startsWith("#") && !line.startsWith("```") && !line.equals("---"))
            .findFirst().map(CrmAgentAssets::descriptionText).orElse("");
    }

    private static String descriptionText(String text) {
        String condensed = text.strip().replaceAll("\\s+", " ");
        return condensed.length() > 500 ? condensed.substring(0, 499) + "…" : condensed;
    }

    private void requireOnline() {
        if (!online) throw new ServiceException("当前部署未启用联网 Skill 搜索，可离线导入");
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String suffix(String name) {
        return name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }
}

