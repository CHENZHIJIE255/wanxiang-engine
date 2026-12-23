<script setup>
import { ref, computed, onMounted, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useMessage } from 'naive-ui'
import { NButton, NInput, NAlert, NTag, NSpin } from 'naive-ui'
import {
  ArrowLeft, KeyRound, Eye, EyeOff, CheckCircle2, Sparkles, RefreshCw
} from 'lucide-vue-next'
import LanguageSwitch from './LanguageSwitch.vue'
import { api, postJson } from '../api'

const emit = defineEmits(['portal'])
const { t, locale } = useI18n()
const message = useMessage()

const loading = ref(true)
const saving = ref(false)
const testing = ref(false)
const showKey = ref(false)
const clearKey = ref(false)
const notice = ref({ type: '', text: '' })
const saved = ref({ configured: false, hasApiKey: false, apiKeyMasked: '', model: '', baseUrl: '', offline: true, localBaseUrl: false })
const remotePresets = ref([])
const form = ref({
  provider: '',
  apiKey: '',
  baseUrl: 'https://api.deepseek.com/v1',
  model: 'deepseek-chat',
  offline: false,
  timeoutSeconds: 60,
  temperature: 0.7,
  maxTokens: 16384,
  effort: '',
  webSearchEnabled: false,
  webSearchUrl: 'https://www.bing.com/search?format=rss&q={query}',
  editorProfileEnabled: false,
  editorModel: '',
  editorEffort: '',
  editorTemperature: 0.4,
  editorMaxTokens: 16384,
  characterMaxTokens: 6500,
  factsMaxTokens: 9000,
  narrativeMaxTokens: 5000,
  recorderMaxTokens: 5000,
  reviewerMaxTokens: 14000
})

const presetMeta = {
  deepseek: { nameKey: 'setup.presetDeepSeek', descKey: 'setup.presetDeepSeekDesc' },
  openai: { nameKey: 'setup.presetOpenAI', descKey: 'setup.presetOpenAIDesc' },
  openrouter: { nameKey: 'setup.presetOpenRouter', descKey: 'setup.presetOpenRouterDesc' },
  ollama: { nameKey: 'setup.presetOllama', descKey: 'setup.presetOllamaDesc' },
  lmstudio: { nameKey: 'setup.presetLmStudio', descKey: 'setup.presetLmStudioDesc' },
  custom: { nameKey: 'setup.presetCustom', descKey: 'setup.presetCustomDesc' }
}
const fallbackPresets = [
  { id: 'deepseek', name: 'DeepSeek', baseUrl: 'https://api.deepseek.com/v1', model: 'deepseek-chat', requiresApiKey: true },
  { id: 'openai', name: 'OpenAI', baseUrl: 'https://api.openai.com/v1', model: 'gpt-4o-mini', requiresApiKey: true },
  { id: 'openrouter', name: 'OpenRouter', baseUrl: 'https://openrouter.ai/api/v1', model: 'deepseek/deepseek-chat', requiresApiKey: true },
  { id: 'ollama', name: 'Ollama (Local)', baseUrl: 'http://localhost:11434/v1', model: 'qwen2.5:7b', requiresApiKey: false },
  { id: 'lmstudio', name: 'LM Studio (Local)', baseUrl: 'http://localhost:1234/v1', model: 'local-model', requiresApiKey: false },
  { id: 'custom', name: 'Custom', baseUrl: '', model: '', requiresApiKey: true }
]
const presets = computed(() => {
  const list = remotePresets.value.length ? remotePresets.value : fallbackPresets
  return list.map(p => {
    const meta = presetMeta[p.id]
    return {
      id: p.id,
      name: meta ? t(meta.nameKey) : (p.name || p.id),
      desc: meta ? t(meta.descKey) : (p.note || ''),
      baseUrl: p.baseUrl || '',
      model: p.model || '',
      requiresApiKey: p.requiresApiKey !== false
    }
  })
})

const effortOptions = computed(() => [
  { label: t('setup.effortInherit'), value: '' },
  { label: 'low', value: 'low' },
  { label: 'medium', value: 'medium' },
  { label: 'high', value: 'high' },
  { label: 'max', value: 'max' }
])

