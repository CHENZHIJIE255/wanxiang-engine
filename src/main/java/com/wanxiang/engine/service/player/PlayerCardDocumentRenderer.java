package com.wanxiang.engine.service.player;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.domain.player.PlayerCardRules;
import com.wanxiang.engine.service.character.CharacterDataSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 主角卡文件渲染器：把已校验字段渲染为 card.json / public.json / secret.json / Actor.data 结构。
 * 不读写文件、不访问数据库、不调用 LLM；持久化仍由 PlayerCardService 与 PlayerCardOverrideWriter 负责。
 */
@Component
@RequiredArgsConstructor
public class PlayerCardDocumentRenderer {

    private final ObjectMapper om;

    public record ExistingCardInput(
            String playerId,
            String name,
            String role,
            String gender,
            String age,
            String appearance,
            String currentGoal,
            List<String> abilities,
            List<String> items,
            List<String> constraints,
            String coverName,
            String coverJob,
            String coverLanguage,
            List<String> coverDocuments,
            boolean newFormat,
            Map<String, Object> existingActorData,
            JsonNode legacyCardBase
    ) {}

    public record ExistingCardResult(ObjectNode card, ObjectNode data, List<String> aliases, String coverPublicName) {}

    public record NewProtagonistInput(
            String customId,
            String name,
            String role,
            String publicNameInput,
            String trueName,
            String trueIdentity,
            String regionId,
            List<String> aliasesInput,
            String gender,
            String age,
            String appearance,
            String coverName,
            String coverJob,
            String coverLanguage,
            List<String> coverDocuments,
            String currentGoal,
            double currentWeight,
            String ultimateGoal,
            double ultimateWeight,
            String arcGoal,
            double arcWeight,
            List<String> abilities,
            List<String> constraints,
            List<Map<String, Object>> items,
            Map<String, Object> stats,
            List<Map<String, Object>> secrets,
            List<Map<String, Object>> beliefs,
            List<Map<String, Object>> relations,
            String persona,
            String examples,
            Map<String, Object> existingCustomData
    ) {}

    public record NewProtagonistResult(
            ObjectNode pub,
            ObjectNode sec,
            String relationsJsonl,
            String publicName,
            String trueName,
            String trueIdentity,
            Map<String, Object> newActorData
    ) {}

    public ExistingCardResult renderExistingCard(ExistingCardInput input) {
        ObjectNode card;
        if (input.newFormat()) {
            card = om.createObjectNode();
            card.put("id", input.playerId());
            card.put("name", input.name());
            ObjectNode baseData = card.putObject("data");
            Map<String, Object> src = new LinkedHashMap<>(input.existingActorData() == null ? Map.of() : input.existingActorData());
            for (String internal : List.of("publicInfo", "secretInfo", "relations", "impressions", "publicName")) src.remove(internal);
            baseData.setAll((ObjectNode) om.valueToTree(src));
        } else {
            JsonNode oldCard = input.legacyCardBase();
            card = oldCard != null && oldCard.isObject() ? (ObjectNode) oldCard.deepCopy() : om.createObjectNode();
            card.put("id", input.playerId());
            card.put("name", input.name());
        }
        if (card.path("kind").asText("").isBlank()) card.put("kind", "INDIVIDUAL");
        if (card.path("control").asText("").isBlank()) card.put("control", "PLAYER");
        ObjectNode data = card.path("data").isObject() ? (ObjectNode) card.get("data") : card.putObject("data");
        data.put("role", input.role());
        if (!input.gender().isBlank()) data.put("gender", input.gender()); else data.remove("gender");
        if (!input.age().isBlank()) data.put("age", input.age()); else data.remove("age");
        if (!input.appearance().isBlank()) data.put("appearance", input.appearance()); else data.remove("appearance");
        ArrayNode abilities = data.putArray("abilities");
        for (String value : input.abilities()) abilities.add(value);
        ArrayNode itemsNode = data.putArray("items");
        int idx = 1;
        for (String value : input.items()) {
            ObjectNode item = itemsNode.addObject();
            item.put("id", "i_custom_" + idx++);
            item.put("name", value);
        }
        ObjectNode motives = data.path("motives").isObject() ? (ObjectNode) data.get("motives") : data.putObject("motives");
        ObjectNode current = motives.path("current").isObject() ? (ObjectNode) motives.get("current") : motives.putObject("current");
        if (!input.currentGoal().isBlank()) {
            current.put("text", input.currentGoal());
            if (!current.has("weight")) current.put("weight", 50);
        }
        ArrayNode constraints = data.putArray("constraints");
        for (String value : input.constraints()) constraints.add(value);
        ObjectNode cover = data.path("cover").isObject() ? (ObjectNode) data.get("cover") : data.putObject("cover");
        cover.put("name", input.coverName());
        cover.put("job", input.coverJob());
        cover.put("language", input.coverLanguage());
        if (!input.appearance().isBlank()) cover.put("appearance", input.appearance());
        ArrayNode docs = cover.putArray("documents");
        for (String value : input.coverDocuments()) docs.add(value);

        List<String> aliases = PlayerCardRules.aliases(input.name(), input.coverName(), null);
        ArrayNode aliasArr = data.putArray("aliases");
        for (String alias : aliases) aliasArr.add(alias);
        data.put("known", true);
        if (!data.has("stats")) {
            ObjectNode stats = data.putObject("stats");
            stats.put("hp", 100);
            stats.put("stability", 100);
        }
        return new ExistingCardResult(card, data, aliases, PlayerCardRules.coverPublicName(input.name(), input.coverName()));
    }

