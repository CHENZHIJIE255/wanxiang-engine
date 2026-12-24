<script setup>
import { nextTick, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { NEmpty } from 'naive-ui'
import { Flag } from 'lucide-vue-next'
import { entryLabel } from '../../utils/playHelpers'

const props = defineProps({
  entries: { type: Array, default: () => [] },
  loadingText: { type: String, default: '' }
})
const { t, locale } = useI18n()
const logEl = ref(null)

watch(() => props.entries, async () => {
  await nextTick()
  if (logEl.value) logEl.value.scrollTop = logEl.value.scrollHeight
}, { deep: true })
</script>

<template>
        <div ref="logEl" class="story-log">
          <div
            v-for="(e, idx) in entries"
            :key="idx"
            class="log-entry"
            :class="`role-${e.role}`"
          >
            <div v-if="entryLabel(e, t, locale)" class="entry-label">{{ entryLabel(e, t, locale) }}</div>
            <div v-if="e.role === 'ending'" class="ending-box">
              <Flag :size="18" />
              <span>{{ e.text }}</span>
            </div>
            <div v-else class="entry-text">{{ e.text }}</div>
          </div>
          <div v-if="!entries.length && !loadingText" class="empty-log">
            <NEmpty :description="t('play.loadingMeta')" />
          </div>
        </div>
</template>