function isLocalBaseUrl(url) {
  try {
    const u = new URL(String(url || '').trim())
    const h = u.hostname.toLowerCase()
    if (h === 'localhost' || h === '::1' || h === '[::1]' || h === '0.0.0.0' || h === 'host.docker.internal' || h.endsWith('.local')) return true
    return /^127(\.\d{1,3}){3}$/.test(h) || /^10(\.\d{1,3}){3}$/.test(h) || /^192\.168(\.\d{1,3}){2}$/.test(h) || /^172\.(1[6-9]|2\d|3[01])(\.\d{1,3}){2}$/.test(h)
  } catch (e) {
    return false
  }
}

const localBaseUrl = computed(() => isLocalBaseUrl(form.value.baseUrl))
const keyMissing = computed(() => {
  if (form.value.offline) return false
  if (localBaseUrl.value) return false
  if (form.value.apiKey && form.value.apiKey.trim()) return false
  return !saved.value.hasApiKey || clearKey.value
})

const activePreset = computed(() => {
  const list = presets.value
  if (form.value.provider && list.some(p => p.id === form.value.provider)) return form.value.provider
  const base = (form.value.baseUrl || '').replace(/\/+$/, '')
  const matched = list.find(p => p.baseUrl && p.baseUrl.replace(/\/+$/, '') === base && (p.id === 'custom' || !p.model || p.model === form.value.model))
  return matched ? matched.id : 'custom'
})

function applyPreset(p) {
  form.value.provider = p.id
  if (p.baseUrl) {
    form.value.baseUrl = p.baseUrl
    form.value.model = p.model
  }
  if (p.requiresApiKey === false) {
    form.value.offline = false
  }
}

async function loadSettings() {
  loading.value = true
  try {
    const [r, presetResp] = await Promise.all([
      api('/api/settings/llm'),
      api('/api/settings/llm/presets').catch(() => null)
    ])
    if (presetResp && Array.isArray(presetResp.presets)) remotePresets.value = presetResp.presets
    saved.value = r || saved.value
    if (r) {
      form.value.provider = r.provider || ''
      form.value.baseUrl = r.baseUrl || form.value.baseUrl
      form.value.model = r.model || form.value.model
      form.value.offline = !!r.offline
      form.value.timeoutSeconds = r.timeoutSeconds ?? 60
      form.value.temperature = r.temperature ?? 0.7
      form.value.maxTokens = r.maxTokens ?? 16384
      form.value.webSearchEnabled = !!r.webSearchEnabled
      form.value.webSearchUrl = r.webSearchUrl || 'https://www.bing.com/search?format=rss&q={query}'
      form.value.effort = r.effort || ''
      form.value.editorProfileEnabled = !!r.editorProfileEnabled
      form.value.editorModel = r.editorModel || ''
      form.value.editorEffort = r.editorEffort || ''
      form.value.editorTemperature = r.editorTemperature ?? 0.4
      form.value.editorMaxTokens = r.editorMaxTokens ?? 16384
      form.value.characterMaxTokens = r.characterMaxTokens ?? 6500
      form.value.factsMaxTokens = r.factsMaxTokens ?? 9000
      form.value.narrativeMaxTokens = r.narrativeMaxTokens ?? 5000
      form.value.recorderMaxTokens = r.recorderMaxTokens ?? 5000
      form.value.reviewerMaxTokens = r.reviewerMaxTokens ?? 14000
    }
  } catch (e) {
    notice.value = { type: 'error', text: t('setup.loadFailed', { msg: e.message }) }
  } finally {
    loading.value = false
  }
}

function onApiKeyInput(value) {
  if (value && value.trim()) {
    form.value.offline = false
    clearKey.value = false
  }
}

