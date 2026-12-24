<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { NModal, NButton, NInput, NSelect } from 'naive-ui'
import { Upload } from 'lucide-vue-next'

const props = defineProps({
  show: { type: Boolean, default: false },
  tavernFile: { type: Object, default: null },
  tavernControl: { type: String, default: 'AI' },
  tavernImportBook: { type: Boolean, default: true },
  tavernRole: { type: String, default: '' },
  tavernImporting: { type: Boolean, default: false },
  tavernCharacterId: { type: String, default: '' },
  tavernCharacters: { type: Array, default: () => [] }
})
const emit = defineEmits([
  'update:show', 'update:tavernControl', 'update:tavernImportBook', 'update:tavernRole',
  'update:tavernCharacterId', 'file-change', 'import', 'export-worldbook', 'export-card'
])
const { t } = useI18n()
const showModel = computed({ get: () => props.show, set: (v) => emit('update:show', v) })
const controlModel = computed({ get: () => props.tavernControl, set: (v) => emit('update:tavernControl', v) })
const importBookModel = computed({ get: () => props.tavernImportBook, set: (v) => emit('update:tavernImportBook', v) })
const roleModel = computed({ get: () => props.tavernRole, set: (v) => emit('update:tavernRole', v) })
const characterIdModel = computed({ get: () => props.tavernCharacterId, set: (v) => emit('update:tavernCharacterId', v) })
const tavernControlOptions = computed(() => [
  { label: t('editor.tavern.controlAI'), value: 'AI' },
  { label: t('editor.tavern.controlPlayer'), value: 'PLAYER' }
])
const tavernCharacterOptions = computed(() => props.tavernCharacters.map(c => ({
  label: `${c.name || c.id} (${c.id})`, value: c.id
})))
</script>
<template>
<!-- SillyTavern 角色卡 / 世界书导入导出 -->
<NModal v-model:show="showModel" preset="card" :title="t('editor.tavern.title')" style="width: min(600px, 94vw)">
  <div class="modal-form">
    <div class="tavern-section">
      <h4>{{ t('editor.tavern.importTitle') }}</h4>
      <div class="form-hint">{{ t('editor.tavern.importHint') }}</div>
      <label>{{ t('editor.tavern.chooseFile') }}</label>
      <input type="file" accept=".png,.json,application/json,image/png" @change="e => emit('file-change', e)" />
      <div v-if="tavernFile" class="form-hint">{{ tavernFile.name }} · {{ Math.max(1, Math.ceil(tavernFile.size / 1024)) }} KB</div>
      <label>{{ t('editor.tavern.control') }}</label>
      <NSelect v-model:value="controlModel" :options="tavernControlOptions" />
      <label class="check-row">
        <input type="checkbox" v-model="importBookModel" />
        <span>{{ t('editor.tavern.importBook') }}</span>
      </label>
      <label>{{ t('editor.tavern.role') }}</label>
      <NInput v-model:value="roleModel" :placeholder="t('editor.tavern.rolePlaceholder')" maxlength="120" />
      <div>
        <NButton type="primary" :loading="tavernImporting" @click="emit('import')">
          <template #icon><Upload :size="12" /></template>
          {{ tavernImporting ? t('editor.tavern.importing') : t('editor.tavern.importButton') }}
        </NButton>
      </div>
    </div>
    <div class="tavern-section">
      <h4>{{ t('editor.tavern.exportTitle') }}</h4>
      <div class="form-hint">{{ t('editor.tavern.exportHint') }}</div>
      <div class="tavern-export-row">
        <NButton secondary size="small" @click="emit('export-worldbook')">{{ t('editor.tavern.exportWorldbook') }}</NButton>
        <NSelect
          v-model:value="characterIdModel"
          :options="tavernCharacterOptions"
          :placeholder="t('editor.tavern.selectCharacter')"
          size="small"
          style="min-width: 160px"
        />
        <NButton secondary size="small" :disabled="!tavernCharacterId" @click="emit('export-card')">{{ t('editor.tavern.exportCard') }}</NButton>
      </div>
      <div v-if="!tavernCharacterOptions.length" class="form-hint">{{ t('editor.tavern.noCharacters') }}</div>
    </div>
  </div>
  <template #footer>
    <div class="modal-actions">
      <NButton @click="showModel = false">{{ t('editor.tavern.close') }}</NButton>
    </div>
  </template>
</NModal>
</template>

<style scoped>
.tavern-section { display: flex; flex-direction: column; gap: 8px; padding-bottom: 12px; }
.tavern-section + .tavern-section { border-top: 1px solid var(--line); padding-top: 12px; }
.tavern-section h4 { margin: 0; font-size: 13px; }
.tavern-export-row { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
.modal-form { display: flex; flex-direction: column; gap: 8px; }
.modal-form label { font-size: 11.5px; color: var(--text-soft); margin-top: 4px; }
.form-hint { font-size: 11px; color: var(--dim); line-height: 1.55; }
.modal-actions { display: flex; justify-content: flex-end; gap: 8px; }
.check-row { display: flex !important; align-items: center; gap: 6px; cursor: pointer; color: var(--text-soft); font-size: 11.5px; }
.check-row input { accent-color: #d9a441; }
</style>
