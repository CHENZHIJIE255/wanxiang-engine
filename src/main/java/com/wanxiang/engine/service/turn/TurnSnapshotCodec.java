package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.arc.Arc;
import com.wanxiang.engine.domain.arc.ArcClue;
import com.wanxiang.engine.domain.actor.Attitude;
import com.wanxiang.engine.domain.actor.Belief;
import com.wanxiang.engine.domain.shared.BeliefLayer;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.domain.event.Event;
import com.wanxiang.engine.domain.event.EventActor;
import com.wanxiang.engine.domain.shared.EventRole;
import com.wanxiang.engine.domain.event.Memory;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.domain.shared.Scope;
import com.wanxiang.engine.domain.thread.ThreadItem;
import com.wanxiang.engine.domain.shared.TruthValue;
import com.wanxiang.engine.service.state.SaveStateSchema;
import com.wanxiang.engine.service.store.FileStore;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 快照/存档包 JSON 编解码：
 * - schema v3 使用显式 DTO，快照文件格式不再依赖 JPA Entity 字段/乐观锁字段；
 * - v3 快照只保存静态可重建数据的运行时部分：固定 AI 角色仅保留 relations/impressions/initialRelations 等运行时字段，
 *   地区/派系静态 data 由剧本文件重建；支线仅保留 id/status，线索仅保留 id/arcId/nodeId/unlocked；
 *   Player、临时角色与自定义主角保留完整 data；
 * - schema v1/v2 继续按旧实体 JSON 读取并执行既有迁移，保证旧快照/存档包可恢复。
 */
@Component
class TurnSnapshotCodec {

    /** 固定普通角色由角色卡/剧本文件重建的静态字段；恢复后由 ScenarioLoader.syncStaticFrom 重新填充。 */
    private static final Set<String> REBUILDABLE_ACTOR_DATA_KEYS = Set.of(
            "publicInfo", "secretInfo", "publicName", "regionId", "role", "aliases", "cover",
            "known", "gender", "age", "appearance", "stats", "items", "abilities",
            "motives", "constraints", "agenda");

    private final ObjectMapper om;
    private final FileStore fileStore;

    public TurnSnapshotCodec(ObjectMapper om, FileStore fileStore) {
        this.om = om;
        this.fileStore = fileStore;
    }

    void write(Path dir, SnapshotTableData data) throws Exception {
        writeJson(dir.resolve("save_state.json"), data.saveStates().stream().map(this::toDto).toList());
        writeJson(dir.resolve("actors.json"), data.actors().stream().map(this::toDto).toList());
        writeJson(dir.resolve("events.json"), data.events().stream().map(this::toDto).toList());
        writeJson(dir.resolve("event_actors.json"), data.eventActors().stream().map(this::toDto).toList());
        writeJson(dir.resolve("memories.json"), data.memories().stream().map(this::toDto).toList());
        writeJson(dir.resolve("attitudes.json"), data.attitudes().stream().map(this::toDto).toList());
        writeJson(dir.resolve("beliefs.json"), data.beliefs().stream().map(this::toDto).toList());
        writeJson(dir.resolve("arcs.json"), data.arcs().stream().map(this::toDto).toList());
        writeJson(dir.resolve("arc_clues.json"), data.arcClues().stream().map(this::toDto).toList());
        writeJson(dir.resolve("threads.json"), data.threads().stream().map(this::toDto).toList());
    }

    SnapshotTableData read(Path dir, int schemaVersion) throws Exception {
        SnapshotTableData data = schemaVersion >= 3 ? readV3(dir) : readLegacy(dir, schemaVersion);
        if (data.saveStates() != null) {
            for (SaveState state : data.saveStates()) SaveStateSchema.normalize(state);
        }
        return data;
    }