async function saveSettings(silent = false) {
  if (saving.value) return null
  const key = form.value.apiKey.trim()
  if (!form.value.offline && keyMissing.value) {
    notice.value = { type: 'error', text: t('setup.needKey') }
    return null
  }
  if (!form.value.baseUrl.trim() || !form.value.model.trim()) {
    notice.value = { type: 'error', text: t('setup.needBaseAndModel') }
    return null
  }
  saving.value = true
  try {
    const body = {
      provider: form.value.provider || activePreset.value,
      apiKey: key,
      clearApiKey: clearKey.value,
      baseUrl: form.value.baseUrl.trim(),
      model: form.value.model.trim(),
      offline: form.value.offline,
      timeoutSeconds: Number(form.value.timeoutSeconds) || 60,
      temperature: Number(form.value.temperature),
      maxTokens: Number(form.value.maxTokens) || 16384,
      effort: form.value.effort || '',
      webSearchEnabled: !!form.value.webSearchEnabled,
      webSearchUrl: form.value.webSearchUrl.trim(),
      editorProfileEnabled: !!form.value.editorProfileEnabled,
      editorModel: form.value.editorModel.trim(),
      editorEffort: form.value.editorEffort || '',
      editorTemperature: Number(form.value.editorTemperature),
      editorMaxTokens: Number(form.value.editorMaxTokens) || 16384,
      characterMaxTokens: Math.max(0, Number(form.value.characterMaxTokens) || 0),
      factsMaxTokens: Math.max(0, Number(form.value.factsMaxTokens) || 0),
      narrativeMaxTokens: Math.max(0, Number(form.value.narrativeMaxTokens) || 0),
      recorderMaxTokens: Math.max(0, Number(form.value.recorderMaxTokens) || 0),
      reviewerMaxTokens: Math.max(0, Number(form.value.reviewerMaxTokens) || 0)
    }
    const r = await postJson('/api/settings/llm', body)
    saved.value = r
    form.value.apiKey = ''
    clearKey.value = false
    if (!silent) {
      notice.value = { type: 'success', text: t('setup.saved') }
      message.success(t('setup.saved'))
    }
    return r
  } catch (e) {
    notice.value = { type: 'error', text: t('setup.saveFailed', { msg: e.message }) }
    message.error(t('setup.saveFailed', { msg: e.message }))
    return null
  } finally {
    saving.value = false
  }
}

async function saveAndTest() {
  if (testing.value || saving.value) return
  const r = await saveSettings(true)
  if (!r) return
  if (!r.useRealModel) {
    notice.value = { type: 'warning', text: t('setup.testFail', { msg: t('setup.offlineTestHint') }) }
    return
  }
  testing.value = true
  notice.value = { type: 'info', text: t('setup.testing') }
  try {
    const res = await postJson('/api/settings/llm/test', {})
    if (res.ok) {
      notice.value = {
        type: 'success',
        text: t('setup.testOk', { model: res.model || r.model, ms: res.elapsedMs ?? 0, reply: res.reply || '' })
      }
    } else {
      notice.value = { type: 'error', text: t('setup.testFail', { msg: res.error || 'unknown error' }) }
    }
  } catch (e) {
    notice.value = { type: 'error', text: t('setup.testFail', { msg: e.message }) }
  } finally {
    testing.value = false
  }
}

async function saveAndBack() {
  if (saving.value) return
  const r = await saveSettings(true)
  if (!r) return
  message.success(t('setup.saved'))
  emit('portal')
}

function updateTitle() {
  document.title = t('setup.title')
}

watch(locale, updateTitle)

onMounted(() => {
  updateTitle()
  loadSettings()
})
</script>

