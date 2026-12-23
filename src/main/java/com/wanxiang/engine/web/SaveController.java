package com.wanxiang.engine.web;

import com.wanxiang.engine.service.SaveSlotService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/** 剧本内命名存档槽：列表、另存、读取、重命名、覆盖、导入导出与删除。 */
@RestController
@RequestMapping("/api/saves")
@RequiredArgsConstructor
public class SaveController {

    private final SaveSlotService saveSlotService;

    @GetMapping
    public Map<String, Object> listSaves() {
        return saveSlotService.list();
    }

    @PostMapping
    public Map<String, Object> createSave(@RequestBody(required = false) Map<String, Object> body) throws Exception {
        return saveSlotService.create(body);
    }

    @PostMapping("/{slotId}/load")
    public Map<String, Object> loadSave(@PathVariable String slotId) throws Exception {
        return saveSlotService.load(slotId);
    }

    @PostMapping("/{slotId}/rename")
    public Map<String, Object> renameSave(@PathVariable String slotId,
                                          @RequestBody(required = false) Map<String, Object> body) throws Exception {
        return saveSlotService.rename(slotId, body);
    }

    @PostMapping("/{slotId}/overwrite")
    public Map<String, Object> overwriteSave(@PathVariable String slotId) throws Exception {
        return saveSlotService.overwrite(slotId);
    }

    @GetMapping("/{slotId}/export")
    public ResponseEntity<byte[]> exportSave(@PathVariable String slotId) throws Exception {
        byte[] zip = saveSlotService.exportZip(slotId);
        String filename = "save-" + slotId + ".zip";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(zip);
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> importSave(@RequestParam("file") MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("Please choose a save file");
        return saveSlotService.importZip(file.getBytes(), file.getOriginalFilename());
    }

    @DeleteMapping("/{slotId}")
    public Map<String, Object> deleteSave(@PathVariable String slotId) throws Exception {
        return saveSlotService.delete(slotId);
    }
}