    private SnapshotTableData readV3(Path dir) throws Exception {
        List<SaveStateDto> states = readList(dir.resolve("save_state.json"), new TypeReference<>() {});
        List<ActorDto> actors = readList(dir.resolve("actors.json"), new TypeReference<>() {});
        List<EventDto> events = readList(dir.resolve("events.json"), new TypeReference<>() {});
        List<EventActorDto> eventActors = readList(dir.resolve("event_actors.json"), new TypeReference<>() {});
        List<MemoryDto> memories = readList(dir.resolve("memories.json"), new TypeReference<>() {});
        List<AttitudeDto> attitudes = readList(dir.resolve("attitudes.json"), new TypeReference<>() {});
        List<BeliefDto> beliefs = readList(dir.resolve("beliefs.json"), new TypeReference<>() {});
        List<ArcDto> arcs = readList(dir.resolve("arcs.json"), new TypeReference<>() {});
        List<ArcClueDto> arcClues = readList(dir.resolve("arc_clues.json"), new TypeReference<>() {});
        List<ThreadItemDto> threads = readList(dir.resolve("threads.json"), new TypeReference<>() {});
        return new SnapshotTableData(
                states.stream().map(this::toEntity).toList(),
                actors.stream().map(this::toEntity).toList(),
                events.stream().map(this::toEntity).toList(),
                eventActors.stream().map(this::toEntity).toList(),
                memories.stream().map(this::toEntity).toList(),
                attitudes.stream().map(this::toEntity).toList(),
                beliefs.stream().map(this::toEntity).toList(),
                arcs.stream().map(this::toEntity).toList(),
                arcClues.stream().map(this::toEntity).toList(),
                threads.stream().map(this::toEntity).toList());
    }

    private SnapshotTableData readLegacy(Path dir, int schemaVersion) throws Exception {
        List<SaveState> states = readList(dir.resolve("save_state.json"), new TypeReference<>() {});
        List<Actor> actors = readList(dir.resolve("actors.json"), new TypeReference<>() {});
        List<Event> events = readList(dir.resolve("events.json"), new TypeReference<>() {});
        List<EventActor> eventActors = readList(dir.resolve("event_actors.json"), new TypeReference<>() {});
        List<Memory> memories = readList(dir.resolve("memories.json"), new TypeReference<>() {});
        SnapshotMigration.migrate(schemaVersion, memories);
        // 旧版 v2 存档里仍可能残留 null 检索字段，读取时统一归一化为实体默认值
        if (memories != null) memories.forEach(SnapshotMigration::normalizeMemoryDefaults);
        List<Attitude> attitudes = readList(dir.resolve("attitudes.json"), new TypeReference<>() {});
        List<Belief> beliefs = readList(dir.resolve("beliefs.json"), new TypeReference<>() {});
        List<Arc> arcs = readList(dir.resolve("arcs.json"), new TypeReference<>() {});
        List<ArcClue> arcClues = readList(dir.resolve("arc_clues.json"), new TypeReference<>() {});
        List<ThreadItem> threads = readList(dir.resolve("threads.json"), new TypeReference<>() {});
        return new SnapshotTableData(states, actors, events, eventActors, memories,
                attitudes, beliefs, arcs, arcClues, threads);
    }

    // ================= DTO <-> Entity =================

    private SaveStateDto toDto(SaveState s) {
        return new SaveStateDto(s.getSlot(), s.getDay(), s.getHour(), s.getMinute(), s.getLocationId(),
                s.getPlayerId(), s.getChapter(), copyMap(s.getData()), s.getUpdatedAt());
    }

    private SaveState toEntity(SaveStateDto s) {
        return SaveState.builder().slot(s.slot()).day(s.day()).hour(s.hour()).minute(s.minute())
                .locationId(s.locationId()).playerId(s.playerId()).chapter(s.chapter())
                .data(copyMap(s.data())).updatedAt(s.updatedAt()).build();
    }

    private ActorDto toDto(Actor a) {
        return new ActorDto(a.getId(), a.getKind(), a.getName(), a.getControl(), copyList(a.getTemplates()),
                projectActorData(a));
    }

