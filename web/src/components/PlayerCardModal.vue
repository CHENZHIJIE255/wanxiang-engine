<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useMessage } from 'naive-ui'
import {
  NModal, NCard, NInput, NButton, NSpin, NSelect, NPopconfirm, NInputNumber, NSwitch
} from 'naive-ui'
import { UserRoundPen, Save, X, Sparkles } from 'lucide-vue-next'
import { api, postJson } from '../api'

const props = defineProps({
  show: { type: Boolean, default: false }
})
const emit = defineEmits(['update:show', 'saved'])
const { t } = useI18n()
const message = useMessage()

const loading = ref(false)
const saving = ref(false)
const savedMode = ref('preset')
const customizing = ref(false)
const keepOriginalAs = ref('party')
const originalName = ref('')
const originalPlayerId = ref('')
const options = ref({ actors: [], regions: [], worldItems: [] })

const assistantPrompt = ref('')
const assistantBusy = ref(false)
const assistantSnapshot = ref(null)

const form = reactive(createEmptyForm())

function createEmptyForm() {
  return {
    name: '', publicName: '', trueName: '', trueIdentity: '', role: '',
    regionId: null, aliases: '', gender: '', age: '', appearance: '',
    persona: '', examples: '', abilities: '', constraints: '',
    itemsDetailed: [],
    currentGoal: '', currentWeight: 50,
    arcGoal: '', arcWeight: 90,
    ultimateGoal: '', ultimateWeight: 100,
    hp: 100, stability: 100,
    secrets: [], beliefs: [], relations: [],
    coverName: '', coverJob: '', coverLanguage: '', coverDocuments: ''
  }
}

const isCustomActive = computed(() => savedMode.value === 'new')
const isCustomView = computed(() => isCustomActive.value || customizing.value)
const keepOptions = computed(() => [
  { label: t('play.playerCard.keepParty'), value: 'party' },
  { label: t('play.playerCard.keepNpc'), value: 'npc' }
])
const actorOptions = computed(() => (options.value.actors || []).map(a => ({
  label: a.role ? `${a.name} · ${a.role}` : a.name,
  value: a.id
})))
const regionOptions = computed(() => (options.value.regions || []).map(r => ({
  label: r.name, value: r.id
})))
const worldItemOptions = computed(() => (options.value.worldItems || []).map(k => ({
  label: k, value: k
})))
const attitudeOptions = computed(() => ['neutral', 'wary', 'friendly', 'trusted', 'hostile', 'afraid', 'suspicious', 'cooperative']
  .map(v => ({ label: t(`play.playerCard.attitude_${v}`), value: v })))
const layerOptions = computed(() => [
  { label: t('play.playerCard.layerCore'), value: 'CORE_WORLDVIEW' },
  { label: t('play.playerCard.layerCommon'), value: 'COMMON' },
  { label: t('play.playerCard.layerCurrent'), value: 'CURRENT' }
])
const truthOptions = computed(() => [
  { label: t('play.playerCard.truthTrue'), value: 'TRUE' },
  { label: t('play.playerCard.truthFalse'), value: 'FALSE' },
  { label: t('play.playerCard.truthUnknown'), value: 'UNKNOWN' }
])

function splitLines(v) {
  return String(v || '').split(/[\r\n]+/).map(s => s.trim()).filter(Boolean)
}
function splitList(v) {
  return String(v || '').split(/[\r\n,，]+/).map(s => s.trim()).filter(Boolean)
}

