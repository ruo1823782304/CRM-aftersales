package com.ruoyi.system.controller;

import java.util.*;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.system.domain.CrmMarketResearch.Record;
import com.ruoyi.system.domain.CrmMarketResearch.Confirmation;
import com.ruoyi.system.domain.CrmMarketResearch.Completion;
import com.ruoyi.system.domain.CrmMarketResearch.Rules;
import com.ruoyi.system.service.CrmMarketResearchService;
import com.ruoyi.system.utils.CrmMarketResearchExcel;

@RestController
@RequestMapping("/crm/marketResearch")
public class CrmMarketResearchController
{
    @Autowired private CrmMarketResearchService service;

    @GetMapping("/tasks")
    @PreAuthorize("@ss.hasPermi('system:marketResearch:list')")
    public AjaxResult tasks(@RequestParam(defaultValue = "false") boolean management) { return AjaxResult.success(service.tasks(management)); }

    @GetMapping("/list")
    @PreAuthorize("@ss.hasPermi('system:marketResearch:list')")
    public Map<String, Object> list(@RequestParam Long taskId, @RequestParam Map<String,String> filters,
        @RequestParam(defaultValue="1") int pageNum, @RequestParam(defaultValue="20") int pageSize)
    {
        if (pageNum < 1 || !Set.of(20,50,100).contains(pageSize)) throw new ServiceException("分页参数无效");
        List<Record> rows = service.rows(taskId, filters);
        int start = (int)Math.min(rows.size(), (long)(pageNum - 1) * pageSize);
        return Map.of("code",200,"rows",rows.subList(start, Math.min(rows.size(), start + pageSize)),"total",rows.size());
    }

    @PostMapping("/preview")
    @PreAuthorize("@ss.hasPermi('system:marketResearch:dispatch')")
    public AjaxResult preview(@RequestParam MultipartFile file, @RequestParam(required=false) Long appendTaskId) throws Exception
    {
        try (var wb = WorkbookFactory.create(file.getInputStream())) { return AjaxResult.success(service.preview(wb, appendTaskId)); }
    }

    @PostMapping("/confirm")
    @PreAuthorize("@ss.hasPermi('system:marketResearch:dispatch')")
    @Log(title="市场调研推广任务下发",businessType=BusinessType.INSERT)
    public AjaxResult confirm(@RequestBody Confirmation body)
    {
        try { return AjaxResult.success(service.confirm(body.token, body.analysis)); }
        catch (DuplicateKeyException conflict)
        {
            // 另一确认请求提交完成后，按相同服务端凭据返回原任务。
            try { return AjaxResult.success(service.confirm(body.token, body.analysis)); }
            catch (DuplicateKeyException duplicate) { throw new ServiceException("任务或名单主键已存在，请重新解析核对"); }
        }
    }

    @GetMapping("/tasks/{id}/pivotConfig")
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    public AjaxResult pivotConfig(@PathVariable Long id) { return AjaxResult.success(Map.of("configJson", Optional.ofNullable(service.pivotConfig(id)).orElse(""))); }

    @PutMapping("/tasks/{id}/pivotConfig")
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    public AjaxResult savePivotConfig(@PathVariable Long id, @RequestBody Map<String,String> body) { service.savePivotConfig(id, body.get("configJson")); return AjaxResult.success(); }

    @PutMapping("/tasks/{id}/rules")
    @PreAuthorize("@ss.hasPermi('system:marketResearch:dispatch')")
    @Log(title="市场调研推广维护表样",businessType=BusinessType.UPDATE)
    public AjaxResult rules(@PathVariable Long id, @RequestBody Rules rules) { service.rules(id, rules); return AjaxResult.success(); }

    @PutMapping("/completion")
    @PreAuthorize("@ss.hasPermi('system:marketResearch:edit')")
    @Log(title="市场调研推广状态修改",businessType=BusinessType.UPDATE)
    public AjaxResult completion(@RequestBody Completion request) { return AjaxResult.success(service.completion(request)); }

    @GetMapping("/deletionPreview")
    @PreAuthorize("@ss.hasPermi('system:marketResearch:remove')")
    public AjaxResult deletionPreview(@RequestParam Long[] ids) { return AjaxResult.success(service.deletionPreview(ids)); }

    @PostMapping
    @PreAuthorize("@ss.hasPermi('system:marketResearch:add')")
    @Log(title="市场调研推广",businessType=BusinessType.INSERT)
    public AjaxResult add(@RequestBody Record row) { return AjaxResult.success(service.save(row,false)); }

    @PutMapping
    @PreAuthorize("@ss.hasPermi('system:marketResearch:edit')")
    @Log(title="市场调研推广",businessType=BusinessType.UPDATE)
    public AjaxResult edit(@RequestBody Record row) { if (row.id == null) throw new ServiceException("记录ID不能为空"); return AjaxResult.success(service.save(row,true)); }

    @DeleteMapping("/{ids}")
    @PreAuthorize("@ss.hasPermi('system:marketResearch:remove')")
    @Log(title="市场调研推广",businessType=BusinessType.DELETE)
    public AjaxResult remove(@PathVariable Long[] ids, @RequestParam(defaultValue = "false") boolean wholeTask) { return AjaxResult.success(service.delete(ids, wholeTask)); }

    @PostMapping("/importData")
    @PreAuthorize("@ss.hasPermi('system:marketResearch:import')")
    @Log(title="市场调研推广",businessType=BusinessType.IMPORT)
    public AjaxResult importData(@RequestParam Long taskId,@RequestParam MultipartFile file) throws Exception
    {
        try (var wb = WorkbookFactory.create(file.getInputStream()))
        { int count = service.importData(wb,taskId); return AjaxResult.success("导入完成",Map.of("successCount",count,"failCount",0,"failDetails",List.of())); }
    }

    @GetMapping("/export")
    @PreAuthorize("@ss.hasPermi('system:marketResearch:export')")
    @Log(title="市场调研推广",businessType=BusinessType.EXPORT)
    public void export(HttpServletResponse response,@RequestParam Long taskId,@RequestParam Map<String,String> filters) throws Exception
    { write(response,taskId,service.rows(taskId,filters)); }

    @GetMapping("/importTemplate")
    @PreAuthorize("@ss.hasPermi('system:marketResearch:import')")
    public void template(HttpServletResponse response,@RequestParam Long taskId) throws Exception { write(response,taskId,List.of()); }

    private void write(HttpServletResponse response,Long id,List<Record> rows) throws Exception
    {
        var task = service.task(id,false);
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition","attachment;filename*=UTF-8''" + java.net.URLEncoder.encode("市场调研推广.xlsx",java.nio.charset.StandardCharsets.UTF_8));
        try (var wb = CrmMarketResearchExcel.workbook(task,rows)) { wb.write(response.getOutputStream()); }
    }
}
