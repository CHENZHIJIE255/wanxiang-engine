import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import { h } from 'vue'
import zh from '../locales/zh.js'

vi.mock('../api', () => ({ postJson: vi.fn() }))
vi.mock('naive-ui', () => ({
  NModal: {
    props: ['show'],
    emits: ['update:show'],
    setup(props, { slots, emit }) {
      return () => props.show ? h('div', { onClick: () => emit('update:show', false) }, slots.default?.()) : null
    }
  },
  NCard: { setup(_, { slots }) { return () => h('div', slots.default?.()) } },
  NInputNumber: {
    props: ['value', 'min', 'max'],
    emits: ['update:value'],
    setup(props, { emit }) {
      return () => h('input', {
        type: 'number',
        value: props.value,
        onInput: e => emit('update:value', Number(e.target.value))
      })
    }
  },
  NButton: {
    emits: ['click'],
    setup(_, { slots, emit }) {
      return () => h('button', { type: 'button', onClick: () => emit('click') }, slots.default?.())
    }
  }
}))
vi.mock('lucide-vue-next', () => ({
  History: { setup: () => () => h('span') },
  RotateCcw: { setup: () => () => h('span') },
  X: { setup: () => () => h('span') }
}))

import { postJson } from '../api'
import RollbackModal from './RollbackModal.vue'

function makeI18n() {
  return createI18n({ legacy: false, locale: 'zh', messages: { zh } })
}

function mountModal(props = {}) {
  return mount(RollbackModal, {
    props: { show: true, currentTurn: 5, available: 2, ...props },
    global: { plugins: [makeI18n()] }
  })
}

describe('RollbackModal', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('rejects out-of-range steps locally without sending a request', async () => {
    const wrapper = mountModal()
    expect(wrapper.text()).toContain('回滚回合')
    await wrapper.find('input[type="number"]').setValue('5')
    const confirmButton = wrapper.findAll('button').find(b => b.text().includes('确认回滚'))
    expect(confirmButton).toBeTruthy()
    await confirmButton.trigger('click')

    expect(postJson).not.toHaveBeenCalled()
    expect(wrapper.text()).toContain('请输入 1 到 2 之间的步数')
  })

  it('submits valid steps and emits confirmation', async () => {
    postJson.mockResolvedValue({ rolledBack: true, steps: 2, turnNo: 3 })
    const wrapper = mountModal()
    await wrapper.find('input[type="number"]').setValue('2')
    const confirmButton = wrapper.findAll('button').find(b => b.text().includes('确认回滚'))
    await confirmButton.trigger('click')
    await flushPromises()

    expect(postJson).toHaveBeenCalledWith('/api/rollback', { steps: 2 })
    expect(wrapper.emitted('update:show')?.at(-1)).toEqual([false])
    expect(wrapper.emitted('confirmed')?.at(-1)?.[0]).toEqual({
      steps: 2,
      result: { rolledBack: true, steps: 2, turnNo: 3 }
    })
  })
})