<template>
  <div class="setup-screen">
    <header class="topbar">
      <NButton quaternary size="small" @click="emit('portal')">
        <template #icon><ArrowLeft :size="16" /></template>
        {{ t('setup.backPortal') }}
      </NButton>
      <div class="brand-mark small"><Sparkles :size="16" /></div>
      <div class="brand-text">
        <h1>{{ t('setup.title') }}</h1>
        <span>{{ t('setup.subtitle') }}</span>
      </div>
      <span class="spacer"></span>
      <LanguageSwitch />
    </header>

    <main class="setup-body">
      <div v-if="loading" class="setup-loading"><NSpin size="large" /></div>
      <template v-else>
        <section class="setup-hero">
          <div class="setup-hero-icon"><KeyRound :size="24" /></div>
          <div>
            <h2>{{ t('setup.heroTitle') }}</h2>
            <p>{{ t('setup.heroDesc') }}</p>
          </div>
        </section>

        <NAlert v-if="notice.text" :type="notice.type || 'info'" :bordered="false" closable @close="notice.text = ''">
          {{ notice.text }}
        </NAlert>

        <section class="setup-status">
          <div class="status-line">
            <NTag :type="saved.configured ? 'success' : 'warning'" round :bordered="false" size="small">
              {{ saved.configured ? t('setup.statusConfigured', { model: saved.model }) : t('setup.statusMock') }}
            </NTag>
            <NTag v-if="saved.hasApiKey" size="small" round :bordered="false" type="info">
              {{ t('setup.statusKeySaved', { masked: saved.apiKeyMasked }) }}
            </NTag>
            <NTag v-else-if="saved.localBaseUrl" size="small" round :bordered="false" type="success">
              {{ t('setup.statusLocalNoKey') }}
            </NTag>
            <NTag v-else size="small" round :bordered="false">{{ t('setup.statusNoKey') }}</NTag>
          </div>
          <NButton size="tiny" secondary :loading="loading" @click="loadSettings">
            <template #icon><RefreshCw :size="12" /></template>
            {{ t('setup.reload') }}
          </NButton>
        </section>

        <section class="setup-card">
          <div class="step-title"><span class="step-num">1</span>{{ t('setup.step1') }}</div>
          <div class="preset-grid">
            <button
              v-for="p in presets"
              :key="p.id"
              type="button"
              class="preset-card"
              :class="{ active: activePreset === p.id }"
              @click="applyPreset(p)"
            >
              <b>{{ p.name }}</b>
              <span>{{ p.desc }}</span>
            </button>
          </div>

          <div class="step-title"><span class="step-num">2</span>{{ t('setup.step2') }}</div>
          <label class="field-label">{{ t('setup.apiKey') }}</label>
          <div class="key-input-row">
            <NInput
              v-model:value="form.apiKey"
              :type="showKey ? 'text' : 'password'"
              :placeholder="saved.hasApiKey ? t('setup.apiKeyKeepPlaceholder') : t('setup.apiKeyPlaceholder')"
              autocomplete="off"
              @update:value="onApiKeyInput"
            />
            <NButton secondary @click="showKey = !showKey">
              <template #icon>
                <component :is="showKey ? EyeOff : Eye" :size="15" />
              </template>
              {{ showKey ? t('setup.hide') : t('setup.show') }}
            </NButton>
          </div>
          <label v-if="saved.hasApiKey" class="check-row setup-check">
            <input type="checkbox" v-model="clearKey" />
            <span>{{ t('setup.clearKey') }}</span>
          </label>
          <label class="check-row setup-check">
            <input type="checkbox" v-model="form.offline" />
            <span>{{ t('setup.offline') }}</span>
          </label>
          <div class="field-hint">{{ t('setup.offlineHint') }}</div>
          <div v-if="localBaseUrl" class="field-hint">{{ t('setup.localNoKeyHint') }}</div>
          <NAlert v-if="keyMissing" type="warning" :bordered="false" class="key-missing-alert">
            {{ t('setup.keyMissingInline') }}
          </NAlert>
          <label class="check-row setup-check">
            <input type="checkbox" v-model="form.webSearchEnabled" />
            <span>{{ t('setup.webSearch') }}</span>
          </label>
          <div class="field-hint">{{ t('setup.webSearchHint') }}</div>

          <div class="step-title"><span class="step-num">3</span>{{ t('setup.step3') }}</div>
          <div class="field-grid">
            <div>
              <label class="field-label">{{ t('setup.baseUrl') }}</label>
              <NInput v-model:value="form.baseUrl" :placeholder="t('setup.baseUrlPlaceholder')" />
            </div>
            <div>
              <label class="field-label">{{ t('setup.model') }}</label>
              <NInput v-model:value="form.model" :placeholder="t('setup.modelPlaceholder')" />
            </div>
          </div>

          <details class="advanced-box">
            <summary>{{ t('setup.advanced') }}</summary>
            <div class="field-grid three">
              <div>
                <label class="field-label">{{ t('setup.timeout') }}</label>
                <NInput v-model:value="form.timeoutSeconds" type="number" />
              </div>
              <div>
                <label class="field-label">{{ t('setup.temperature') }}</label>
                <NInput v-model:value="form.temperature" type="number" />
              </div>
              <div>
                <label class="field-label">{{ t('setup.maxTokens') }}</label>
                <NInput v-model:value="form.maxTokens" type="number" />
              </div>
            </div>
            <div class="field-grid three" style="margin-top: 10px">
              <div>
                <label class="field-label">{{ t('setup.effort') }}</label>
                <NSelect v-model:value="form.effort" :options="effortOptions" />
              </div>
            </div>
            <div class="field-grid three" style="margin-top: 10px">
              <div>
                <label class="field-label">{{ t('setup.characterMaxTokens') }}</label>
                <NInput v-model:value="form.characterMaxTokens" type="number" />
              </div>
              <div>
                <label class="field-label">{{ t('setup.factsMaxTokens') }}</label>
                <NInput v-model:value="form.factsMaxTokens" type="number" />
              </div>
              <div>
                <label class="field-label">{{ t('setup.narrativeMaxTokens') }}</label>
                <NInput v-model:value="form.narrativeMaxTokens" type="number" />
              </div>
            </div>
            <div class="field-grid three" style="margin-top: 10px">
              <div>
                <label class="field-label">{{ t('setup.recorderMaxTokens') }}</label>
                <NInput v-model:value="form.recorderMaxTokens" type="number" />
              </div>
              <div>
                <label class="field-label">{{ t('setup.reviewerMaxTokens') }}</label>
                <NInput v-model:value="form.reviewerMaxTokens" type="number" />
              </div>
            </div>
            <div class="field-hint">{{ t('setup.contextBudgetsHint') }}</div>
            <div style="margin-top: 10px">
              <label class="field-label">{{ t('setup.webSearchUrl') }}</label>
              <NInput v-model:value="form.webSearchUrl" :placeholder="t('setup.webSearchUrlPlaceholder')" />
              <div class="field-hint">{{ t('setup.webSearchUrlHint') }}</div>
            </div>
            <div class="editor-profile-box">
              <label class="check-row setup-check">
                <input type="checkbox" v-model="form.editorProfileEnabled" />
                <span><b>{{ t('setup.editorProfile') }}</b></span>
              </label>
              <div class="field-hint">{{ t('setup.editorProfileHint') }}</div>
              <template v-if="form.editorProfileEnabled">
                <div class="field-grid" style="margin-top: 8px">
                  <div>
                    <label class="field-label">{{ t('setup.editorModel') }}</label>
                    <NInput v-model:value="form.editorModel" :placeholder="t('setup.editorModelPlaceholder')" />
                  </div>
                  <div>
                    <label class="field-label">{{ t('setup.editorEffort') }}</label>
                    <NSelect v-model:value="form.editorEffort" :options="effortOptions" />
                  </div>
                </div>
                <div class="field-grid" style="margin-top: 8px">
                  <div>
                    <label class="field-label">{{ t('setup.editorTemperature') }}</label>
                    <NInput v-model:value="form.editorTemperature" type="number" step="0.05" />
                  </div>
                  <div>
                    <label class="field-label">{{ t('setup.editorMaxTokens') }}</label>
                    <NInput v-model:value="form.editorMaxTokens" type="number" />
                  </div>
                </div>
                <div class="field-hint">{{ t('setup.editorProfileRecommend') }}</div>
              </template>
            </div>
          </details>

          <div class="setup-actions">
            <NButton secondary :loading="saving" :disabled="testing" @click="saveSettings(false)">
              {{ saving ? t('setup.saving') : t('setup.save') }}
            </NButton>
            <NButton secondary :loading="testing" :disabled="saving" @click="saveAndTest">
              {{ testing ? t('setup.testing') : t('setup.test') }}
            </NButton>
            <NButton type="primary" :loading="saving" :disabled="testing" @click="saveAndBack">
              <template #icon><CheckCircle2 :size="15" /></template>
              {{ t('setup.saveAndBack') }}
            </NButton>
          </div>
        </section>

        <section class="setup-note">
          <KeyRound :size="14" />
          <span>{{ t('setup.securityNote') }}</span>
        </section>
      </template>
    </main>
  </div>
