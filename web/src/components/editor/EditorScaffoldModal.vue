<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { NModal, NButton, NInput, NSelect } from 'naive-ui'

const props = defineProps({
  show: { type: Boolean, default: false },
  scaffoldKind: { type: String, default: 'region' },
  scaffoldForm: { type: Object, required: true },
  scaffoldRegionOptions: { type: Array, default: () => [] },
  scaffoldSubmitting: { type: Boolean, default: false }
})
const emit = defineEmits(['update:show', 'submit'])
const { t } = useI18n()
const showModel = computed({
  get: () => props.show,
  set: (value) => emit('update:show', value)
})
const scaffoldControlOptions = computed(() => [
  { label: t('editor.scaffold.controlAI'), value: 'AI' },
  { label: t('editor.scaffold.controlPlayer'), value: 'PLAYER' }
])
const scaffoldArcKindOptions = computed(() => [
  { label: t('editor.scaffold.arcSide'), value: 'SIDEQUEST' },
  { label: t('editor.scaffold.arcMain'), value: 'MAIN' },
  { label: t('editor.scaffold.arcDaily'), value: 'DAILY' }
])
const scaffoldPromptStageOptions = computed(() => [
  { label: t('editor.scaffold.promptStageNone'), value: '' },
  { label: 'facts', value: 'facts' },
  { label: 'character_agent', value: 'character_agent' },
  { label: 'narrative', value: 'narrative' },
  { label: 'state', value: 'state' },
  { label: 'review', value: 'review' },
  { label: 'summarize', value: 'summarize' }
])
</script>
<template>
<!-- 新建地区 / 派系 / 物品 / 角色 / 支线 -->
<NModal v-model:show="showModel" preset="card" :title="t(`editor.scaffold.titles.${scaffoldKind}`)" style="width: min(520px, 92vw)">
  <div class="modal-form">
    <label>{{ scaffoldKind === 'item' ? t('editor.scaffold.itemKey') : t('editor.scaffold.id') }}</label>
    <NInput v-model:value="scaffoldForm.id" :placeholder="t('editor.scaffold.idPlaceholder')" :maxlength="scaffoldKind === 'item' ? 14 : 16" />
    <label>{{ t('editor.scaffold.name') }}</label>
    <NInput v-model:value="scaffoldForm.name" :placeholder="t('editor.scaffold.namePlaceholder')" maxlength="64" />
    <template v-if="scaffoldKind === 'character'">
      <label>{{ t('editor.scaffold.role') }}</label>
      <NInput v-model:value="scaffoldForm.role" :placeholder="t('editor.scaffold.rolePlaceholder')" maxlength="120" />
      <label>{{ t('editor.scaffold.control') }}</label>
      <NSelect v-model:value="scaffoldForm.control" :options="scaffoldControlOptions" />
      <label>{{ t('editor.scaffold.region') }}</label>
      <NSelect
        v-model:value="scaffoldForm.regionId"
        :options="scaffoldRegionOptions"
        clearable
        filterable
        :placeholder="t('editor.scaffold.regionPlaceholder')"
      />
      <div class="form-hint">{{ t('editor.scaffold.regionHint') }}</div>
      <label class="check-row">
        <input type="checkbox" v-model="scaffoldForm.known" />
        <span>{{ t('editor.scaffold.known') }}</span>
      </label>
      <label>{{ t('editor.scaffold.secrets') }}</label>
      <NInput
        v-model:value="scaffoldForm.secrets"
        type="textarea"
        :autosize="{ minRows: 3, maxRows: 8 }"
        :placeholder="t('editor.scaffold.secretsPlaceholder')"
      />
    </template>
    <template v-if="scaffoldKind === 'region'">
      <label>{{ t('editor.scaffold.parentRegion') }}</label>
      <NSelect
        v-model:value="scaffoldForm.parentId"
        :options="scaffoldRegionOptions"
        clearable
        filterable
        :placeholder="t('editor.scaffold.parentRegionPlaceholder')"
      />
      <div class="form-hint">{{ t('editor.scaffold.parentRegionHint') }}</div>
      <label>{{ t('editor.scaffold.currency') }}</label>
      <NInput v-model:value="scaffoldForm.currency" :placeholder="t('editor.scaffold.currencyPlaceholder')" maxlength="30" />
      <div class="form-hint">{{ t('editor.scaffold.currencyHint') }}</div>
    </template>
    <template v-if="scaffoldKind === 'region' || scaffoldKind === 'faction' || scaffoldKind === 'template'">
      <label>{{ t('editor.scaffold.commonKnowledge') }}</label>
      <NInput
        v-model:value="scaffoldForm.commonKnowledge"
        type="textarea"
        :autosize="{ minRows: 3, maxRows: 8 }"
        :placeholder="t('editor.scaffold.commonKnowledgePlaceholder')"
      />
    </template>
    <template v-if="scaffoldKind === 'prompt'">
      <label>{{ t('editor.scaffold.promptStage') }}</label>
      <NSelect v-model:value="scaffoldForm.promptStage" :options="scaffoldPromptStageOptions" />
      <div class="form-hint">{{ t('editor.scaffold.promptStageHint') }}</div>
    </template>
    <template v-if="scaffoldKind === 'arc'">
      <label>{{ t('editor.scaffold.arcKind') }}</label>
      <NSelect v-model:value="scaffoldForm.arcKind" :options="scaffoldArcKindOptions" />
      <label class="check-row">
        <input type="checkbox" v-model="scaffoldForm.setStartArc" />
        <span>{{ t('editor.scaffold.setStartArc') }}</span>
      </label>
    </template>
    <label>{{ t(`editor.scaffold.descriptionLabels.${scaffoldKind}`) }}</label>
    <NInput
      v-model:value="scaffoldForm.description"
      type="textarea"
      :autosize="{ minRows: 3, maxRows: 8 }"
      :placeholder="t('editor.scaffold.descriptionPlaceholder')"
    />
    <div class="form-hint">{{ t('editor.scaffold.hint') }}</div>
  </div>
  <template #footer>
    <div class="modal-actions">
      <NButton @click="showModel = false">{{ t('common.cancel') }}</NButton>
      <NButton type="primary" :loading="scaffoldSubmitting" @click="emit('submit')">{{ t('common.confirm') }}</NButton>
    </div>
  </template>
</NModal>
</template>

<style scoped>
.modal-form { display: flex; flex-direction: column; gap: 8px; }
.modal-form label { font-size: 11.5px; color: var(--text-soft); margin-top: 4px; }
.form-hint { font-size: 11px; color: var(--dim); line-height: 1.55; }
.modal-actions { display: flex; justify-content: flex-end; gap: 8px; }
.check-row { display: flex !important; align-items: center; gap: 6px; cursor: pointer; color: var(--text-soft); font-size: 11.5px; }
.check-row input { accent-color: #d9a441; }
</style>
