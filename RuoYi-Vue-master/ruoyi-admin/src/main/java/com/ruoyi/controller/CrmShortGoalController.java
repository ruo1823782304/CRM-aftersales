package com.ruoyi.system.controller;

import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.common.utils.poi.CrmExcelDates;
import com.ruoyi.system.service.CrmShortGoalService;
import com.ruoyi.system.service.CrmShortGoalService.Goal;
import com.ruoyi.system.service.CrmShortGoalService.SaveRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/crm/shortGoal")
public class CrmShortGoalController extends BaseController
{
    private final CrmShortGoalService service;
    public CrmShortGoalController(CrmShortGoalService service) { this.service = service; }

    @GetMapping("/options")
    @PreAuthorize("@ss.hasPermi('system:shortGoal:list')")
    public AjaxResult options(@RequestParam(required = false) Integer year)
    { return success(service.options(year)); }

    @GetMapping("/week")
    @PreAuthorize("@ss.hasPermi('system:shortGoal:list')")
    public AjaxResult week(@RequestParam String weekStart, @RequestParam(required = false) Long ownerId)
    { return success(service.read(weekStart, ownerId)); }

    @GetMapping("/history")
    @PreAuthorize("@ss.hasPermi('system:shortGoal:list')")
    public AjaxResult history(@RequestParam(required = false) Long ownerId)
    { return success(service.history(ownerId)); }

    @GetMapping("/export")
    @PreAuthorize("@ss.hasPermi('system:shortGoal:list')")
    @Log(title = "短目标", businessType = BusinessType.EXPORT)
    @SuppressWarnings("unchecked")
    public void export(HttpServletResponse response, @RequestParam String weekStart,
                       @RequestParam(required = false) Long ownerId) throws IOException
    {
        var board = service.read(weekStart, ownerId);
        var sides = List.of((List<Goal>) board.get("current"), (List<Goal>) board.get("next"));
        try (var workbook = new XSSFWorkbook())
        {
            var sheet = workbook.createSheet("短目标");
            var header = workbook.createCellStyle();
            header.setAlignment(HorizontalAlignment.CENTER);
            header.setVerticalAlignment(VerticalAlignment.CENTER);
            var font = workbook.createFont(); font.setBold(true); header.setFont(font);
            var text = workbook.createCellStyle(); text.setWrapText(true); text.setVerticalAlignment(VerticalAlignment.TOP);
            var groups = sheet.createRow(0);
            var columns = sheet.createRow(1);
            String[] titles = { "目标内容", "开始时间", "结束时间" };
            for (int side = 0; side < 2; side++)
            {
                int offset = side * 3;
                sheet.addMergedRegion(new CellRangeAddress(0, 0, offset, offset + 2));
                var group = groups.createCell(offset); group.setCellValue(side == 0 ? "短目标" : "下周目标"); group.setCellStyle(header);
                for (int col = 0; col < 3; col++)
                {
                    var cell = columns.createCell(offset + col); cell.setCellValue(titles[col]); cell.setCellStyle(header);
                    sheet.setColumnWidth(offset + col, (col == 0 ? 60 : 16) * 256);
                }
            }
            int count = Math.max(1, Math.max(sides.get(0).size(), sides.get(1).size()));
            for (int index = 0; index < count; index++)
            {
                var row = sheet.createRow(index + 2);
                for (int side = 0; side < 2; side++)
                {
                    int offset = side * 3;
                    var content = row.createCell(offset); content.setCellStyle(text);
                    var start = row.createCell(offset + 1); var end = row.createCell(offset + 2);
                    if (index >= sides.get(side).size()) continue;
                    Goal goal = sides.get(side).get(index);
                    content.setCellValue(goal.content());
                    if (goal.startDate() != null) start.setCellValue(LocalDate.parse(goal.startDate()).atStartOfDay());
                    if (goal.endDate() != null) end.setCellValue(LocalDate.parse(goal.endDate()).atStartOfDay());
                }
            }
            for (int column : new int[]{1, 2, 4, 5}) CrmExcelDates.styleColumn(sheet, column, 1);
            sheet.createFreezePane(0, 2);
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setHeader("Content-Disposition", "attachment; filename=short-goal-" + LocalDate.parse(weekStart) + ".xlsx");
            workbook.write(response.getOutputStream());
        }
    }

    @PutMapping
    @PreAuthorize("@ss.hasPermi('system:shortGoal:edit')")
    @Log(title = "短目标", businessType = BusinessType.UPDATE)
    public AjaxResult save(@RequestBody SaveRequest request) { return success(service.save(request)); }
}
