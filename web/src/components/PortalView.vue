<script setup>
import { ref, computed, onMounted, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useMessage } from 'naive-ui'
import { NButton, NAlert, NSpin, NTag, NPopconfirm } from 'naive-ui'
import {
  LibraryBig, RefreshCw, Upload, Download, Play, BookOpen,
  Map, Users, GitBranch, Flag, Clock3, Sparkles, Feather, KeyRound, Trash2
} from 'lucide-vue-next'
import LanguageSwitch from './LanguageSwitch.vue'
import { api } from '../api'

const emit = defineEmits(['enter', 'edit', 'setup'])
const { t, locale } = useI18n()
const message = useMessage()

const scenarios = ref([])
const health = ref(null)
const llmSettings = ref(null)
const loading = ref(false)
const openingId = ref('')
const deletingId = ref('')
const importing = ref(false)
const notice = ref({ kind: '', text: '' })
const fileInput = ref(null)

const llmLabel = computed(() => {
  if (!health.value) return ''
  return health.value.llm === 'mock'
    ? t('portal.llmMock')
    : t('portal.llmModel', { model: health.value.model })
})

function totalTime(save) {
  return `${String(save.hour ?? 0).padStart(2, '0')}:${String(save.minute ?? 0).padStart(2, '0')}`
}

function scenarioName(s) {
  return s.name || s.id || t('portal.unnamed')
}

function updateTitle() {
  document.title = t('portal.title')
}

async function loadPortal() {
  loading.value = true
  notice.value = { kind: '', text: '' }
  try {
    const [h, list, settings] = await Promise.all([
      api('/api/health'), api('/api/scenarios'), api('/api/settings/llm').catch(() => null)
    ])
    health.value = h
    scenarios.value = list || []
    llmSettings.value = settings
  } catch (e) {
    notice.value = { kind: 'error', text: t('portal.readError', { msg: e.message }) }
  } finally {
    loading.value = false
  }
}

async function openScenario(s) {
  if (openingId.value) return
  openingId.value = s.id
  notice.value = { kind: '', text: '' }
  try {
    if (!s.active) {
      const ts = await api('/api/turn/status').catch(() => ({ running: false }))
      if (ts?.running) {
        notice.value = { kind: 'info', text: t('portal.waitingTurn', { name: scenarioName(s) }) }
        while (true) {
          await new Promise(r => setTimeout(r, 1500))
          if (openingId.value !== s.id) return
          const st = await api('/api/turn/status').catch(() => ({ running: false }))
          if (!st?.running) break
        }
      }
    }
    await api(`/api/scenarios/${encodeURIComponent(s.id)}/open`, { method: 'POST' })
    emit('enter')
  } catch (e) {
    notice.value = { kind: 'error', text: t('portal.openError', { msg: e.message }) }
    message.error(e.message)
  } finally {
    if (openingId.value === s.id) openingId.value = ''
  }
}

function explainActiveDelete(s) {
  notice.value = { kind: 'info', text: t('portal.deleteActiveHint') }
}

async function deleteScenario(s) {
  if (!s || deletingId.value) return
  deletingId.value = s.id
  notice.value = { kind: '', text: '' }
  try {
    const d = await api(`/api/scenarios/${encodeURIComponent(s.id)}`, { method: 'DELETE' })
    await loadPortal()
    notice.value = { kind: 'success', text: t('portal.deleteSuccess', { name: d?.scenario || scenarioName(s) }) }
  } catch (e) {
    notice.value = { kind: 'error', text: t('portal.deleteError', { msg: e.message }) }
    message.error(e.message)
  } finally {
    deletingId.value = ''
  }
}

function pickFile() {
  fileInput.value?.click()
}

async function onFileChange(e) {
  const file = e.target.files?.[0]
  if (!file) return
  importing.value = true
  notice.value = { kind: '', text: t('portal.importing', { name: file.name }) }
  const fd = new FormData()
  fd.append('file', file)
  try {
    const d = await api('/api/scenarios/import', { method: 'POST', body: fd })
    await loadPortal()
    notice.value = {
      kind: 'success',
      text: t('portal.importedClick', { name: d.scenario || d.id, id: d.id })
    }
  } catch (err) {
    notice.value = { kind: 'error', text: t('portal.importError', { msg: err.message }) }
  } finally {
    importing.value = false
    e.target.value = ''
  }
}

watch(locale, () => {
  updateTitle()
})

onMounted(() => {
  updateTitle()
  loadPortal()
})
</script>