function setFormFromCard(c) {
  form.name = c.name ?? ''
  form.publicName = c.publicName ?? ''
  form.trueName = c.trueName ?? ''
  form.trueIdentity = c.trueIdentity ?? ''
  form.role = c.role ?? ''
  form.regionId = c.regionId || null
  form.aliases = (c.aliases || []).join('\n')
  form.gender = c.gender ?? ''
  form.age = c.age ?? ''
  form.appearance = c.appearance ?? ''
  form.persona = c.persona ?? ''
  form.examples = c.examples ?? ''
  form.abilities = (c.abilities || []).join('\n')
  form.constraints = (c.constraints || []).join('\n')
  const detailed = Array.isArray(c.itemsDetailed) && c.itemsDetailed.length
    ? c.itemsDetailed
    : (c.items || []).map(n => ({ name: n, count: 1, worldItem: '' }))
  form.itemsDetailed = detailed.map(it => ({
    name: it.name || '', count: Number(it.count) || 1, worldItem: it.worldItem || ''
  }))
  form.ultimateGoal = c.ultimateGoal ?? ''
  form.ultimateWeight = Number(c.ultimateWeight ?? 100)
  form.arcGoal = c.arcGoal ?? ''
  form.arcWeight = Number(c.arcWeight ?? 90)
  form.currentGoal = c.currentGoal ?? ''
  form.currentWeight = Number(c.currentWeight ?? 50)
  form.hp = Number(c.stats?.hp ?? 100)
  form.stability = Number(c.stats?.stability ?? 100)
  form.secrets = (c.secrets || []).map(s => ({
    text: s.text || '',
    keywordsText: (s.keywords || []).join('，'),
    knownBy: Array.isArray(s.knownBy) ? s.knownBy.filter(id => id !== c.playerId) : []
  }))
  form.beliefs = (c.beliefs || []).map(b => ({
    text: b.text || '',
    layer: b.layer || 'CURRENT',
    certainty: Number(b.certainty ?? 0.7),
    truthValue: b.truthValue || 'UNKNOWN',
    source: b.source || '',
    falsifiable: b.falsifiable !== false
  }))
  form.relations = (c.relations || []).map(r => ({
    subject: r.subject || null,
    knownAs: r.knownAs || '',
    knowsIdentity: !!r.knowsIdentity,
    attitude: r.attitude || 'neutral',
    text: r.text || '',
    how: r.how || ''
  }))
  form.coverName = c.coverName ?? ''
  form.coverJob = c.coverJob ?? ''
  form.coverLanguage = c.coverLanguage ?? ''
  form.coverDocuments = (c.coverDocuments || []).join('\n')
}

function cardFields() {
  return {
    name: form.name.trim(), role: form.role.trim(),
    publicName: form.publicName.trim(), trueName: form.trueName.trim(),
    trueIdentity: form.trueIdentity.trim(), regionId: form.regionId || '',
    aliases: splitLines(form.aliases),
    gender: form.gender.trim(), age: form.age.trim(), appearance: form.appearance.trim(),
    persona: form.persona.trim(), examples: form.examples.trim(),
    abilities: splitList(form.abilities), constraints: splitLines(form.constraints),
    itemsDetailed: form.itemsDetailed
      .filter(it => it.name && String(it.name).trim())
      .map(it => ({
        name: String(it.name).trim(),
        count: Math.max(1, Math.min(999, Number(it.count) || 1)),
        worldItem: it.worldItem || ''
      })),
    ultimateGoal: form.ultimateGoal.trim(), ultimateWeight: Number(form.ultimateWeight ?? 100),
    arcGoal: form.arcGoal.trim(), arcWeight: Number(form.arcWeight ?? 90),
    currentGoal: form.currentGoal.trim(), currentWeight: Number(form.currentWeight ?? 50),
    hp: Number(form.hp ?? 100), stability: Number(form.stability ?? 100),
    stats: { hp: Number(form.hp ?? 100), stability: Number(form.stability ?? 100) },
    secrets: form.secrets
      .filter(s => s.text && s.text.trim())
      .map(s => ({
        text: s.text.trim(),
        keywords: splitList(s.keywordsText),
        knownBy: Array.isArray(s.knownBy) ? s.knownBy : []
      })),
    beliefs: form.beliefs
      .filter(b => b.text && b.text.trim())
      .map(b => ({
        text: b.text.trim(),
        layer: b.layer || 'CURRENT',
        certainty: Math.max(0, Math.min(1, Number(b.certainty ?? 0.7))),
        truthValue: b.truthValue || 'UNKNOWN',
        source: (b.source || '').trim(),
        falsifiable: b.falsifiable !== false
      })),
    relations: form.relations
      .filter(r => r.subject)
      .map(r => ({
        subject: r.subject,
        knownAs: (r.knownAs || '').trim(),
        knowsIdentity: !!r.knowsIdentity,
        attitude: r.attitude || 'neutral',
        text: (r.text || '').trim(),
        how: (r.how || '').trim()
      })),
    coverName: form.coverName.trim(), coverJob: form.coverJob.trim(),
    coverLanguage: form.coverLanguage.trim(), coverDocuments: splitLines(form.coverDocuments)
  }
}

