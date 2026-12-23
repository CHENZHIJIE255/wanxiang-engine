<script setup>
import { ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useMessage, useDialog } from 'naive-ui'
import { NModal, NCard, NInput, NButton, NTag, NSpin, NEmpty } from 'naive-ui'
import { Save, FolderOpen, Trash2, X, Clock3, Pencil, Download, Upload, Check } from 'lucide-vue-next'
import { api, postJson } from '../api'

const props = defineProps({
  show: { type: Boolean, default: false }
})
const emit = defineEmits(['update:show', 'loaded'])
const { t } = useI18n()
const message = useMessage()
const dialog = useDialog()

const loading = ref(false)
const creating = ref(false)
const importing = ref(false)
const busyId = ref('')
const error = ref('')
const slots = ref([])
const current = ref(null)
const preview = ref(false)
const newName = ref('')
const fileInput = ref(null)
const renameId = ref('')
const renameName = ref('')

async function loadSlots() {
  loading.value = true
  error.value = ''
  try {
    const r = await api('/api/saves')
    slots.value = r?.slots || []
    current.value = r?.current || null
    preview.value = !!r?.preview
    const turn = current.value?.turnNo ?? 0
    newName.value = t('play.saveModal.defaultName', { turn, n: slots.value.length + 1 })
  } catch (e) {
    error.value = t('play.saveModal.loadFailed', { msg: e.message })
    slots.value = []
  } finally {
    loading.value = false
  }
}

watch(() => props.show, (v) => {
  if (v) loadSlots()
})

function slotClock(s) {
  if (!s) return ''
  const day = s.day ?? 1
  const hh = String(s.hour ?? 0).padStart(2, '0')
  const mm = String(s.minute ?? 0).padStart(2, '0')
  return t('play.saveModal.turnClock', { turn: s.turnNo ?? 0, day, time: `${hh}:${mm}` })
}

function formatDate(iso) {
  if (!iso) return ''
  try {
    return new Date(iso).toLocaleString()
  } catch (e) {
    return String(iso)
  }
}

async function createSlot() {
  if (creating.value || preview.value) return
  const name = newName.value.trim()
  if (!name) {
    message.warning(t('play.saveModal.needName'))
    return
  }
  creating.value = true
  error.value = ''
  try {
    await postJson('/api/saves', { name })
    message.success(t('play.saveModal.saved', { name }))
    await loadSlots()
  } catch (e) {
    error.value = t('play.saveModal.saveFailed', { msg: e.message })
  } finally {
    creating.value = false
  }
}

function startRename(slot) {
  renameId.value = slot.id
  renameName.value = slot.name || ''
}

function cancelRename() {
  renameId.value = ''
  renameName.value = ''
}

async function submitRename(slot) {
  const name = renameName.value.trim()
  if (!name) {
    message.warning(t('play.saveModal.needName'))
    return
  }
  busyId.value = slot.id
  error.value = ''
  try {
    await postJson(`/api/saves/${encodeURIComponent(slot.id)}/rename`, { name })
    message.success(t('play.saveModal.renamed', { name }))
    cancelRename()
    await loadSlots()
  } catch (e) {
    error.value = t('play.saveModal.renameFailed', { msg: e.message })
  } finally {
    busyId.value = ''
  }
}

function confirmOverwrite(slot) {
  if (busyId.value) return
  dialog.warning({
    title: t('play.saveModal.overwriteConfirmTitle'),
    content: t('play.saveModal.overwriteConfirm', { name: slot.name }),
    positiveText: t('play.saveModal.overwrite'),
    negativeText: t('common.cancel'),
    onPositiveClick: async () => {
      busyId.value = slot.id
      error.value = ''
      try {
        await postJson(`/api/saves/${encodeURIComponent(slot.id)}/overwrite`, {})
        message.success(t('play.saveModal.overwritten', { name: slot.name }))
        await loadSlots()
      } catch (e) {
        error.value = t('play.saveModal.overwriteFailed', { msg: e.message })
      } finally {
        busyId.value = ''
      }
    }
  })
}

async function importZipFile(event) {
  const file = event?.target?.files?.[0]
  event.target.value = ''
  if (!file || importing.value || preview.value) return
  importing.value = true
  error.value = ''
  try {
    const fd = new FormData()
    fd.append('file', file)
    const res = await fetch('/api/saves/import', { method: 'POST', body: fd })
    let data = null
    try { data = await res.json() } catch (e) { data = null }
    if (!res.ok) throw new Error(data?.error || `HTTP ${res.status}`)
    message.success(t('play.saveModal.imported', { name: data?.name || file.name }))
    await loadSlots()
  } catch (e) {
    error.value = t('play.saveModal.importFailed', { msg: e.message })
  } finally {
    importing.value = false
  }
}

function confirmLoad(slot) {
  if (busyId.value) return
  dialog.warning({
    title: t('play.saveModal.loadConfirmTitle'),
    content: t('play.saveModal.loadConfirm', { name: slot.name }),
    positiveText: t('play.saveModal.load'),
    negativeText: t('common.cancel'),
    onPositiveClick: async () => {
      busyId.value = slot.id
      error.value = ''
      try {
        const r = await postJson(`/api/saves/${encodeURIComponent(slot.id)}/load`, {})
        emit('update:show', false)
        emit('loaded', { slot, result: r })
      } catch (e) {
        error.value = t('play.saveModal.loadFailedSlot', { msg: e.message })
      } finally {
        busyId.value = ''
      }
    }
  })
}

