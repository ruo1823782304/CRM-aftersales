package com.ruoyi.agent;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import com.alibaba.fastjson2.JSONObject;
import com.ruoyi.common.core.domain.AjaxResult;

@RestController
@RequestMapping("/crm/agent")
@PreAuthorize("@ss.hasPermi('crm:agent:use')")
public class CrmAgentController {
    private final CrmAgentService agent;
    private final CrmDataCheckService dataChecks;

    public CrmAgentController(CrmAgentService agent, CrmDataCheckService dataChecks) {
        this.agent = agent;
        this.dataChecks = dataChecks;
    }

    @GetMapping("/data-check/options")
    public AjaxResult dataCheckOptions() { return AjaxResult.success(dataChecks.options()); }

    @GetMapping("/data-check/jobs")
    public AjaxResult dataCheckJobs() { return AjaxResult.success(dataChecks.jobs()); }

    @PostMapping("/data-check/jobs")
    public AjaxResult startDataCheck(@RequestBody Map<String, Object> input) { return AjaxResult.success(dataChecks.submit(new JSONObject(input))); }

    @GetMapping("/data-check/jobs/{id}")
    public AjaxResult dataCheckResult(@PathVariable long id) { return AjaxResult.success(dataChecks.detail(id)); }

    @GetMapping("/data-check/jobs/{id}/export")
    public ResponseEntity<byte[]> exportDataCheck(@PathVariable long id) { return download(dataChecks.export(id)); }

    @GetMapping("/models")
    public AjaxResult models() {
        return AjaxResult.success(agent.listModels(agent.current()));
    }

    @PutMapping("/models")
    public AjaxResult saveModel(@RequestBody Map<String, Object> input) {
        return AjaxResult.success(agent.saveModel(agent.current(), new JSONObject(input)));
    }

    @DeleteMapping("/models/{id}")
    public AjaxResult deleteModel(@PathVariable long id) {
        agent.deleteModel(agent.current(), id);
        return AjaxResult.success();
    }

    @PostMapping("/models/test")
    public AjaxResult testModel(@RequestBody Map<String, Object> input) {
        return AjaxResult.success(agent.testModel(agent.current(), new JSONObject(input)));
    }

    @GetMapping("/sessions")
    public AjaxResult sessions(@RequestParam(required = false) Long before,
                               @RequestParam(defaultValue = "false") boolean archived) {
        return AjaxResult.success(agent.sessions(agent.current(), before == null ? Long.MAX_VALUE : before, archived));
    }

    @PostMapping("/sessions")
    public AjaxResult createSession(@RequestBody Map<String, Object> input) {
        return AjaxResult.success(agent.createSession(agent.current(), new JSONObject(input)));
    }

    @GetMapping("/sessions/{id}")
    public AjaxResult session(@PathVariable long id, @RequestParam(required = false) Long before) {
        return AjaxResult.success(agent.conversation(agent.current(), id, before == null ? Long.MAX_VALUE : before));
    }

    @PutMapping("/sessions/{id}")
    public AjaxResult rename(@PathVariable long id, @RequestBody Map<String, Object> input) {
        agent.rename(agent.current(), id, new JSONObject(input));
        return AjaxResult.success();
    }

    @PutMapping("/sessions/{id}/archive")
    public AjaxResult archive(@PathVariable long id) {
        agent.archiveSession(agent.current(), id);
        return AjaxResult.success();
    }

    @DeleteMapping("/sessions/{id}")
    public AjaxResult deleteSession(@PathVariable long id) {
        return AjaxResult.success(Map.of("attachments_purged", agent.deleteSession(agent.current(), id)));
    }

    @PostMapping("/sessions/{id}/runs")
    public AjaxResult run(@PathVariable long id, @RequestBody Map<String, Object> input) {
        return AjaxResult.success(agent.submit(agent.current(), id, new JSONObject(input)));
    }

    @PostMapping("/sessions/{id}/runs/{runId}/cancel")
    public AjaxResult cancel(@PathVariable long id, @PathVariable long runId) {
        agent.cancel(agent.current(), id, runId);
        return AjaxResult.success();
    }

    @PostMapping("/sessions/{id}/attachments")
    public AjaxResult upload(@PathVariable long id, @RequestParam("file") MultipartFile file) {
        return AjaxResult.success(agent.addAttachment(agent.current(), id, file));
    }

