package com.wanxiang.engine.web;

import com.wanxiang.engine.service.scenario.ScenarioArchiveService;
import com.wanxiang.engine.service.scenario.ScenarioLibraryService;
import com.wanxiang.engine.service.scenario.ScenarioRuntimeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 多剧本门户：剧本列表、进入/切换、导入新剧本、导出与删除指定剧本 */
@RestController
@RequestMapping("/api/scenarios")
@RequiredArgsConstructor
public class ScenarioPortalController {

    private final ScenarioLibraryService libraryService;
    private final ScenarioRuntimeService runtimeService;
    private final ScenarioArchiveService archiveService;

    @GetMapping
    public List<Map<String, Object>> list() {
        return libraryService.list();
    }

    @GetMapping("/current")
    public Map<String, Object> current() {
        Map<String, Object> active = libraryService.describeActive();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("active", active != null);
        out.put("scenario", active);
        return out;
    }

    /** 点击进入某个剧本：保存当前剧本进度后加载目标剧本并恢复其存档 */
    @PostMapping("/{id}/open")
    public Map<String, Object> open(@PathVariable String id) throws Exception {
        return runtimeService.openScenario(id);
    }

    /** 非破坏性导入新剧本到剧本库（不切换当前活动剧本） */
    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> importNew(@RequestParam("file") MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("Please choose a zip file to import");
        return archiveService.importAsNew(file.getBytes());
    }

    /** 删除剧本库中的非活动剧本（含其独立运行时存档/快照/秘密/审计目录） */
    @DeleteMapping("/{id}")
    public Map<String, Object> delete(@PathVariable String id) throws Exception {
        return archiveService.deleteScenario(id);
    }

    /** 导出剧本库中的指定剧本 */
    @GetMapping("/{id}/export")
    public ResponseEntity<byte[]> export(@PathVariable String id) throws Exception {
        byte[] zip = archiveService.exportZip(id);
        String filename = archiveService.exportFilename(id);
        ContentDisposition cd = ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, cd.toString())
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(zip);
    }
}
