import { createI18n } from 'vue-i18n'
import zh from './locales/zh.js'
import en from './locales/en.js'

const saved = (typeof localStorage !== 'undefined' && localStorage.getItem('wanxiang.lang')) || 'zh'

export const messages = { zh, en }

export const i18n = createI18n({
  legacy: false,
  locale: saved === 'en' ? 'en' : 'zh',
  fallbackLocale: 'zh',
  messages
})

export default i18n
