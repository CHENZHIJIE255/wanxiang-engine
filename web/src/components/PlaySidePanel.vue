<script setup>
import { useI18n } from 'vue-i18n'
import { NButton, NTabs, NTabPane, NTag, NAlert } from 'naive-ui'
import {
  History, Clock3, MapPin, Flag, BookOpen, Backpack, Users, Map, ListTree, Compass
} from 'lucide-vue-next'

const { t } = useI18n()
defineProps({
  sideTab: { type: String, default: 'status' },
  rollbackInfoText: { type: String, default: '' },
  availableSteps: { type: Number, default: 0 },
  busy: { type: Boolean, default: false },
  clockText: { type: String, default: '' },
  locationText: { type: String, default: '' },
  locationPath: { type: Array, default: () => [] },
  state: { type: Object, default: null },
  meta: { type: Object, default: () => ({ name: '', nodes: 0 }) },
  endingTextValue: { type: String, default: '' },
  inventory: { type: Array, default: () => [] },
  npcList: { type: Array, default: () => [] },
  playerGoalList: { type: Array, default: () => [] },
  factsError: { type: String, default: '' },
  codexError: { type: String, default: '' },
  codex: { type: Object, default: () => ({ regions: [], factions: [], items: [] }) },
  sideQuestList: { type: Array, default: () => [] },
  facts: { type: Object, default: () => ({ clues: [], facts: [], people: [], threats: [] }) },
  peopleList: { type: Array, default: () => [] },
  memoriesError: { type: String, default: '' },
  memories: { type: Array, default: () => [] },
  impressionsError: { type: String, default: '' },
  impressionsList: { type: Array, default: () => [] },
  events: { type: Array, default: () => [] },
})
const emit = defineEmits(['update:sideTab', 'rollback'])

function questStatusLabel(s) {
  const key = `play.sideQuests.status.${s || 'active'}`
  const label = t(key)
  return label === key ? (s || '') : label
}
</script>

