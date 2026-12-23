package com.wanxiang.engine.scenario;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.service.scenario.ScenarioValidator;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * 一次读取标准剧本包的全部结构化数据（JavaBean）：
 * scenario.json / world/world.json / characters/* / arcs/* / templates/*。
 * 加载、同步、校验、导入统一走这里，不再在各处散落 JsonNode.path("字段名")。
 */
public final class ScenarioPackage {

    private final Path root;
    private final ScenarioManifest manifest;
    private final WorldDef world;
    private final List<CharacterEntry> characters;
    private final List<ArcEntry> arcs;
    private final List<TemplateEntry> templates;

    private ScenarioPackage(Path root, ScenarioManifest manifest, WorldDef world,
                            List<CharacterEntry> characters, List<ArcEntry> arcs, List<TemplateEntry> templates) {
        this.root = root;
        this.manifest = manifest;
        this.world = world;
        this.characters = characters;
        this.arcs = arcs;
        this.templates = templates;
    }

    public Path getRoot() { return root; }
    public ScenarioManifest getManifest() { return manifest; }
    public WorldDef getWorld() { return world; }
    public List<CharacterEntry> getCharacters() { return characters; }
    public List<ArcEntry> getArcs() { return arcs; }
    public List<TemplateEntry> getTemplates() { return templates; }

    public static ScenarioPackage read(Path root, ObjectMapper om) {
        Path base = root.toAbsolutePath().normalize();
        if (!Files.isDirectory(base)) throw new IllegalArgumentException("Scenario directory does not exist: " + base);
        ScenarioManifest manifest = readManifest(base, om);
        WorldDef world = readWorld(base, om);
        List<CharacterEntry> characters = readCharacters(base, om);
        List<ArcEntry> arcs = readArcs(base, om);
        List<TemplateEntry> templates = readTemplates(base, om);
        return new ScenarioPackage(base, manifest, world, characters, arcs, templates);
    }

    public static ScenarioManifest readManifest(Path root, ObjectMapper om) {
        return readFile(root.resolve("scenario.json"), ScenarioManifest.class, om, "scenario.json");
    }

    /**
     * 读取世界结构：world/world.json 为主文件，同时合并拆分实体文件：
     * - world/regions/<file>.json -> RegionDef（一个地区一个文件）
     * - world/factions/<file>.json -> FactionDef（一个派系一个文件）
     * 如果 world.json 的 docs.regions/docs.factions 尚未登记，但存在同名 .md 文档，会自动补登记；
     * 若占位文档由 split 文件创建，同样生效。重复 ID 仍由 ScenarioValidator 检查。
     */
    public static WorldDef readWorld(Path root, ObjectMapper om) {
        Path base = root.toAbsolutePath().normalize();
        WorldDef world = readFile(base.resolve("world/world.json"), WorldDef.class, om, "world/world.json");
        if (world == null) world = new WorldDef();
        if (world.getDocs() == null) world.setDocs(new WorldDef.Docs());
        if (world.getRegions() == null) world.setRegions(new ArrayList<>());
        if (world.getFactions() == null) world.setFactions(new ArrayList<>());
        mergeSplitWorldEntities(base, "regions", WorldDef.RegionDef.class, world.getRegions(), world, om);
        mergeSplitWorldEntities(base, "factions", WorldDef.FactionDef.class, world.getFactions(), world, om);
        return world;
    }