function confirmDelete(slot) {
  if (busyId.value) return
  dialog.warning({
    title: t('play.saveModal.deleteConfirmTitle'),
    content: t('play.saveModal.deleteConfirm', { name: slot.name }),
    positiveText: t('common.confirm'),
    negativeText: t('common.cancel'),
    onPositiveClick: async () => {
      busyId.value = slot.id
      error.value = ''
      try {
        await api(`/api/saves/${encodeURIComponent(slot.id)}`, { method: 'DELETE' })
        message.success(t('play.saveModal.deleted', { name: slot.name }))
        await loadSlots()
      } catch (e) {
        error.value = t('play.saveModal.deleteFailed', { msg: e.message })
      } finally {
        busyId.value = ''
      }
    }
  })
}
</script>

<template>
  <NModal :show="show" @update:show="v => emit('update:show', v)" :mask-closable="!busyId && !creating">
    <NCard class="modal-card save-slots-card" :bordered="false" role="dialog" aria-modal="true">
      <div class="modal-title-row">
        <div class="modal-title">
          <span class="modal-icon"><Save :size="18" /></span>
          <h2>{{ t('play.saveModal.title') }}</h2>
        </div>
        <button class="icon-btn" type="button" @click="emit('update:show', false)"><X :size="18" /></button>
      </div>
      <p class="modal-hint">{{ t('play.saveModal.hint') }}</p>
      <p v-if="preview" class="modal-error">{{ t('play.saveModal.previewUnavailable') }}</p>
      <p v-else-if="current" class="save-current-line">
        <Clock3 :size="13" /> {{ t('play.saveModal.currentProgress', { clock: slotClock(current) }) }}
      </p>

      <div v-if="!preview" class="save-create-row">
        <NInput
          v-model:value="newName"
          :placeholder="t('play.saveModal.namePlaceholder')"
          maxlength="60"
          @keydown.enter="createSlot"
        />
        <NButton type="primary" :loading="creating" @click="createSlot">
          <template #icon><Save :size="14" /></template>
          {{ t('play.saveModal.saveCurrent') }}
        </NButton>
      </div>

      <p v-if="error" class="modal-error">{{ error }}</p>

      <div v-if="!preview" class="save-import-row">
        <input ref="fileInput" type="file" accept=".zip,application/zip" class="hidden-input" @change="importZipFile" />
        <NButton size="small" secondary :loading="importing" :disabled="!!busyId || creating" @click="fileInput?.click()">
          <template #icon><Upload :size="13" /></template>
          {{ t('play.saveModal.import') }}
        </NButton>
        <span class="form-hint">{{ t('play.saveModal.importHint') }}</span>
      </div>

      <div class="save-slot-list">
        <div v-if="loading" class="save-loading"><NSpin size="small" /></div>
        <template v-else-if="slots.length">
          <div v-for="s in slots" :key="s.id" class="save-slot-row">
            <div class="save-slot-main">
              <div v-if="renameId === s.id" class="save-rename-row">
                <NInput
                  v-model:value="renameName"
                  size="small"
                  maxlength="60"
                  :placeholder="t('play.saveModal.namePlaceholder')"
                  @keydown.enter="submitRename(s)"
                  @keydown.esc="cancelRename"
                />
                <NButton size="tiny" type="primary" :loading="busyId === s.id" @click="submitRename(s)">
                  <template #icon><Check :size="12" /></template>
                </NButton>
                <NButton size="tiny" secondary :disabled="busyId === s.id" @click="cancelRename">
                  <template #icon><X :size="12" /></template>
                </NButton>
              </div>
              <template v-else>
                <div class="save-slot-name">
                  <b>{{ s.name }}</b>
                  <NTag v-if="s.ending" size="tiny" type="success" :bordered="false">{{ t('play.saveModal.endingTag') }}</NTag>
                </div>
                <div class="save-slot-meta">
                  {{ slotClock(s) }}<span v-if="s.location"> · {{ s.location }}</span><span v-if="formatDate(s.createdAt)"> · {{ formatDate(s.createdAt) }}</span>
                </div>
              </template>
            </div>
            <div class="save-slot-actions">
              <NButton
                size="tiny"
                type="primary"
                secondary
                :loading="busyId === s.id"
                :disabled="!!busyId || importing || creating"
                @click="confirmLoad(s)"
              >
                <template #icon><FolderOpen :size="12" /></template>
                {{ t('play.saveModal.load') }}
              </NButton>
              <NButton
                size="tiny"
                secondary
                :disabled="!!busyId || importing || creating"
                :title="t('play.saveModal.overwrite')"
                @click="confirmOverwrite(s)"
              >
                <template #icon><Save :size="12" /></template>
              </NButton>
              <NButton
                size="tiny"
                secondary
                :disabled="!!busyId || importing || creating"
                :title="t('play.saveModal.rename')"
                @click="startRename(s)"
              >
                <template #icon><Pencil :size="12" /></template>
              </NButton>
              <a
                class="mini-link-btn"
                :href="`/api/saves/${encodeURIComponent(s.id)}/export`"
                :title="t('play.saveModal.export')"
                download
              ><Download :size="12" /></a>
              <NButton
                size="tiny"
                secondary
                type="error"
                :disabled="!!busyId || importing || creating"
                :title="t('play.saveModal.delete')"
                @click="confirmDelete(s)"
              >
                <template #icon><Trash2 :size="12" /></template>
              </NButton>
            </div>
          </div>
        </template>
        <div v-else class="save-empty">
          <NEmpty :description="t('play.saveModal.empty')" />
        </div>
      </div>

      <div class="modal-actions">
        <NButton secondary @click="emit('update:show', false)">{{ t('common.close') }}</NButton>
      </div>
    </NCard>
  </NModal>
</template>