async function loadCard() {
  loading.value = true
  try {
    const c = await api('/api/player-card')
    savedMode.value = c.mode === 'new' ? 'new' : 'preset'
    customizing.value = false
    keepOriginalAs.value = c.keepOriginalAs === 'npc' ? 'npc' : 'party'
    originalName.value = c.originalName || ''
    originalPlayerId.value = c.originalPlayerId || ''
    options.value = c.options || { actors: [], regions: [], worldItems: [] }
    setFormFromCard(c)
    assistantSnapshot.value = null
  } catch (e) {
    message.error(t('play.playerCard.readFailed', { msg: e.message }))
    emit('update:show', false)
  } finally {
    loading.value = false
  }
}

function startCustom() {
  customizing.value = true
  keepOriginalAs.value = 'party'
  Object.assign(form, createEmptyForm())
  form.itemsDetailed = []
  assistantPrompt.value = ''
  assistantSnapshot.value = null
}

function addItem() {
  form.itemsDetailed.push({ name: '', count: 1, worldItem: '' })
}
function addSecret() {
  form.secrets.push({ text: '', keywordsText: '', knownBy: [] })
}
function addBelief() {
  form.beliefs.push({ text: '', layer: 'CURRENT', certainty: 0.7, truthValue: 'UNKNOWN', source: '', falsifiable: true })
}
function addRelation() {
  form.relations.push({ subject: null, knownAs: '', knowsIdentity: false, attitude: 'neutral', text: '', how: '' })
}

function snapshotForm() {
  return JSON.parse(JSON.stringify({
    form, keepOriginalAs: keepOriginalAs.value
  }))
}
function restoreAssistantSnapshot() {
  if (!assistantSnapshot.value) return
  const snap = assistantSnapshot.value
  Object.assign(form, JSON.parse(JSON.stringify(snap.form)))
  keepOriginalAs.value = snap.keepOriginalAs
  assistantSnapshot.value = null
  message.success(t('play.playerCard.assistantUndone'))
}