<template>
  <aside class="side-panel">
  <div class="rollback-card">
    <div class="rollback-head">
      <span class="rollback-title"><History :size="14" /> {{ t('play.rollbackSection') }}</span>
      <NButton
        size="tiny"
        secondary
        :disabled="availableSteps <= 0 || busy"
        :title="availableSteps > 0 ? t('play.rollbackTitleTip') : t('play.rollbackNoHistoryTip')"
        @click="emit('rollback')"
      >
        {{ t('play.rollback') }}
      </NButton>
    </div>
    <div class="rollback-sub">{{ rollbackInfoText }}</div>
  </div>

  <NTabs :value="sideTab" @update:value="v => emit('update:sideTab', v)" type="segment" size="small" animated class="side-tabs">
    <NTabPane name="status" :tab="t('play.tabs.status')">
      <div class="status-list">
        <div class="kv"><span><Clock3 :size="13" /> {{ t('play.status.clock') }}</span><b>{{ clockText || '—' }}</b></div>
        <div class="kv kv-location">
          <span><MapPin :size="13" /> {{ t('play.status.location') }}</span>
          <div class="location-cell">
            <b class="wrap">{{ locationText }}</b>
            <div
              v-if="locationPath.length > 1"
              class="region-breadcrumb"
              :title="t('play.status.regionHierarchy')"
              :aria-label="t('play.status.regionHierarchy')"
            >
              <template v-for="(name, idx) in locationPath" :key="idx">
                <span v-if="idx > 0" class="region-sep">›</span>
                <span :class="{ current: idx === locationPath.length - 1 }">{{ name }}</span>
              </template>
            </div>
          </div>
        </div>
        <div class="kv"><span><Flag :size="13" /> {{ t('play.status.progress') }}</span><b>{{ state?.data?.nodeOrd ?? 0 }} / {{ meta.nodes || 0 }}</b></div>
        <div class="kv"><span><History :size="13" /> {{ t('play.status.turn') }}</span><b>{{ state?.data?.turnNo ?? 0 }}</b></div>
        <div class="kv"><span><BookOpen :size="13" /> {{ t('play.status.ending') }}</span><b>{{ endingTextValue }}</b></div>
      </div>

      <div class="side-section">
        <h4><Flag :size="13" /> {{ t('play.goals.title') }}</h4>
        <template v-if="playerGoalList.length">
          <div v-for="g in playerGoalList" :key="g.id" class="goal-item">
            <div class="goal-item-text">{{ g.text }}</div>
            <div v-if="g.condition" class="goal-item-meta">{{ t('play.goals.conditionLabel') }}：{{ g.condition }}</div>
            <div v-if="g.steps?.length" class="goal-item-meta">{{ t('play.goals.steps') }}：{{ g.steps.join(' → ') }}</div>
          </div>
        </template>
        <div v-else class="hint">{{ t('play.goals.empty') }}</div>
      </div>

      <div class="side-section">
        <h4><Backpack :size="13" /> {{ t('play.status.inventory') }}</h4>
        <div v-if="inventory.length" class="kv-list">
          <div v-for="(it, i) in inventory" :key="i" class="kv">
            <span>{{ it.name }}</span><b>×{{ it.count }}</b>
          </div>
        </div>
        <div v-else class="hint">{{ t('play.status.emptyInventory') }}</div>
      </div>

      <div class="side-section">
        <h4><Users :size="13" /> {{ t('play.status.npcStatus') }}</h4>
        <div v-if="npcList.length" class="kv-list">
          <div v-for="n in npcList" :key="n.name" class="kv">
            <span>{{ n.name }}</span><b>{{ n.status }}</b>
          </div>
        </div>
        <div v-else class="hint">{{ t('play.status.none') }}</div>
      </div>
    </NTabPane>

    <NTabPane name="facts" :tab="t('play.tabs.facts')">
      <NAlert v-if="factsError" type="error" :bordered="false" class="mini-alert">{{ factsError }}</NAlert>
      <NAlert v-if="codexError" type="error" :bordered="false" class="mini-alert">{{ codexError }}</NAlert>
      <div class="side-section first">
        <h4><Map :size="13" /> {{ t('play.codex.title') }}</h4>
        <template v-if="codex.regions?.length">
          <div v-for="r in codex.regions" :key="r.id" class="codex-region">
            <div class="codex-region-head">
              <b>{{ r.name }}</b>
              <NTag v-if="r.current" size="tiny" type="warning" :bordered="false">{{ t('play.codex.current') }}</NTag>
            </div>
            <div v-if="r.path && r.path.length > 1" class="codex-region-path">{{ r.path.join(' › ') }}</div>
            <div v-if="r.currency" class="codex-region-path">{{ t('play.codex.currency') }}：{{ r.currency }}</div>
            <ul v-if="r.commonKnowledge?.length" class="codex-ck">
              <li v-for="(line, i) in r.commonKnowledge" :key="i">{{ line }}</li>
            </ul>
          </div>
        </template>
        <div v-else class="hint">{{ t('play.codex.none') }}</div>
      </div>
      <div class="side-section">
        <h4><Users :size="13" /> {{ t('play.codex.factions') }}</h4>
        <template v-if="codex.factions?.length">
          <div v-for="f in codex.factions" :key="f.id" class="codex-region">
            <div class="codex-region-head">
              <b>{{ f.name }}</b>
              <NTag v-if="f.playerRole" size="tiny" type="warning" :bordered="false">{{ f.playerRole }}</NTag>
              <NTag v-else-if="f.member" size="tiny" type="warning" :bordered="false">{{ t('play.codex.member') }}</NTag>
            </div>
            <ul v-if="f.commonKnowledge?.length" class="codex-ck">
              <li v-for="(line, i) in f.commonKnowledge" :key="i">{{ line }}</li>
            </ul>
          </div>
        </template>
        <div v-else class="hint">{{ t('play.codex.factionsNone') }}</div>
      </div>
      <div class="side-section">
        <h4><Backpack :size="13" /> {{ t('play.codex.items') }}</h4>
        <template v-if="codex.items?.length">
          <div v-for="it in codex.items" :key="it.name" class="codex-region">
            <div class="codex-region-head">
              <b>{{ it.name }}</b>
              <span class="muted">×{{ it.count }}</span>
            </div>
            <div v-if="it.description" class="codex-item-desc">{{ it.description }}</div>
          </div>
        </template>
        <div v-else class="hint">{{ t('play.codex.itemsNone') }}</div>
      </div>
      <div class="side-section">
        <h4><Flag :size="13" /> {{ t('play.sideQuests.title') }}</h4>
        <template v-if="sideQuestList.length">
          <div v-for="q in sideQuestList" :key="q.id" class="codex-region">
            <div class="codex-region-head">
              <b>{{ q.title }}</b>
              <NTag size="tiny" :type="q.status === 'completed' ? 'success' : (q.status === 'failed' ? 'error' : 'info')" :bordered="false">
                {{ questStatusLabel(q.status) }}
              </NTag>
            </div>
            <div v-if="q.goal" class="codex-item-desc">{{ t('play.sideQuests.goal') }}：{{ q.goal }}</div>
            <ul v-if="q.steps?.length" class="codex-ck">
              <li v-for="(step, i) in q.steps" :key="i">{{ step }}</li>
            </ul>
            <div v-if="q.result" class="codex-item-desc">{{ t('play.sideQuests.result') }}：{{ q.result }}</div>
          </div>
        </template>
        <div v-else class="hint">{{ t('play.sideQuests.empty') }}</div>
      </div>
      <div class="side-section">
        <h4><ListTree :size="13" /> {{ t('play.facts.clues') }}</h4>
        <template v-if="facts.clues?.length">
          <div v-for="c in facts.clues" :key="c.id" class="panel-line">{{ c.content }}</div>
        </template>
        <div v-else class="hint">{{ t('play.facts.noClues') }}</div>
      </div>
      <div class="side-section">
        <h4><Compass :size="13" /> {{ t('play.facts.facts') }}</h4>
        <template v-if="facts.facts?.length">
          <div v-for="(f, i) in facts.facts" :key="i" class="panel-line">{{ f }}</div>
        </template>
        <div v-else class="hint">{{ t('play.facts.noFacts') }}</div>
      </div>
      <div class="side-section">
        <h4><Users :size="13" /> {{ t('play.facts.people') }}</h4>
        <template v-if="peopleList.length">
          <div v-for="p in peopleList" :key="p.name" class="panel-line">
            <b>{{ p.name }}</b>
            <span v-if="p.role" class="muted"> · {{ p.role }}</span>
            <span v-if="p.statusLabel" class="muted"> · {{ p.statusLabel }}</span>
            <div v-if="p.aliases?.length" class="sub-line">{{ t('play.codex.aliases') }}：{{ p.aliases.join('、') }}</div>
            <div v-if="p.regionPath?.length" class="sub-line">{{ t('play.codex.region') }}：{{ p.regionPath.join(' › ') }}</div>
          </div>
        </template>
        <div v-else class="hint">{{ t('play.facts.noPeople') }}</div>
      </div>
      <div class="side-section">
        <h4><Flag :size="13" /> {{ t('play.facts.threats') }}</h4>
        <template v-if="facts.threats?.length">
          <div v-for="th in facts.threats" :key="th.name" class="panel-line">
            <b>{{ th.name }}</b> {{ th.step }}/{{ th.total }}
            <span v-if="th.current" class="muted"> · {{ th.current }}</span>
            <div v-if="th.next" class="sub-line">{{ t('play.facts.next', { next: th.next }) }}</div>
          </div>
        </template>
        <div v-else class="hint">{{ t('play.facts.noThreats') }}</div>
      </div>
    </NTabPane>

    <NTabPane name="memories" :tab="t('play.tabs.memories')">
      <NAlert v-if="memoriesError" type="error" :bordered="false" class="mini-alert">{{ memoriesError }}</NAlert>
      <template v-if="memories.length">
        <div v-for="m in memories" :key="m.id" class="memory-item">
          <div class="memory-meta">{{ m.time }}<span v-if="m.emotion"> · {{ m.emotion }}</span></div>
          <div>{{ m.note }}</div>
        </div>
      </template>
      <div v-else class="hint">{{ t('play.memories.none') }}</div>
    </NTabPane>

    <NTabPane name="impressions" :tab="t('play.tabs.impressions')">
      <NAlert v-if="impressionsError" type="error" :bordered="false" class="mini-alert">{{ impressionsError }}</NAlert>
      <template v-if="impressionsList.length">
        <div v-for="im in impressionsList" :key="im.key" class="panel-line impression-item">
          <div>
            <b>{{ im.name }}</b>
            <span v-if="im.attitude" class="muted"> · {{ im.attitude }}</span>
          </div>
          <div class="impression-tags">
            <NTag v-if="im.knowsIdentity" size="tiny" type="warning" :bordered="false">{{ t('play.impressions.knowsIdentity') }}</NTag>
            <NTag v-if="im.secretCount" size="tiny" :bordered="false">{{ t('play.impressions.knowsSecrets', { n: im.secretCount }) }}</NTag>
          </div>
          <div v-if="im.summary" class="muted small-text">{{ im.summary }}</div>
        </div>
      </template>
      <div v-else class="hint">{{ t('play.impressions.none') }}</div>
    </NTabPane>

    <NTabPane name="events" :tab="t('play.tabs.events')">
      <template v-if="events.length">
        <div v-for="e in events" :key="e.id" class="event-item">
          <span class="event-time">{{ String(e.hour).padStart(2, '0') }}:{{ String(e.minute).padStart(2, '0') }}</span>
          <span>{{ e.summary }}</span>
        </div>
      </template>
      <div v-else class="hint">{{ t('play.events.none') }}</div>
    </NTabPane>
  </NTabs>

  <p class="side-hint">{{ t('play.hintText') }}</p>
  </aside>
</template>