    private static <T> void mergeSplitWorldEntities(Path base, String dirName, Class<T> type, List<T> target,
                                                    WorldDef world, ObjectMapper om) {
        Path dir = base.resolve("world").resolve(dirName);
        if (!Files.isDirectory(dir)) return;
        boolean regions = "regions".equals(dirName);
        Map<String, String> docMap = regions ? world.getDocs().getRegions() : world.getDocs().getFactions();
        if (docMap == null) {
            docMap = new LinkedHashMap<>();
            if (regions) world.getDocs().setRegions(docMap);
            else world.getDocs().setFactions(docMap);
        }
        List<Path> files;
        try (Stream<Path> list = Files.list(dir)) {
            files = list.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".json"))
                    .filter(p -> !p.getFileName().toString().startsWith("."))
                    .sorted()
                    .toList();
        } catch (Exception e) {
            throw new IllegalArgumentException("Failed to scan world/" + dirName + ": " + e.getMessage(), e);
        }
        for (Path f : files) {
            String label = "world/" + dirName + "/" + f.getFileName();
            T entity = readFile(f, type, om, label);
            target.add(entity);
            String id = null;
            if (entity instanceof WorldDef.RegionDef rd) id = rd.getId();
            else if (entity instanceof WorldDef.FactionDef fd) id = fd.getId();
            if (id != null && !id.isBlank()) {
                String cleanId = id.trim();
                String relDoc = "world/" + dirName + "/" + cleanId + ".md";
                if (!docMap.containsKey(cleanId) && Files.isRegularFile(base.resolve(relDoc))) {
                    docMap.put(cleanId, relDoc);
                }
            }
        }
    }

    public static ArcDef readArc(Path arcDir, ObjectMapper om) {
        return readFile(arcDir.resolve("arc.json"), ArcDef.class, om, arcDir.getFileName() + "/arc.json");
    }

    public static TemplateDef readTemplate(Path file, ObjectMapper om) {
        return readFile(file, TemplateDef.class, om, "templates/" + file.getFileName());
    }

    public static List<CharacterEntry> readCharacters(Path root, ObjectMapper om) {
        List<CharacterEntry> out = new ArrayList<>();
        Path charsDir = root.resolve("characters");
        if (!Files.isDirectory(charsDir)) return out;
        try (Stream<Path> dirs = Files.list(charsDir)) {
            for (Path dir : dirs.filter(Files::isDirectory).sorted().toList()) {
                Path pubFile = dir.resolve("public.json");
                Path secFile = dir.resolve("secret.json");
                Path cardFile = dir.resolve("card.json");
                boolean hasPub = Files.isRegularFile(pubFile);
                boolean hasSec = Files.isRegularFile(secFile);
                if (hasPub || hasSec) {
                    if (!hasPub || !hasSec) {
                        throw new IllegalArgumentException("Character directory " + dir.getFileName() + " is missing public.json or secret.json");
                    }
                    CharacterDef.PublicFile pub = readFile(pubFile, CharacterDef.PublicFile.class, om,
                            root.relativize(pubFile).toString());
                    CharacterDef.SecretFile sec = readFile(secFile, CharacterDef.SecretFile.class, om,
                            root.relativize(secFile).toString());
                    out.add(new CharacterEntry(dir, true, pub, sec, null));
                } else if (Files.isRegularFile(cardFile)) {
                    CharacterDef.LegacyCard card = readFile(cardFile, CharacterDef.LegacyCard.class, om,
                            root.relativize(cardFile).toString());
                    out.add(new CharacterEntry(dir, false, null, null, card));
                }
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Failed to scan characters: " + e.getMessage(), e);
        }
        return out;
    }

    public static List<ArcEntry> readArcs(Path root, ObjectMapper om) {
        List<ArcEntry> out = new ArrayList<>();
        Path arcsDir = root.resolve("arcs");
        if (!Files.isDirectory(arcsDir)) return out;
        try (Stream<Path> dirs = Files.list(arcsDir)) {
            for (Path dir : dirs.filter(Files::isDirectory).sorted().toList()) {
                Path ap = dir.resolve("arc.json");
                if (!Files.isRegularFile(ap)) continue;
                out.add(new ArcEntry(dir, readArc(dir, om)));
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Failed to scan arcs: " + e.getMessage(), e);
        }
        return out;
    }

    public static List<TemplateEntry> readTemplates(Path root, ObjectMapper om) {
        List<TemplateEntry> out = new ArrayList<>();
        Path dir = root.resolve("templates");
        if (!Files.isDirectory(dir)) return out;
        Map<String, String> seen = new LinkedHashMap<>();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                TemplateDef tpl = readTemplate(f, om);
                String id = tpl.getId() == null ? "" : tpl.getId().trim();
                if (id.isBlank()) continue;
                if (seen.containsKey(id)) {
                    throw new IllegalArgumentException("Duplicate template ID: " + id + " (" + f.getFileName() + ")");
                }
                seen.put(id, f.getFileName().toString());
                out.add(new TemplateEntry(f, tpl));
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Failed to scan templates: " + e.getMessage(), e);
        }
        return out;
    }

    private static <T> T readFile(Path file, Class<T> type, ObjectMapper om, String label) {
        if (!Files.isRegularFile(file)) throw new IllegalArgumentException("Missing " + label);
        ScenarioFileLimits.checkJson(file, label);
        try {
            T value = om.readValue(file.toFile(), type);
            if (value == null) throw new IllegalArgumentException(label + " is empty");
            return value;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException(label + " is not valid JSON or field types do not match: " + e.getMessage(), e);
        }
    }

    public static final class CharacterEntry {
        private final Path dir;
        private final boolean structured;
        private final CharacterDef.PublicFile publicFile;
        private final CharacterDef.SecretFile secretFile;
        private final CharacterDef.LegacyCard legacyCard;

        public CharacterEntry(Path dir, boolean structured, CharacterDef.PublicFile publicFile,
                              CharacterDef.SecretFile secretFile, CharacterDef.LegacyCard legacyCard) {
            this.dir = dir;
            this.structured = structured;
            this.publicFile = publicFile;
            this.secretFile = secretFile;
            this.legacyCard = legacyCard;
        }

        public Path getDir() { return dir; }
        public boolean isStructured() { return structured; }
        public CharacterDef.PublicFile getPublicFile() { return publicFile; }
        public CharacterDef.SecretFile getSecretFile() { return secretFile; }
        public CharacterDef.LegacyCard getLegacyCard() { return legacyCard; }
    }

    public static final class ArcEntry {
        private final Path dir;
        private final ArcDef arc;

        public ArcEntry(Path dir, ArcDef arc) {
            this.dir = dir;
            this.arc = arc;
        }

        public Path getDir() { return dir; }
        public ArcDef getArc() { return arc; }
    }

    public static final class TemplateEntry {
        private final Path file;
        private final TemplateDef template;

        public TemplateEntry(Path file, TemplateDef template) {
            this.file = file;
            this.template = template;
        }

        public Path getFile() { return file; }
        public TemplateDef getTemplate() { return template; }
    }
}