    /** 固定普通角色/世界实体只保存运行时 data；静态字段在恢复后由当前剧本文件重新同步。 */
    private Map<String, Object> projectActorData(Actor a) {
        Map<String, Object> data = copyMap(a.getData());
        if (a.getKind() == ActorKind.REGION || a.getKind() == ActorKind.FACTION) return new LinkedHashMap<>();
        if (a.getKind() != ActorKind.INDIVIDUAL || a.getControl() == Control.PLAYER || isTransient(a)) return data;
        data.keySet().removeAll(REBUILDABLE_ACTOR_DATA_KEYS);
        return data;
    }

    private static boolean isTransient(Actor a) {
        Object t = a.getData() == null ? null : a.getData().get("transient");
        return Boolean.TRUE.equals(t) || "true".equalsIgnoreCase(String.valueOf(t));
    }

    private Actor toEntity(ActorDto a) {
        return Actor.builder().id(a.id()).kind(a.kind()).name(a.name()).control(a.control())
                .templates(copyList(a.templates())).data(copyMap(a.data())).build();
    }

    private EventDto toDto(Event e) {
        return new EventDto(e.getId(), e.getDay(), e.getHour(), e.getMinute(), e.getRegionId(), e.getPlaceId(),
                e.getSummary(), e.getImportance(), e.getScope(), e.getTurnNo(), e.getRaw());
    }

    private Event toEntity(EventDto e) {
        return Event.builder().id(e.id()).day(e.day()).hour(e.hour()).minute(e.minute())
                .regionId(e.regionId()).placeId(e.placeId()).summary(e.summary())
                .importance(e.importance()).scope(e.scope()).turnNo(e.turnNo()).raw(e.raw()).build();
    }

    private EventActorDto toDto(EventActor e) {
        return new EventActorDto(e.getEventId(), e.getActorId(), e.getRole());
    }

    private EventActor toEntity(EventActorDto e) {
        return EventActor.builder().eventId(e.eventId()).actorId(e.actorId()).role(e.role()).build();
    }

    private MemoryDto toDto(Memory m) {
        return new MemoryDto(m.getId(), m.getActorId(), m.getEventId(), m.getNote(), m.getEmotion(), m.getSalience(),
                m.getDay(), m.getHour(), m.getMinute(), m.isImportant(), m.getSubjectIds(), m.getKind(),
                m.getKeywords(), m.getTurnNo());
    }

    private Memory toEntity(MemoryDto m) {
        Memory entity = Memory.builder().id(m.id()).actorId(m.actorId()).eventId(m.eventId()).note(m.note())
                .emotion(m.emotion()).salience(m.salience()).day(m.day()).hour(m.hour()).minute(m.minute())
                .important(m.important()).subjectIds(m.subjectIds()).kind(m.kind()).keywords(m.keywords())
                .turnNo(m.turnNo()).build();
        SnapshotMigration.normalizeMemoryDefaults(entity);
        return entity;
    }

    private AttitudeDto toDto(Attitude a) {
        return new AttitudeDto(a.getId(), a.getObserverId(), a.getTargetId(), a.getDeed(), a.getSentiment(),
                a.getConfidence(), a.getSource(), a.getEventId(), a.getDay());
    }

    private Attitude toEntity(AttitudeDto a) {
        return Attitude.builder().id(a.id()).observerId(a.observerId()).targetId(a.targetId()).deed(a.deed())
                .sentiment(a.sentiment()).confidence(a.confidence()).source(a.source()).eventId(a.eventId())
                .day(a.day()).build();
    }

    private BeliefDto toDto(Belief b) {
        return new BeliefDto(b.getId(), b.getHolderId(), b.getText(), b.getLayer(), b.getCertainty(),
                b.getTruthValue(), b.getSource(), b.isFalsifiable(), b.getFactId());
    }