function applyAssistantCard(card, fillOnly) {
  if (!card) return
  const scalarKeys = [
    'name', 'publicName', 'trueName', 'trueIdentity', 'role', 'gender', 'age', 'appearance',
    'persona', 'examples', 'currentGoal', 'ultimateGoal', 'arcGoal',
    'coverName', 'coverJob', 'coverLanguage'
  ]
  for (const key of scalarKeys) {
    const val = card[key]
    if (val === undefined || val === null) continue
    if (!fillOnly || !String(form[key] ?? '').trim()) form[key] = String(val)
  }
  if (card.regionId !== undefined && (!fillOnly || !form.regionId)) {
    form.regionId = card.regionId || null
  }
  const listKeys = ['abilities', 'constraints', 'aliases', 'coverDocuments']
  for (const key of listKeys) {
    const val = card[key]
    if (!Array.isArray(val)) continue
    const text = (key === 'constraints' || key === 'coverDocuments') ? val.join('\n') : val.join('\n')
    if (!fillOnly || !String(form[key] ?? '').trim()) form[key] = text
  }
  if (Array.isArray(card.itemsDetailed)) {
    const currentEmpty = !form.itemsDetailed.some(it => String(it.name || '').trim())
    if (!fillOnly || currentEmpty) {
      form.itemsDetailed = card.itemsDetailed.map(it => ({
        name: it.name || '', count: Number(it.count) || 1, worldItem: it.worldItem || ''
      }))
    }
  }
  if (!fillOnly || !form.secrets.length) {
    if (Array.isArray(card.secrets)) {
      form.secrets = card.secrets.map(s => ({
        text: s.text || '',
        keywordsText: (s.keywords || []).join('，'),
        knownBy: Array.isArray(s.knownBy) ? s.knownBy : []
      }))
    }
  }
  if (!fillOnly || !form.beliefs.length) {
    if (Array.isArray(card.beliefs)) {
      form.beliefs = card.beliefs.map(b => ({
        text: b.text || '', layer: b.layer || 'CURRENT', certainty: Number(b.certainty ?? 0.7),
        truthValue: b.truthValue || 'UNKNOWN', source: b.source || '', falsifiable: b.falsifiable !== false
      }))
    }
  }
  if (!fillOnly || !form.relations.length) {
    if (Array.isArray(card.relations)) {
      form.relations = card.relations.map(r => ({
        subject: r.subject || null, knownAs: r.knownAs || '', knowsIdentity: !!r.knowsIdentity,
        attitude: r.attitude || 'neutral', text: r.text || '', how: r.how || ''
      }))
    }
  }
  const numKeys = ['currentWeight', 'ultimateWeight', 'arcWeight']
  for (const key of numKeys) {
    if (card[key] === undefined || card[key] === null) continue
    if (!fillOnly) form[key] = Number(card[key])
  }
  if (card.stats && typeof card.stats === 'object') {
    if (!fillOnly) {
      form.hp = Number(card.stats.hp ?? 100)
      form.stability = Number(card.stats.stability ?? 100)
    }
  } else if (!fillOnly && card.hp !== undefined && card.stability !== undefined) {
    form.hp = Number(card.hp)
    form.stability = Number(card.stability)
  }
}

async function runAssistant(mode) {
  if (assistantBusy.value) return
  if (!assistantPrompt.value.trim()) {
    message.warning(t('play.playerCard.assistantEmptyPrompt'))
    return
  }
  assistantBusy.value = true
  try {
    const res = await postJson('/api/player-card/assist', {
      instruction: assistantPrompt.value.trim(),
      mode,
      card: cardFields()
    })
    assistantSnapshot.value = snapshotForm()
    applyAssistantCard(res.card || {}, mode === 'fillEmpty')
    message.success(t('play.playerCard.assistantDone'))
  } catch (e) {
    message.error(t('play.playerCard.assistantFailed', { msg: e.message }))
  } finally {
    assistantBusy.value = false
  }
}

async function save() {
  saving.value = true
  try {
    const body = {
      mode: 'new',
      keepOriginalAs: keepOriginalAs.value,
      ...cardFields()
    }
    await postJson('/api/player-card', body)
    message.success(t('play.playerCard.saved'))
    emit('update:show', false)
    emit('saved')
  } catch (e) {
    message.error(t('play.playerCard.saveFailed', { msg: e.message }))
  } finally {
    saving.value = false
  }
}

async function restoreOriginal() {
  saving.value = true
  try {
    await postJson('/api/player-card', { mode: 'restore' })
    message.success(t('play.playerCard.restored'))
    await loadCard()
    emit('saved')
  } catch (e) {
    message.error(t('play.playerCard.saveFailed', { msg: e.message }))
  } finally {
    saving.value = false
  }
}

watch(() => props.show, (v) => {
  if (v) loadCard()
})
</script>

