import { beforeEach, describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import LanguageSwitch from './LanguageSwitch.vue'

function makeI18n() {
  return createI18n({
    legacy: false,
    locale: 'zh',
    messages: {
      zh: { common: { language: '语言' } },
      en: { common: { language: 'Language' } }
    }
  })
}

describe('LanguageSwitch', () => {
  beforeEach(() => {
    localStorage.clear()
    document.documentElement.lang = 'zh-CN'
  })

  it('switches locale, persists selection and updates document language', async () => {
    const i18n = makeI18n()
    const wrapper = mount(LanguageSwitch, { global: { plugins: [i18n] } })

    expect(wrapper.attributes('title')).toBe('语言')
    expect(wrapper.findAll('button')[0].classes()).toContain('active')

    await wrapper.findAll('button')[1].trigger('click')

    expect(i18n.global.locale.value).toBe('en')
    expect(localStorage.getItem('wanxiang.lang')).toBe('en')
    expect(document.documentElement.lang).toBe('en')
    expect(wrapper.findAll('button')[1].classes()).toContain('active')
    expect(wrapper.attributes('title')).toBe('Language')

    await wrapper.findAll('button')[0].trigger('click')
    expect(localStorage.getItem('wanxiang.lang')).toBe('zh')
    expect(document.documentElement.lang).toBe('zh-CN')
  })
})