    private Belief toEntity(BeliefDto b) {
        return Belief.builder().id(b.id()).holderId(b.holderId()).text(b.text()).layer(b.layer())
                .certainty(b.certainty()).truthValue(b.truthValue()).source(b.source())
                .falsifiable(b.falsifiable() == null || b.falsifiable()).factId(b.factId()).build();
    }

    /** v3 只保存支线运行时状态；标题/起因/真相/节点/结局与威胁配置由剧本文件重建。 */
    private ArcDto toDto(Arc a) {
        return new ArcDto(a.getId(), a.getStatus());
    }

    private Arc toEntity(ArcDto a) {
        // title/cause/truth 在数据库里非空；恢复后由 ScenarioLoader.syncStaticFrom 填入真实内容
        return Arc.builder().id(a.id()).title("").cause("").truth("").status(a.status())
                .data(new LinkedHashMap<>()).build();
    }

    /** v3 只保存线索关联节点与解锁状态；正文与所属支线由剧本文件重建。 */
    private ArcClueDto toDto(ArcClue c) {
        return new ArcClueDto(c.getId(), c.getArcId(), c.getNodeId(), c.isUnlocked());
    }

    private ArcClue toEntity(ArcClueDto c) {
        return ArcClue.builder().id(c.id()).arcId(c.arcId()).nodeId(c.nodeId())
                .content(null).unlocked(c.unlocked()).build();
    }

    private ThreadItemDto toDto(ThreadItem t) {
        return new ThreadItemDto(t.getId(), t.getText(), t.getExpires(), t.getStatus());
    }

    private ThreadItem toEntity(ThreadItemDto t) {
        return ThreadItem.builder().id(t.id()).text(t.text()).expires(t.expires()).status(t.status()).build();
    }

    private static Map<String, Object> copyMap(Map<String, Object> raw) {
        return raw == null ? new LinkedHashMap<>() : new LinkedHashMap<>(raw);
    }

    private static List<String> copyList(List<String> raw) {
        return raw == null ? new ArrayList<>() : new ArrayList<>(raw);
    }

    private void writeJson(Path file, Object value) throws Exception {
        fileStore.writeString(file, om.writerWithDefaultPrettyPrinter().writeValueAsString(value));
    }

    private <T> List<T> readList(Path file, TypeReference<List<T>> type) throws Exception {
        if (!fileStore.exists(file)) return new ArrayList<>();
        List<T> list = om.readValue(fileStore.readString(file), type);
        return list == null ? new ArrayList<>() : list;
    }

    // ================= v3 DTO 契约（显式字段，不包含 JPA 乐观锁 version） =================

    private record SaveStateDto(String slot, int day, int hour, int minute, String locationId,
                                String playerId, String chapter, Map<String, Object> data, Instant updatedAt) {}

    private record ActorDto(String id, ActorKind kind, String name, Control control,
                            List<String> templates, Map<String, Object> data) {}

    private record EventDto(String id, int day, int hour, int minute, String regionId, String placeId,
                            String summary, double importance, Scope scope, Integer turnNo, String raw) {}

    private record EventActorDto(String eventId, String actorId, EventRole role) {}

    private record MemoryDto(String id, String actorId, String eventId, String note, String emotion,
                             double salience, int day, int hour, int minute, boolean important,
                             String subjectIds, String kind, String keywords, Integer turnNo) {}

    private record AttitudeDto(String id, String observerId, String targetId, String deed, double sentiment,
                               double confidence, String source, String eventId, int day) {}

    private record BeliefDto(String id, String holderId, String text, BeliefLayer layer, double certainty,
                             TruthValue truthValue, String source, Boolean falsifiable, String factId) {}

    private record ArcDto(String id, String status) {}

    private record ArcClueDto(String id, String arcId, String nodeId, boolean unlocked) {}

    private record ThreadItemDto(String id, String text, String expires, String status) {}
}