<template>
  <div class="portal-screen">
    <header class="topbar portal-topbar">
      <div class="brand">
        <span class="brand-mark"><LibraryBig :size="18" /></span>
        <div class="brand-text">
          <h1>{{ t('portal.title') }}</h1>
          <span>{{ t('portal.subtitle') }}</span>
        </div>
      </div>
      <span class="spacer"></span>
      <NButton size="small" secondary @click="emit('setup')">
        <template #icon><KeyRound :size="14" /></template>
        {{ t('portal.apiSettings') }}
      </NButton>
      <LanguageSwitch />
      <NTag v-if="llmLabel" size="small" round :bordered="false" class="llm-tag">
        <template #icon><Sparkles :size="12" /></template>
        {{ llmLabel }}
      </NTag>
      <NButton size="small" secondary :loading="loading" @click="loadPortal">
        <template #icon><RefreshCw :size="14" /></template>
        {{ t('portal.refresh') }}
      </NButton>
      <NButton size="small" type="primary" secondary @click="emit('edit')">
        <template #icon><Feather :size="14" /></template>
        {{ t('portal.editorButton') }}
      </NButton>
      <NButton size="small" type="primary" :loading="importing" @click="pickFile">
        <template #icon><Upload :size="14" /></template>
        {{ t('portal.importZip') }}
      </NButton>
      <input ref="fileInput" type="file" accept=".zip,application/zip" class="hidden-input" @change="onFileChange" />
    </header>

    <div class="portal-body">
      <section class="portal-hero">
        <div>
          <div class="eyebrow"><span class="eyebrow-line"></span> WANXIANG ENGINE</div>
          <h2>{{ t('portal.heroTitle') }}</h2>
          <p>{{ t('portal.heroDesc') }}</p>
        </div>
        <div class="hero-card">
          <BookOpen :size="20" />
          <div>
            <b>{{ scenarios.length }}</b>
            <span>{{ locale === 'en' ? 'scenarios' : '个剧本' }}</span>
          </div>
        </div>
      </section>

      <NAlert
        v-if="llmSettings && !llmSettings.configured"
        class="portal-alert"
        type="warning"
        :bordered="false"
      >
        <div class="setup-banner">
          <span>{{ t('portal.setupBanner') }}</span>
          <NButton size="small" type="primary" @click="emit('setup')">
            <template #icon><KeyRound :size="13" /></template>
            {{ t('portal.setupNow') }}
          </NButton>
        </div>
      </NAlert>

      <NAlert
        v-if="notice.text"
        class="portal-alert"
        :type="notice.kind === 'error' ? 'error' : notice.kind === 'success' ? 'success' : 'info'"
        :bordered="false"
        closable
        @close="notice.text = ''"
      >
        {{ notice.text }}
      </NAlert>

      <div v-if="loading && !scenarios.length" class="portal-loading">
        <NSpin size="large" />
      </div>

      <div v-else-if="!scenarios.length && !notice.text" class="portal-empty">
        <div class="empty-icon"><LibraryBig :size="34" /></div>
        <h3>{{ t('portal.emptyTitle') }}</h3>
        <p>{{ t('portal.emptyDesc') }}</p>
        <NButton type="primary" @click="emit('edit')">
          <template #icon><Feather :size="15" /></template>
          {{ t('portal.editorButton') }}
        </NButton>
      </div>

      <div v-else class="scenario-grid">
        <article
          v-for="s in scenarios"
          :key="s.id"
          class="scenario-card"
          :class="{ active: s.active }"
        >
          <div class="card-glow"></div>
          <div class="sc-card-head">
            <div class="sc-title-wrap">
              <h3>{{ scenarioName(s) }}</h3>
              <div class="sc-id">ID · {{ s.id }}<span v-if="s.version"> · v{{ s.version }}</span></div>
            </div>
            <div class="sc-badges">
              <NTag v-if="s.active" size="small" type="warning" round :bordered="false">
                <template #icon><Sparkles :size="11" /></template>
                {{ t('portal.active') }}
              </NTag>
              <NTag v-if="s.error" size="small" type="error" round :bordered="false">{{ s.error }}</NTag>
            </div>
          </div>

          <p class="sc-desc">{{ s.description || t('portal.noDescription') }}</p>

          <div class="sc-stats">
            <span><Users :size="12" />{{ t('portal.characters', { n: s.characters ?? 0 }) }}</span>
            <span><GitBranch :size="12" />{{ t('portal.arcs', { n: s.arcs ?? 0 }) }}</span>
            <span><Flag :size="12" />{{ t('portal.nodes', { n: s.nodes ?? 0 }) }}</span>
            <span><Map :size="12" />{{ t('portal.endings', { n: s.endings ?? 0 }) }}</span>
          </div>

          <div class="sc-save" :class="{ empty: !s.save }">
            <Clock3 :size="14" />
            <template v-if="s.save">
              <span>
                {{ t('portal.progress') }}
                <b>{{ t('portal.progressTurn', { turn: s.save.turnNo ?? 0, day: s.save.day ?? 1, time: totalTime(s.save) }) }}</b>
                <template v-if="s.save.ending">
                  <span class="ending-chip">{{ s.save.ending }}</span>
                </template>
              </span>
            </template>
            <span v-else>{{ t('portal.noSave') }}</span>
          </div>

          <div class="sc-actions">
            <NButton
              type="primary"
              size="medium"
              :loading="openingId === s.id"
              :disabled="!!openingId || s.playable === false"
              @click="openScenario(s)"
            >
              <template #icon><Play :size="15" /></template>
              {{ openingId === s.id ? t('portal.opening') : ((s.active || s.started) ? t('portal.continue') : t('portal.start')) }}
            </NButton>
            <span class="spacer"></span>
            <a class="ghost-link small" :href="`/api/scenarios/${encodeURIComponent(s.id)}/export`" download>
              <Download :size="13" /> {{ t('portal.exportZip') }}
            </a>
            <NPopconfirm
              v-if="!s.active"
              :positive-text="t('portal.deleteConfirm')"
              :negative-text="t('common.cancel')"
              @positive-click="deleteScenario(s)"
            >
              <template #trigger>
                <button class="ghost-link small danger" type="button" :disabled="deletingId === s.id">
                  <Trash2 :size="13" /> {{ deletingId === s.id ? t('portal.deleting') : t('portal.delete') }}
                </button>
              </template>
              {{ t('portal.deleteConfirmText', { name: scenarioName(s) }) }}
            </NPopconfirm>
            <button
              v-else
              class="ghost-link small danger"
              type="button"
              :title="t('portal.deleteActiveHint')"
              @click="explainActiveDelete(s)"
            >
              <Trash2 :size="13" /> {{ t('portal.delete') }}
            </button>
          </div>
        </article>
      </div>
    </div>
  </div>
</template>