    @GetMapping("/sessions/{id}/attachments/{fileId}")
    public ResponseEntity<byte[]> downloadFile(@PathVariable long id, @PathVariable long fileId) {
        return download(agent.attachment(agent.current(), id, fileId));
    }

    @GetMapping("/sessions/{id}/runs/{runId}/report")
    public ResponseEntity<byte[]> downloadReport(@PathVariable long id, @PathVariable long runId) {
        return download(agent.report(agent.current(), id, runId));
    }

    @GetMapping("/sessions/{id}/runs/{runId}/evidence/{ref}")
    public AjaxResult evidence(@PathVariable long id, @PathVariable long runId, @PathVariable String ref) {
        return AjaxResult.success(agent.evidence(agent.current(), id, runId, ref));
    }

    @GetMapping("/templates")
    public AjaxResult templates() {
        return AjaxResult.success(agent.templates(agent.current()));
    }

    @GetMapping("/check-templates")
    public AjaxResult checkTemplates() {
        return AjaxResult.success(agent.checkTemplates(agent.current()));
    }

    @PostMapping("/check-templates")
    public AjaxResult createCheckTemplate(@RequestBody Map<String, Object> input) {
        return AjaxResult.success(agent.createCheckTemplate(agent.current(), new JSONObject(input)));
    }

    @PutMapping("/check-templates/{id}")
    public AjaxResult updateCheckTemplate(@PathVariable long id, @RequestBody Map<String, Object> input) {
        agent.updateCheckTemplate(agent.current(), id, new JSONObject(input));
        return AjaxResult.success();
    }

    @DeleteMapping("/check-templates/{id}")
    public AjaxResult deleteCheckTemplate(@PathVariable long id) {
        agent.deleteCheckTemplate(agent.current(), id);
        return AjaxResult.success();
    }

    @PostMapping("/templates")
    public AjaxResult addTemplate(@RequestParam(required = false) String name, @RequestParam("file") MultipartFile file) {
        return AjaxResult.success(agent.addTemplate(agent.current(), name, file));
    }

    @GetMapping("/skills")
    public AjaxResult skills() {
        return AjaxResult.success(agent.skills(agent.current()));
    }

    @GetMapping("/skills/search")
    public AjaxResult searchSkills(@RequestParam String q) {
        return AjaxResult.success(agent.search(agent.current(), q));
    }

    @GetMapping("/skills/repository")
    public AjaxResult repositorySkills(@RequestParam String url) {
        return AjaxResult.success(agent.repositorySkills(agent.current(), url));
    }

    @PostMapping("/skills")
    public AjaxResult importSkill(@RequestBody Map<String, Object> input) {
        agent.importSkill(agent.current(), new JSONObject(input));
        return AjaxResult.success();
    }

    @PutMapping("/skills/{id}")
    public AjaxResult enableSkill(@PathVariable long id, @RequestBody Map<String, Object> input) {
        agent.enableSkill(agent.current(), id, new JSONObject(input).getBooleanValue("enabled"));
        return AjaxResult.success();
    }

    @PutMapping("/skills/{id}/review")
    public AjaxResult reviewSkill(@PathVariable long id, @RequestBody Map<String, Object> input) {
        agent.reviewSkill(agent.current(), id, new JSONObject(input).getString("review_status", ""));
        return AjaxResult.success();
    }

    @GetMapping("/schedules")
    public AjaxResult schedules() {
        return AjaxResult.success(agent.schedules(agent.current()));
    }

    @PutMapping("/schedules")
    public AjaxResult saveSchedule(@RequestBody Map<String, Object> input) {
        return AjaxResult.success(agent.saveSchedule(agent.current(), new JSONObject(input)));
    }

    @PutMapping("/schedules/{id}/enabled")
    public AjaxResult enableSchedule(@PathVariable long id, @RequestBody Map<String, Object> input) {
        agent.enableSchedule(agent.current(), id, new JSONObject(input).getBooleanValue("enabled"));
        return AjaxResult.success();
    }

    private static ResponseEntity<byte[]> download(CrmAgentService.Download file) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType(file.type()))
            .header("Content-Disposition", ContentDisposition.attachment().filename(file.name(), StandardCharsets.UTF_8).build().toString())
            .body(file.bytes());
    }
}