    public NewProtagonistResult renderNewProtagonist(NewProtagonistInput input) throws Exception {
        String name = input.name();
        String publicName = PlayerCardRules.publicName(input.publicNameInput(), name, input.coverName());
        List<String> aliasList = PlayerCardRules.aliases(name, input.coverName(), input.aliasesInput());

        ObjectNode pub = om.createObjectNode();
        pub.put("id", input.customId());
        pub.put("name", name);
        pub.put("publicName", publicName);
        pub.put("kind", "INDIVIDUAL");
        pub.put("control", "PLAYER");
        pub.putArray("templates");
        ObjectNode pd = pub.putObject("data");
        pd.put("role", input.role());
        if (!input.regionId().isBlank()) pd.put("regionId", input.regionId());
        ArrayNode aliases = pd.putArray("aliases");
        for (String alias : aliasList) aliases.add(alias);
        pd.put("known", true);
        if (!input.gender().isBlank()) pd.put("gender", input.gender());
        if (!input.age().isBlank()) pd.put("age", input.age());
        if (!input.appearance().isBlank()) pd.put("appearance", input.appearance());
        ObjectNode cover = pd.putObject("cover");
        cover.put("name", input.coverName());
        cover.put("job", input.coverJob());
        cover.put("language", input.coverLanguage());
        if (!input.appearance().isBlank()) cover.put("appearance", input.appearance());
        ArrayNode docs = cover.putArray("documents");
        for (String value : input.coverDocuments()) docs.add(value);

        ObjectNode sec = om.createObjectNode();
        sec.put("id", input.customId());
        sec.put("trueName", input.trueName());
        sec.put("trueIdentity", input.trueIdentity());
        ObjectNode sd = sec.putObject("data");
        sd.put("persona", input.persona());
        sd.put("examples", input.examples());
        ArrayNode secretsNode = sd.putArray("secrets");
        for (Map<String, Object> secret : input.secrets()) {
            ObjectNode so = secretsNode.addObject();
            so.put("id", String.valueOf(secret.get("id")));
            so.put("text", String.valueOf(secret.get("text")));
            ArrayNode kws = so.putArray("keywords");
            for (Object kw : (List<?>) secret.get("keywords")) kws.add(String.valueOf(kw));
            ArrayNode kb = so.putArray("knownBy");
            for (Object id : (List<?>) secret.get("knownBy")) kb.add(String.valueOf(id));
        }
        ObjectNode statsNode = sd.putObject("stats");
        for (Map.Entry<String, Object> entry : input.stats().entrySet()) {
            statsNode.put(entry.getKey(), ((Number) entry.getValue()).doubleValue());
        }
        ArrayNode itemArr = sd.putArray("items");
        int idx = 1;
        for (Map<String, Object> item : input.items()) {
            ObjectNode io = itemArr.addObject();
            io.put("id", "i_custom_" + idx++);
            io.put("name", String.valueOf(item.get("name")));
            if (item.get("count") instanceof Number n && n.intValue() != 1) io.put("count", n.intValue());
            if (item.get("worldItem") != null && !String.valueOf(item.get("worldItem")).isBlank()) {
                io.put("worldItem", String.valueOf(item.get("worldItem")));
            }
        }
        ArrayNode abilities = sd.putArray("abilities");
        for (String value : input.abilities()) abilities.add(value);
        ObjectNode motives = sd.putObject("motives");
        putMotive(motives, "ultimate", input.ultimateGoal(), input.ultimateWeight());
        putMotive(motives, "arc", input.arcGoal(), input.arcWeight());
        putMotive(motives, "current", input.currentGoal(), input.currentWeight());
        if (motives.isEmpty()) sd.remove("motives");
        ArrayNode constraints = sd.putArray("constraints");
        for (String value : input.constraints()) constraints.add(value);
        sec.set("beliefs", om.valueToTree(input.beliefs()));

        StringBuilder relText = new StringBuilder();
        for (Map<String, Object> relation : input.relations()) relText.append(om.writeValueAsString(relation)).append("\n");

        Map<String, Object> pubData = om.convertValue(pd, om.getTypeFactory().constructMapType(LinkedHashMap.class, String.class, Object.class));
        Map<String, Object> secData = om.convertValue(sd, om.getTypeFactory().constructMapType(LinkedHashMap.class, String.class, Object.class));
        Map<String, Object> newData = input.existingCustomData() != null
                ? new LinkedHashMap<>(input.existingCustomData()) : new LinkedHashMap<>();
        for (String key : List.of("publicInfo", "secretInfo", "publicName",
                "role", "regionId", "aliases", "cover", "known", "gender", "age", "appearance",
                "stats", "items", "abilities", "motives", "constraints", "agenda")) {
            newData.remove(key);
        }
        Map<String, Object> publicInfo = new LinkedHashMap<>(pubData);
        publicInfo.put("publicName", publicName);
        Map<String, Object> secretInfo = new LinkedHashMap<>(secData);
        secretInfo.put("trueName", input.trueName());
        secretInfo.put("trueIdentity", input.trueIdentity());
        newData.put("publicInfo", publicInfo);
        newData.put("secretInfo", secretInfo);
        newData.put("publicName", publicName);
        newData.put("trueName", input.trueName());
        newData.put("trueIdentity", input.trueIdentity());
        for (String key : List.of("role", "regionId", "aliases", "cover", "known", "gender", "age", "appearance")) {
            if (pubData.containsKey(key)) newData.put(key, pubData.get(key));
        }
        for (String key : List.of("stats", "items", "abilities", "motives", "constraints")) {
            if (secData.containsKey(key)) newData.put(key, secData.get(key));
        }
        newData.put("relations", CharacterDataSupport.deepCopyList(om, input.relations()));
        newData.put("initialRelations", CharacterDataSupport.deepCopyList(om, input.relations()));
        newData.put("impressions", CharacterDataSupport.buildImpressions(input.customId(), input.relations(), 0));

        return new NewProtagonistResult(pub, sec, relText.toString(), publicName, input.trueName(), input.trueIdentity(), newData);
    }

    public String prettyJson(JsonNode node) {
        try {
            return om.writerWithDefaultPrettyPrinter().writeValueAsString(node) + "\n";
        } catch (Exception e) {
            throw new IllegalStateException("Failed to render JSON document: " + e.getMessage(), e);
        }
    }

    private void putMotive(ObjectNode motives, String key, String text, double weight) {
        if (text == null || text.isBlank()) return;
        ObjectNode node = motives.putObject(key);
        node.put("text", text);
        node.put("weight", weight);
    }
}
