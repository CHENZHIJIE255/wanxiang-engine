<script setup>
import { ref, computed, onMounted, onBeforeUnmount, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import {
  NConfigProvider, NMessageProvider, NDialogProvider,
  darkTheme, zhCN, enUS, dateZhCN, dateEnUS
} from 'naive-ui'
import PortalView from './components/PortalView.vue'
import PlayView from './components/PlayView.vue'
import EditorView from './components/EditorView.vue'
import OnboardingView from './components/OnboardingView.vue'

const { locale } = useI18n()
const view = ref('portal')
const playKey = ref(0)
const editorKey = ref(0)

const naiveLocale = computed(() => (locale.value === 'en' ? enUS : zhCN))
const naiveDateLocale = computed(() => (locale.value === 'en' ? dateEnUS : dateZhCN))

const themeOverrides = {
  common: {
    primaryColor: '#d9a441',
    primaryColorHover: '#e8b955',
    primaryColorPressed: '#bd8c31',
    primaryColorSuppl: '#d9a441',
    infoColor: '#7ea8d8',
    successColor: '#6fb37a',
    warningColor: '#d9a441',
    errorColor: '#d56b63',
    bodyColor: '#101216',
    cardColor: '#171a20',
    modalColor: '#171a20',
    popoverColor: '#1c2027',
    textColorBase: '#ece7dc',
    textColor1: '#ece7dc',
    textColor2: '#c8c2b6',
    textColor3: '#8d95a3',
    borderColor: '#2b303a',
    dividerColor: '#282d36',
    borderRadius: '10px',
    borderRadiusSmall: '7px',
    fontFamily: 'system-ui, "PingFang SC", "Microsoft YaHei", "Segoe UI", sans-serif'
  },
  Button: {
    borderRadiusMedium: '9px',
    borderRadiusSmall: '8px',
    fontWeightStrong: '600'
  },
  Input: {
    borderRadius: '9px',
    color: '#111419',
    colorFocus: '#111419',
    border: '1px solid #2c323d',
    borderHover: '1px solid #6d5526',
    borderFocus: '1px solid #d9a441',
    boxShadowFocus: '0 0 0 2px rgba(217, 164, 65, .14)'
  },
  Card: {
    borderRadius: '16px',
    color: '#171a20',
    borderColor: '#2b303a'
  },
  Tabs: {
    tabColorSegment: '#111419',
    tabTextColorActiveSegment: '#f3e4c3',
    tabTextColorSegment: '#8d95a3',
    tabTextColorHoverSegment: '#c8c2b6',
    tabColor: '#171a20',
    tabBorderColor: '#2b303a'
  },
  Tag: {
    borderRadius: '999px'
  }
}

function applyHash() {
  if (location.hash === '#play') {
    view.value = 'play'
    playKey.value += 1
  } else if (location.hash === '#editor') {
    view.value = 'editor'
    editorKey.value += 1
  } else if (location.hash === '#setup') {
    view.value = 'setup'
  } else {
    view.value = 'portal'
  }
}

function enterSetup() {
  if (location.hash === '#setup') {
    view.value = 'setup'
  } else {
    location.hash = '#setup'
  }
}

function enterPlay() {
  if (location.hash === '#play') {
    view.value = 'play'
    playKey.value += 1
  } else {
    location.hash = '#play'
  }
}

function enterEditor() {
  if (location.hash === '#editor') {
    view.value = 'editor'
    editorKey.value += 1
  } else {
    location.hash = '#editor'
  }
}

function backPortal() {
  if (location.hash === '#portal') {
    view.value = 'portal'
  } else {
    location.hash = '#portal'
  }
}

function syncHtmlLang() {
  document.documentElement.lang = locale.value === 'en' ? 'en' : 'zh-CN'
}

watch(locale, syncHtmlLang)

onMounted(() => {
  syncHtmlLang()
  window.addEventListener('hashchange', applyHash)
  applyHash()
})

onBeforeUnmount(() => {
  window.removeEventListener('hashchange', applyHash)
})
</script>

<template>
  <NConfigProvider
    :theme="darkTheme"
    :theme-overrides="themeOverrides"
    :locale="naiveLocale"
    :date-locale="naiveDateLocale"
  >
    <NMessageProvider placement="top" :max="3">
      <NDialogProvider>
        <PortalView v-if="view === 'portal'" @enter="enterPlay" @edit="enterEditor" @setup="enterSetup" />
        <EditorView v-else-if="view === 'editor'" :key="editorKey" @portal="backPortal" @play="enterPlay" />
        <OnboardingView v-else-if="view === 'setup'" @portal="backPortal" />
        <PlayView v-else :key="playKey" @portal="backPortal" />
      </NDialogProvider>
    </NMessageProvider>
  </NConfigProvider>
</template>