</template>

<style scoped>
.setup-screen { min-height: 100vh; display: flex; flex-direction: column; }
.setup-body {
  width: min(860px, 100%); margin: 0 auto; padding: 26px 20px 60px;
  display: flex; flex-direction: column; gap: 14px;
}
.setup-loading { padding: 90px 0; display: flex; justify-content: center; }
.setup-hero { display: flex; align-items: flex-start; gap: 14px; }
.setup-hero-icon {
  width: 48px; height: 48px; border-radius: 14px; flex: none;
  display: flex; align-items: center; justify-content: center;
  background: var(--accent-soft); color: var(--accent-2);
}
.setup-hero h2 { margin: 0; font-size: 22px; color: #f1ebdf; }
.setup-hero p { margin: 6px 0 0; color: var(--dim); font-size: 12.5px; line-height: 1.7; }
.setup-status {
  display: flex; align-items: center; justify-content: space-between; gap: 10px; flex-wrap: wrap;
  padding: 10px 12px; border: 1px solid var(--line); border-radius: 12px; background: rgba(23, 26, 32, .8);
}
.status-line { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.setup-card {
  border: 1px solid var(--line); border-radius: 16px; padding: 18px 18px 20px;
  background: rgba(23, 26, 32, .92); display: flex; flex-direction: column; gap: 8px;
}
.step-title {
  display: flex; align-items: center; gap: 8px; margin-top: 12px; margin-bottom: 2px;
  font-size: 13px; font-weight: 700; color: var(--text);
}
.step-title:first-child { margin-top: 0; }
.step-num {
  width: 20px; height: 20px; border-radius: 50%; display: inline-flex; align-items: center; justify-content: center;
  background: var(--accent-soft); color: var(--accent-2); font-size: 11px; font-weight: 700;
}
.preset-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px; }
.preset-card {
  display: flex; flex-direction: column; align-items: flex-start; gap: 4px;
  padding: 10px 12px; border: 1px solid var(--line); border-radius: 11px;
  background: #14171c; color: var(--text-soft); cursor: pointer; text-align: left;
  transition: all .15s ease;
}
.preset-card b { font-size: 12.5px; color: var(--text); }
.preset-card span { font-size: 10.5px; color: var(--dim); line-height: 1.45; }
.preset-card:hover { border-color: rgba(217, 164, 65, .55); }
.preset-card.active { border-color: var(--accent); background: var(--accent-soft); }
.preset-card.active b { color: var(--accent-2); }
.field-label { display: block; font-size: 11.5px; color: var(--text-soft); margin-top: 4px; margin-bottom: 4px; }
.field-hint { font-size: 11px; color: var(--dim); line-height: 1.55; margin: 2px 0 4px; }
.field-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; }
.field-grid.three { grid-template-columns: repeat(3, 1fr); }
.key-input-row { display: flex; gap: 8px; }
.key-input-row .n-input { flex: 1; }
.setup-check { margin-top: 2px; }
.advanced-box {
  margin-top: 6px; padding: 8px 10px; border: 1px solid var(--line-soft); border-radius: 10px;
  background: rgba(15, 17, 22, .45);
}
.advanced-box summary { cursor: pointer; font-size: 11.5px; color: var(--text-soft); }
.editor-profile-box {
  margin-top: 12px; padding: 9px 10px; border: 1px solid var(--line-soft); border-radius: 9px;
  background: rgba(126, 168, 216, .06);
}
.advanced-box .field-grid { margin-top: 8px; }
.setup-actions { display: flex; justify-content: flex-end; gap: 8px; flex-wrap: wrap; margin-top: 14px; }
.setup-note {
  display: flex; align-items: flex-start; gap: 8px; padding: 10px 12px;
  border: 1px solid var(--line-soft); border-radius: 11px; background: rgba(15, 17, 22, .45);
  color: var(--dim); font-size: 11px; line-height: 1.65;
}
.setup-note svg { flex: none; margin-top: 2px; color: var(--accent-2); }
@media (max-width: 720px) {
  .preset-grid, .field-grid, .field-grid.three { grid-template-columns: 1fr; }
}
</style>
