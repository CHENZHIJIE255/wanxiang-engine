<script setup>
import { useI18n } from 'vue-i18n'

const { locale } = useI18n()

function setLang(lang) {
  locale.value = lang
  localStorage.setItem('wanxiang.lang', lang)
  document.documentElement.lang = lang === 'en' ? 'en' : 'zh-CN'
}
</script>

<template>
  <div class="lang-switch" :title="$t('common.language')">
    <button type="button" :class="{ active: locale === 'zh' }" @click="setLang('zh')">中文</button>
    <button type="button" :class="{ active: locale === 'en' }" @click="setLang('en')">EN</button>
  </div>
</template>