<template>
  <NModal :show="show" @update:show="v => emit('update:show', v)" :mask-closable="!saving">
    <NCard class="modal-card" :bordered="false" role="dialog" aria-modal="true">
      <div class="modal-title-row">
        <div class="modal-title">
          <span class="modal-icon"><UserRoundPen :size="18" /></span>
          <h2>{{ t('play.playerCard.title') }}</h2>
        </div>
        <button class="icon-btn" type="button" @click="emit('update:show', false)"><X :size="18" /></button>
      </div>
      <p class="modal-hint">{{ t('play.playerCard.hint') }}</p>
      <NSpin :show="loading">
        <div class="form-grid player-card-grid">
          <template v-if="isCustomActive">
            <div class="full modal-hint" style="margin: 0;">
              {{ t('play.playerCard.currentNewHint', { name: form.name || '…', original: originalName || '—', role: keepOriginalAs === 'npc' ? t('play.playerCard.keepNpc') : t('play.playerCard.keepParty') }) }}
            </div>
            <label>{{ t('play.playerCard.keepOriginalAs') }}
              <NSelect v-model:value="keepOriginalAs" :options="keepOptions" />
            </label>
          </template>
          <template v-else-if="customizing">
            <div class="full modal-hint" style="margin: 0;">{{ t('play.playerCard.modeHint') }}</div>
            <label>{{ t('play.playerCard.keepOriginalAs') }}
              <NSelect v-model:value="keepOriginalAs" :options="keepOptions" />
            </label>
          </template>
          <template v-else>
            <div class="full modal-hint" style="margin: 0;">{{ t('play.playerCard.presetHint', { name: form.name || '…' }) }}</div>
          </template>

          <template v-if="isCustomView">
            <div class="full assistant-box">
              <div class="assistant-head">
                <span class="assistant-title"><Sparkles :size="14" /> {{ t('play.playerCard.assistantTitle') }}</span>
                <span class="modal-hint" style="margin: 0;">{{ t('play.playerCard.assistantHint') }}</span>
              </div>
              <NInput v-model:value="assistantPrompt" type="textarea" :maxlength="2000"
                      :autosize="{ minRows: 2, maxRows: 5 }" :placeholder="t('play.playerCard.assistantPlaceholder')" />
              <div class="assistant-actions">
                <NButton size="small" type="primary" :loading="assistantBusy" @click="runAssistant('generate')">
                  {{ t('play.playerCard.assistantGenerate') }}
                </NButton>
                <NButton size="small" secondary :disabled="assistantBusy" @click="runAssistant('fillEmpty')">
                  {{ t('play.playerCard.assistantFill') }}
                </NButton>
                <NButton v-if="assistantSnapshot" size="small" quaternary :disabled="assistantBusy" @click="restoreAssistantSnapshot">
                  {{ t('play.playerCard.assistantUndo') }}
                </NButton>
              </div>
            </div>
            <div class="full section-label">{{ t('play.playerCard.sectionIdentity') }}</div>
          </template>

          <label>{{ t('play.playerCard.name') }}<NInput v-model:value="form.name" :maxlength="40" :disabled="!isCustomView" /></label>
          <label>{{ t('play.playerCard.role') }}<NInput v-model:value="form.role" :maxlength="200" :disabled="!isCustomView" /></label>
          <template v-if="isCustomView">
            <label>{{ t('play.playerCard.publicName') }}<NInput v-model:value="form.publicName" :maxlength="100" /></label>
            <label>{{ t('play.playerCard.trueIdentity') }}<NInput v-model:value="form.trueIdentity" :maxlength="200" /></label>
            <label>{{ t('play.playerCard.trueName') }}<NInput v-model:value="form.trueName" :maxlength="40" /></label>
            <label>{{ t('play.playerCard.region') }}
              <NSelect v-model:value="form.regionId" :options="regionOptions" clearable :placeholder="t('play.playerCard.regionNone')" />
            </label>
          </template>
          <label>{{ t('play.playerCard.gender') }}<NInput v-model:value="form.gender" :maxlength="20" :disabled="!isCustomView" /></label>
          <label>{{ t('play.playerCard.age') }}<NInput v-model:value="form.age" :maxlength="20" :disabled="!isCustomView" /></label>
          <label class="full">{{ t('play.playerCard.appearance') }}<NInput v-model:value="form.appearance" type="textarea" :maxlength="600" :autosize="{ minRows: 2, maxRows: 4 }" :disabled="!isCustomView" /></label>
          <label v-if="isCustomView" class="full">{{ t('play.playerCard.aliases') }}<NInput v-model:value="form.aliases" type="textarea" :autosize="{ minRows: 2, maxRows: 4 }" /></label>

          <template v-if="isCustomView">
            <div class="full section-label">{{ t('play.playerCard.sectionPersona') }}</div>
          </template>
          <label class="full">{{ t('play.playerCard.persona') }}<NInput v-model:value="form.persona" type="textarea" :maxlength="4000" :autosize="{ minRows: 3, maxRows: 7 }" :disabled="!isCustomView" /></label>
          <label v-if="isCustomView" class="full">{{ t('play.playerCard.examples') }}<NInput v-model:value="form.examples" type="textarea" :maxlength="4000" :autosize="{ minRows: 2, maxRows: 6 }" /></label>

          <template v-if="isCustomView">
            <div class="full section-label">{{ t('play.playerCard.sectionAbilities') }}</div>
          </template>
          <label>{{ t('play.playerCard.abilities') }}<NInput v-model:value="form.abilities" type="textarea" :autosize="{ minRows: 2, maxRows: 4 }" :disabled="!isCustomView" /></label>
          <label>{{ t('play.playerCard.constraints') }}<NInput v-model:value="form.constraints" type="textarea" :autosize="{ minRows: 2, maxRows: 4 }" :disabled="!isCustomView" /></label>

          <template v-if="isCustomView">
            <div class="full section-label">{{ t('play.playerCard.sectionItems') }}</div>
            <div class="full dynamic-list">
              <div v-for="(it, i) in form.itemsDetailed" :key="'item' + i" class="dynamic-row">
                <NInput v-model:value="it.name" :maxlength="80" :placeholder="t('play.playerCard.itemName')" />
                <NInputNumber v-model:value="it.count" :min="1" :max="999" style="width: 110px;" />
                <NSelect v-model:value="it.worldItem" :options="worldItemOptions" clearable
                         :placeholder="t('play.playerCard.itemWorldItem')" />
                <NButton quaternary size="small" @click="form.itemsDetailed.splice(i, 1)">{{ t('play.playerCard.remove') }}</NButton>
              </div>
              <NButton size="small" dashed @click="addItem">+ {{ t('play.playerCard.addItem') }}</NButton>
            </div>
            <div class="full section-label">{{ t('play.playerCard.sectionMotives') }}</div>
            <label>{{ t('play.playerCard.currentGoal') }}<NInput v-model:value="form.currentGoal" :maxlength="500" /></label>
            <label>{{ t('play.playerCard.weight') }}<NInputNumber v-model:value="form.currentWeight" :min="0" :max="100" style="width: 100%;" /></label>
            <label>{{ t('play.playerCard.arcGoal') }}<NInput v-model:value="form.arcGoal" :maxlength="500" /></label>
            <label>{{ t('play.playerCard.weight') }}<NInputNumber v-model:value="form.arcWeight" :min="0" :max="100" style="width: 100%;" /></label>
            <label>{{ t('play.playerCard.ultimateGoal') }}<NInput v-model:value="form.ultimateGoal" :maxlength="500" /></label>
            <label>{{ t('play.playerCard.weight') }}<NInputNumber v-model:value="form.ultimateWeight" :min="0" :max="100" style="width: 100%;" /></label>
            <label>{{ t('play.playerCard.hp') }}<NInputNumber v-model:value="form.hp" :min="0" :max="9999" style="width: 100%;" /></label>
            <label>{{ t('play.playerCard.stability') }}<NInputNumber v-model:value="form.stability" :min="0" :max="9999" style="width: 100%;" /></label>

            <div class="full section-label">{{ t('play.playerCard.sectionSecrets') }}</div>
            <div class="full modal-hint" style="margin: 0;">{{ t('play.playerCard.secretsHint') }}</div>
            <div class="full dynamic-list">
              <div v-for="(s, i) in form.secrets" :key="'secret' + i" class="dynamic-card">
                <NInput v-model:value="s.text" type="textarea" :maxlength="300" :autosize="{ minRows: 2, maxRows: 4 }"
                        :placeholder="t('play.playerCard.secretText')" />
                <div class="dynamic-row">
                  <NInput v-model:value="s.keywordsText" :placeholder="t('play.playerCard.secretKeywords')" />
                  <NSelect v-model:value="s.knownBy" multiple :options="actorOptions" :max-tag-count="2"
                           :placeholder="t('play.playerCard.secretKnownBy')" />
                  <NButton quaternary size="small" @click="form.secrets.splice(i, 1)">{{ t('play.playerCard.remove') }}</NButton>
                </div>
              </div>
              <NButton size="small" dashed @click="addSecret">+ {{ t('play.playerCard.addSecret') }}</NButton>
            </div>

            <div class="full section-label">{{ t('play.playerCard.sectionBeliefs') }}</div>
            <div class="full dynamic-list">
              <div v-for="(b, i) in form.beliefs" :key="'belief' + i" class="dynamic-card">
                <NInput v-model:value="b.text" :maxlength="300" :placeholder="t('play.playerCard.beliefText')" />
                <div class="dynamic-row">
                  <NSelect v-model:value="b.layer" :options="layerOptions" />
                  <NSelect v-model:value="b.truthValue" :options="truthOptions" />
                  <NInputNumber v-model:value="b.certainty" :min="0" :max="1" :step="0.1" style="width: 110px;" />
                  <NInput v-model:value="b.source" :maxlength="120" :placeholder="t('play.playerCard.beliefSource')" />
                  <span class="switch-label">{{ t('play.playerCard.beliefFalsifiable') }}<NSwitch v-model:value="b.falsifiable" size="small" /></span>
                  <NButton quaternary size="small" @click="form.beliefs.splice(i, 1)">{{ t('play.playerCard.remove') }}</NButton>
                </div>
              </div>
              <NButton size="small" dashed @click="addBelief">+ {{ t('play.playerCard.addBelief') }}</NButton>
            </div>

            <div class="full section-label">{{ t('play.playerCard.sectionRelations') }}</div>
            <div class="full modal-hint" style="margin: 0;">{{ t('play.playerCard.relationsHint') }}</div>
            <div class="full dynamic-list">
              <div v-for="(r, i) in form.relations" :key="'rel' + i" class="dynamic-card">
                <div class="dynamic-row">
                  <NSelect v-model:value="r.subject" :options="actorOptions" filterable :placeholder="t('play.playerCard.relationSubject')" />
                  <NInput v-model:value="r.knownAs" :maxlength="80" :placeholder="t('play.playerCard.relationKnownAs')" />
                  <NSelect v-model:value="r.attitude" :options="attitudeOptions" />
                  <span class="switch-label">{{ t('play.playerCard.relationKnowsIdentity') }}<NSwitch v-model:value="r.knowsIdentity" size="small" /></span>
                  <NButton quaternary size="small" @click="form.relations.splice(i, 1)">{{ t('play.playerCard.remove') }}</NButton>
                </div>
                <NInput v-model:value="r.text" :maxlength="300" :placeholder="t('play.playerCard.relationText')" />
                <NInput v-model:value="r.how" :maxlength="200" :placeholder="t('play.playerCard.relationHow')" />
              </div>
              <NButton size="small" dashed @click="addRelation">+ {{ t('play.playerCard.addRelation') }}</NButton>
            </div>

            <div class="full section-label">{{ t('play.playerCard.sectionCover') }}</div>
          </template>

          <label>{{ t('play.playerCard.coverName') }}<NInput v-model:value="form.coverName" :maxlength="100" :disabled="!isCustomView" /></label>
          <label>{{ t('play.playerCard.coverJob') }}<NInput v-model:value="form.coverJob" :maxlength="150" :disabled="!isCustomView" /></label>
          <label>{{ t('play.playerCard.coverLanguage') }}<NInput v-model:value="form.coverLanguage" :maxlength="150" :disabled="!isCustomView" /></label>
          <label v-if="!isCustomView">{{ t('play.playerCard.currentGoal') }}<NInput v-model:value="form.currentGoal" :maxlength="500" disabled /></label>
          <label class="full">{{ t('play.playerCard.coverDocs') }}<NInput v-model:value="form.coverDocuments" type="textarea" :autosize="{ minRows: 2, maxRows: 4 }" :disabled="!isCustomView" /></label>
        </div>
      </NSpin>
      <div class="modal-actions">
        <NPopconfirm v-if="isCustomActive" @positive-click="restoreOriginal">
          <template #trigger>
            <NButton secondary :disabled="saving || loading">{{ t('play.playerCard.restoreOriginal') }}</NButton>
          </template>
          {{ t('play.playerCard.restoreConfirm') }}
        </NPopconfirm>
        <NButton v-if="!isCustomView" secondary :disabled="loading" @click="emit('update:show', false)">{{ t('common.cancel') }}</NButton>
        <NButton v-if="!isCustomView" type="primary" :disabled="loading" @click="startCustom">{{ t('play.playerCard.startCustom') }}</NButton>
        <template v-else>
          <NButton secondary :disabled="saving || assistantBusy" @click="customizing ? loadCard() : emit('update:show', false)">{{ t('common.cancel') }}</NButton>
          <NButton type="primary" :loading="saving" :disabled="loading || assistantBusy" @click="save">
            <template #icon><Save :size="15" /></template>
            {{ t('play.playerCard.saveCustom') }}
          </NButton>
        </template>
      </div>
    </NCard>
  </NModal>
