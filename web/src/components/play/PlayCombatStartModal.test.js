import { describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import { h } from 'vue'
import zh from '../../locales/zh.js'

vi.mock('naive-ui', () => ({
  NModal: {
    props: ['show'],
    setup(props, { slots }) {
      return () => props.show ? h('div', { class: 'modal' }, slots.default?.()) : null
    }
  },
  NCard: { setup(_, { slots }) { return () => h('div', slots.default?.()) } },
  NInput: {
    props: ['value'],
    emits: ['update:value'],
    setup(props, { emit }) {
      return () => h('input', {
        class: 'reason-input',
        value: props.value,
        onInput: e => emit('update:value', e.target.value)
      })
    }
  },
  NSelect: {
    props: {
      value: { default: null },
      options: { type: Array, default: () => [] },
      multiple: { type: Boolean, default: false }
    },
    emits: ['update:value'],
    setup(props, { emit }) {
      return () => h('select', {
        class: 'select',
        multiple: props.multiple,
        value: props.value,
        onChange: e => {
          const values = props.multiple
            ? Array.from(e.target.selectedOptions).map(o => o.value)
            : e.target.value
          emit('update:value', values)
        }
      }, (props.options || []).map(o => h('option', { value: o.value }, o.label)))
    }
  },
  NButton: {
    props: ['disabled'],
    emits: ['click'],
    setup(props, { slots, emit }) {
      return () => h('button', {
        type: 'button',
        disabled: props.disabled,
        onClick: () => emit('click')
      }, slots.default?.())
    }
  }
}))
vi.mock('lucide-vue-next', () => {
  const icon = { setup: () => () => h('span') }
  return { Swords: icon, X: icon }
})

import PlayCombatStartModal from './PlayCombatStartModal.vue'

const candidates = [
  { actorId: 'c_hero', name: '沈砚', player: true, onScene: true, inParty: false },
  { actorId: 'c_ally', name: '阿岚', player: false, onScene: true, inParty: true },
  { actorId: 'c_enemy', name: '敌人', player: false, onScene: true, inParty: false }
]

function mountModal() {
  return mount(PlayCombatStartModal, {
    props: { show: true, candidates, busy: false },
    global: { plugins: [createI18n({ legacy: false, locale: 'zh', messages: { zh } })] }
  })
}

function optionValues(select) {
  return Array.from(select.element.options).map(o => o.value)
}

describe('PlayCombatStartModal', () => {
  it('validates target and emits a deduplicated start proposal', async () => {
    const wrapper = mountModal()
    const selects = wrapper.findAll('select.select')
    expect(selects.length).toBe(4)
    expect(selects[0].element.value).toBe('c_hero')
    expect(optionValues(selects[1])).toEqual(['c_enemy'])
    expect(optionValues(selects[2])).toEqual(['c_ally'])
    expect(optionValues(selects[1])).not.toContain('c_ally')

    const startButton = wrapper.findAll('button').find(b => b.text().includes('开始战斗'))
    await startButton.trigger('click')
    expect(wrapper.emitted('start')).toBeFalsy()
    expect(wrapper.text()).toContain('请至少选择一个目标')

    await selects[1].setValue(['c_enemy'])
    await selects[2].setValue(['c_ally'])
    expect(optionValues(selects[3])).not.toContain('c_enemy')
    expect(optionValues(selects[3])).not.toContain('c_ally')
    await wrapper.find('input.reason-input').setValue('对方先动手')
    await startButton.trigger('click')
    expect(wrapper.emitted('start')?.at(-1)).toEqual([{
      initiatorId: 'c_hero',
      targetIds: ['c_enemy'],
      initiatorAllyIds: ['c_ally'],
      targetAllyIds: [],
      reason: '对方先动手'
    }])
  })

  it('does not offer party members as targets when no opponent exists', () => {
    const wrapper = mount(PlayCombatStartModal, {
      props: {
        show: true,
        busy: false,
        candidates: [
          { actorId: 'c_hero', name: '沈砚', player: true, onScene: true, inParty: false },
          { actorId: 'c_ally', name: '周铎', player: false, onScene: true, inParty: true }
        ]
      },
      global: { plugins: [createI18n({ legacy: false, locale: 'zh', messages: { zh } })] }
    })
    const selects = wrapper.findAll('select.select')
    expect(optionValues(selects[1])).toEqual([])
    expect(wrapper.text()).toContain('队伍成员不能作为目标')
    const startButton = wrapper.findAll('button').find(b => b.text().includes('开始战斗'))
    expect(startButton.element.disabled).toBe(true)
  })

  it('puts the player side opposite a non-party initiator', async () => {
    const wrapper = mountModal()
    const selects = wrapper.findAll('select.select')
    await selects[0].setValue('c_enemy')
    expect(optionValues(selects[1]).sort()).toEqual(['c_ally', 'c_hero'])
    expect(optionValues(selects[2])).toEqual([])
  })
})
