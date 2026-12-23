package com.wanxiang.engine.service.secret;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.entity.Actor;
import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import com.wanxiang.engine.service.state.SaveStateData;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 秘密运行时文件写入器（唯一文件 IO 入口）：
 * - current-secrets.txt / current-secrets.json：最近一次暴露快照；
 * - characters/<actorId>.json：角色级派生知识视图；
 * - secret-access.log：角色 Agent 访问审计（JSONL）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SecretRuntimeFileWriter {

    private final ObjectMapper om;
    private final ActorReader actorReader;
    private final SecretKnowledgeService secretKnowledgeService;
    private final ScenarioRuntimePaths runtimePaths;

    public void writeExposures(SaveState st, List<Map<String, Object>> exposures) {
        if (st == null || exposures == null) return;
        try {
            Path dir = secretsDir();
            Files.createDirectories(dir);
            Map<String, Object> doc = new LinkedHashMap<>();
            doc.put("_generated", true);
            doc.put("turn", SaveStateData.of(st).turnNo() + 1);
            doc.put("time", PromptLabels.get("secret_runtime_writer.001") + st.getDay() + PromptLabels.get("secret_runtime_writer.002") + String.format("%02d:%02d", st.getHour(), st.getMinute()));
            doc.put("exposures", exposures);
            writeAtomic(dir.resolve("current-secrets.json"), om.writerWithDefaultPrettyPrinter().writeValueAsString(doc) + "\n");

            StringBuilder sb = new StringBuilder();
            sb.append(PromptLabels.get("secret_runtime_writer.003")).append(SaveStateData.of(st).turnNo() + 1).append(PromptLabels.get("secret_runtime_writer.004")).append(st.getDay()).append(PromptLabels.get("secret_runtime_writer.005"))
              .append(String.format("%02d:%02d", st.getHour(), st.getMinute())).append(PromptLabels.get("secret_runtime_writer.006"));
            for (Map<String, Object> e : exposures) {
                sb.append(PromptLabels.get("secret_runtime_writer.007")).append(e.get("secretId")).append("\n");
                sb.append(PromptLabels.get("secret_runtime_writer.008")).append(e.get("secretText")).append("\n");
                sb.append(PromptLabels.get("secret_runtime_writer.009")).append(e.get("keywords")).append("\n");
                sb.append(PromptLabels.get("secret_runtime_writer.010")).append(displayNames(List.of(String.valueOf(e.get("revealedBy"))))).append("\n");
                sb.append(PromptLabels.get("secret_runtime_writer.011")).append(e.get("sources")).append(PromptLabels.get("secret_runtime_writer.012")).append(e.get("matched")).append(PromptLabels.get("secret_runtime_writer.013"));
                sb.append(PromptLabels.get("secret_runtime_writer.014")).append(displayNames(SecretStateStore.stringList(e.get("present")))).append("\n");
                sb.append(PromptLabels.get("secret_runtime_writer.015")).append(displayNames(SecretStateStore.stringList(e.get("heardBy")))).append("\n");
                List<String> notHeard = new ArrayList<>(SecretStateStore.stringList(e.get("present")));
                notHeard.removeAll(SecretStateStore.stringList(e.get("heardBy")));
                notHeard.remove(String.valueOf(e.get("revealedBy")));
                sb.append(PromptLabels.get("secret_runtime_writer.016")).append(displayNames(notHeard)).append("\n");
                sb.append(PromptLabels.get("secret_runtime_writer.017"));
            }
            Path txtFile = dir.resolve("current-secrets.txt");
            writeAtomic(txtFile, sb.toString());
            log.info(PromptLabels.get("secret_runtime_writer.018"), exposures.size(), txtFile.toAbsolutePath());
        } catch (Exception e) {
            log.warn(PromptLabels.get("secret_runtime_writer.019"), e.getMessage());
        }
    }

    /** 写入单个角色的只读派生知识日志（data/secrets/characters/<actorId>.json） */
    public synchronized void writeCharacterKnowledgeFile(SaveState st, String actorId) {
        if (st == null || actorId == null || actorId.isBlank()) return;
        try {
            Path dir = secretsDir().resolve("characters");
            Files.createDirectories(dir);
            String safe = actorId.replaceAll("[^A-Za-z0-9._-]", "_");
            Map<String, Object> doc = secretKnowledgeService.characterKnowledgeView(actorId, st);
            writeAtomic(dir.resolve(safe + ".json"), om.writerWithDefaultPrettyPrinter().writeValueAsString(doc) + "\n");
        } catch (Exception e) {
            log.warn(PromptLabels.get("secret_runtime_writer.020"), actorId, e.getMessage());
        }
    }

    public void writeCharacterKnowledgeFiles(SaveState st, List<String> actorIds) {
        if (st == null || actorIds == null || actorIds.isEmpty()) return;
        for (String id : actorIds) writeCharacterKnowledgeFile(st, id);
    }

    public synchronized void appendAccessLog(SaveState st, Actor actor, List<String> secretIds) {
        if (st == null || actor == null) return;
        Map<String, Object> rec = new LinkedHashMap<>();
        rec.put("turn", SaveStateData.of(st).turnNo() + 1);
        rec.put("day", st.getDay());
        rec.put("hour", st.getHour());
        rec.put("minute", st.getMinute());
        rec.put("actorId", actor.getId());
        rec.put("actorName", actor.getName());
        rec.put("secretIds", secretIds == null ? List.of() : secretIds);
        rec.put("context", "character_agent_prompt");
        try {
            Path dir = secretsDir();
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("secret-access.log"), om.writeValueAsString(rec) + "\n",
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception e) {
            log.warn(PromptLabels.get("secret_runtime_writer.021"), e.getMessage());
        }
    }

    /** reset 时清理当前暴露文件、访问日志与角色知识派生文件 */
    public synchronized void resetRuntimeFiles() {
        try {
            Path dir = secretsDir();
            Files.deleteIfExists(dir.resolve("current-secrets.txt"));
            Files.deleteIfExists(dir.resolve("current-secrets.json"));
            Files.deleteIfExists(dir.resolve("secret-access.log"));
            Path chars = dir.resolve("characters");
            if (Files.isDirectory(chars)) {
                try (var walk = Files.walk(chars)) {
                    walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                        try { Files.deleteIfExists(p); } catch (Exception ignored) { }
                    });
                }
            }
        } catch (Exception e) {
            log.warn(PromptLabels.get("secret_runtime_writer.022"), e.getMessage());
        }
    }

    private void writeAtomic(Path file, String content) throws Exception {
        Path tmp = file.resolveSibling("." + file.getFileName() + ".tmp");
        Files.writeString(tmp, content, StandardCharsets.UTF_8);
        try { Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
        catch (Exception ex) { Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING); }
    }

    private String displayNames(List<String> ids) {
        if (ids == null || ids.isEmpty()) return PromptLabels.get("secret_runtime_writer.023");
        List<String> out = new ArrayList<>();
        for (String id : ids) out.add(actorReader.find(id).map(ActorView::name).orElse(id));
        return String.join(PromptLabels.get("secret_runtime_writer.024"), out);
    }

    private Path secretsDir() {
        return runtimePaths.secretsDir();
    }
}