</template>

<style scoped>
.player-card-grid { gap: 10px 14px; }
.section-label {
  margin-top: 6px; padding-top: 10px; border-top: 1px solid rgba(255, 255, 255, 0.08);
  color: #f1e7d2; font-size: 12.5px; font-weight: 600;
}
.assistant-box {
  display: flex; flex-direction: column; gap: 8px; margin-bottom: 4px; padding: 10px 12px;
  border: 1px solid rgba(212, 175, 55, 0.28); border-radius: 10px; background: rgba(212, 175, 55, 0.06);
}
.assistant-head { display: flex; flex-direction: column; gap: 3px; }
.assistant-title { display: inline-flex; align-items: center; gap: 5px; color: #f1e7d2; font-size: 12.5px; font-weight: 600; }
.assistant-actions { display: flex; flex-wrap: wrap; gap: 8px; }
.dynamic-list { display: flex; flex-direction: column; gap: 8px; align-items: flex-start; }
.dynamic-card { display: flex; flex-direction: column; gap: 6px; width: 100%; padding: 8px; border: 1px solid rgba(255, 255, 255, 0.08); border-radius: 8px; }
.dynamic-row { display: flex; flex-wrap: wrap; gap: 6px; align-items: center; width: 100%; }
.dynamic-row > .n-input, .dynamic-row > .n-select { flex: 1; min-width: 120px; }
.switch-label { display: inline-flex; align-items: center; gap: 5px; color: var(--dim); font-size: 12px; white-space: nowrap; }
</style>
