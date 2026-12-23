<script setup>
import { onMounted, onBeforeUnmount, ref, watch } from 'vue'
import { basicSetup } from 'codemirror'
import { EditorView } from '@codemirror/view'
import { EditorState, Compartment } from '@codemirror/state'
import { json, jsonParseLinter } from '@codemirror/lang-json'
import { markdown } from '@codemirror/lang-markdown'
import { linter } from '@codemirror/lint'
import { oneDark } from '@codemirror/theme-one-dark'

const props = defineProps({
  modelValue: { type: String, default: '' },
  filename: { type: String, default: '' }
})
const emit = defineEmits(['update:modelValue'])

const host = ref(null)
let view = null
const languageCompartment = new Compartment()

function languageExtension(filename) {
  const lower = String(filename || '').toLowerCase()
  if (lower.endsWith('.json')) return [json(), linter(jsonParseLinter())]
  if (lower.endsWith('.md') || lower.endsWith('.markdown')) return markdown()
  return []
}

const customTheme = EditorView.theme({
  '&': { height: '100%', backgroundColor: '#0f1216', color: '#e6e1d5', fontSize: '12.5px' },
  '.cm-scroller': {
    fontFamily: 'ui-monospace, "SFMono-Regular", Consolas, "Liberation Mono", monospace',
    lineHeight: '1.6'
  },
  '.cm-content': { padding: '10px 0', caretColor: '#e6c88a' },
  '.cm-gutters': { backgroundColor: '#0f1216', color: '#6b7280', borderRight: '1px solid rgba(255,255,255,.06)' },
  '.cm-activeLine': { backgroundColor: 'rgba(255,255,255,.035)' },
  '.cm-activeLineGutter': { backgroundColor: 'rgba(255,255,255,.04)' },
  '.cm-tooltip': { backgroundColor: '#171a20', color: '#e6e1d5', border: '1px solid rgba(255,255,255,.12)' },
  '&.cm-focused': { outline: 'none' }
}, { dark: true })

onMounted(() => {
  view = new EditorView({
    parent: host.value,
    state: EditorState.create({
      doc: props.modelValue || '',
      extensions: [
        basicSetup,
        oneDark,
        customTheme,
        EditorView.lineWrapping,
        languageCompartment.of(languageExtension(props.filename)),
        EditorView.updateListener.of((update) => {
          if (update.docChanged) emit('update:modelValue', update.state.doc.toString())
        })
      ]
    })
  })
})

watch(() => props.modelValue, (value) => {
  if (!view) return
  const next = value == null ? '' : String(value)
  const current = view.state.doc.toString()
  if (next !== current) {
    view.dispatch({ changes: { from: 0, to: current.length, insert: next } })
  }
})

watch(() => props.filename, (name) => {
  if (!view) return
  view.dispatch({ effects: languageCompartment.reconfigure(languageExtension(name)) })
})

onBeforeUnmount(() => {
  if (view) {
    view.destroy()
    view = null
  }
})

defineExpose({ focus: () => view?.focus() })
</script>

<template>
  <div ref="host" class="code-editor-cm"></div>
</template>

<style scoped>
.code-editor-cm {
  flex: 1;
  width: 100%;
  min-height: 0;
  height: 100%;
  overflow: hidden;
  background: #0f1216;
}
.code-editor-cm :deep(.cm-editor) {
  height: 100%;
}
.code-editor-cm :deep(.cm-scroller) {
  overflow: auto;
}
</style>
