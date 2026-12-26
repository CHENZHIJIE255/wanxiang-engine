import { describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import { h } from 'vue'
import zh from '../../locales/zh.js'

vi.mock('naive-ui', () => ({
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
  },
  NInput: {
    props: ['value'],
    emits: ['update:value'],
    setup(props, { emit }) {
      return () => h('input', {
        value: props.value,
        onInput: e => emit('update:value', e.target.value)
      })
    }
  },
  NSelect: {
    props: {
      value: { default: null },
      options: { type: Array, default: () => [] }
    },
    emits: ['update:value'],
    setup(props, { emit }) {
      return () => h('select', {
        class: 'select',
        value: props.value,
        onChange: e => emit('update:value', e.target.value)
      }, (props.options || []).map(o => h('option', { value: o.value }, o.label)))
    }
  },
  NTag: { setup(_, { slots }) { return () => h('span', slots.default?.()) } },
  NAlert: { setup(_, { slots }) { return () => h('div', slots.default?.()) } }
}))
vi.mock('lucide-vue-next', () => {
  const icon = { setup: () => () => h('span') }
  return {
    ChevronRight: icon,
    Flag: icon,
    Heart: icon,
    Play: icon,
    Sparkles: icon,
    Swords: icon,
    UserPlus: icon
  }
})

import PlayCombatPanel from './PlayCombatPanel.vue'

function makeI18n() {
  return createI18n({ legacy: false, locale: 'zh', messages: { zh } })
}

const combat = {
  encounterId: 'enc_1',
  roundNo: 2,
  turnOrder: ['c_hero', 'c_enemy'],
  activeTurnIndex: 0,
  revision: 4,
  combatants: [
    { actorId: 'c_hero', name: '沈砚', side: 'ally', currentHp: 6, maxHp: 10, statusIds: ['focused'] },
    { actorId: 'c_enemy', name: '敌人', side: 'enemy', currentHp: 8, maxHp: 8, statusIds: [] }
  ],
  log: [
    {
      roundNo: 1, kind: 'ACTION', actorId: 'c_hero', targetId: 'c_enemy', amount: 0, detail: 'basic_attack',
      intent: { actionId: 'basic_attack', actionName: '基础攻击', targetIds: ['c_enemy'], reason: '压制' }
    },
    { roundNo: 1, kind: 'DAMAGE', actorId: 'c_hero', targetId: 'c_enemy', amount: 4, detail: '' }
  ]
}
const candidates = [
  { actorId: 'c_hero', name: '沈砚', player: true, onScene: true, inParty: false },
  { actorId: 'c_enemy', name: '敌人', player: false, onScene: true, inParty: false },
  { actorId: 'c_ally', name: '阿岚', player: false, onScene: true, inParty: true }
]
const legal = {
  actorId: 'c_hero',
  actions: [
    { actionId: 'basic_attack', name: '基础攻击', targetMode: 'SINGLE_OPPONENT', legalTargetIds: ['c_enemy'] },
    { actionId: 'defend', name: '防御', targetMode: 'SELF', legalTargetIds: [] }
  ]
}

function mountPanel(props = {}) {
  return mount(PlayCombatPanel, {
    props: { combat, legal, candidates, busy: false, error: '', canFinish: false, ...props },
    global: { plugins: [makeI18n()] }
  })
}

describe('PlayCombatPanel', () => {
  it('renders combatants, log and executes selected legal action', async () => {
    const wrapper = mountPanel()
    expect(wrapper.text()).toContain('战斗遭遇')
    expect(wrapper.text()).toContain('沈砚')
    expect(wrapper.text()).toContain('6 / 10')
    expect(wrapper.text()).toContain('R1')
    expect(wrapper.text()).toContain('伤害')
    expect(wrapper.text()).toContain('基础攻击（压制）')

    const actionCards = wrapper.findAll('.combat-action-card')
    expect(actionCards.length).toBe(2)
    await actionCards[0].trigger('click')
    const targetChip = wrapper.find('.target-chip')
    expect(targetChip.text()).toContain('敌人')
    await wrapper.find('.combat-intent-input').setValue('保护队友')
    const execute = wrapper.findAll('button').find(b => b.text().includes('执行行动'))
    await execute.trigger('click')
    expect(wrapper.emitted('action')?.at(-1)).toEqual([{
      actionId: 'basic_attack', targetIds: ['c_enemy'], reason: '保护队友'
    }])

    await actionCards[1].trigger('click')
    expect(wrapper.find('.combat-target-row').exists()).toBe(false)
  })

  it('emits AI, join and finish intents', async () => {
    const wrapper = mountPanel({ canFinish: true })
    const buttons = wrapper.findAll('button')
    await buttons.find(b => b.text().includes('AI 代选')).trigger('click')
    expect(wrapper.emitted('ai-action')).toBeTruthy()

    await buttons.find(b => b.text().includes('中途加入')).trigger('click')
    expect(wrapper.find('.combat-join-form').exists()).toBe(true)
    const joinOptions = wrapper.findAll('.combat-join-form option')
    expect(joinOptions.map(o => o.element.value)).toEqual(['c_ally'])
    await wrapper.find('.combat-join-form select').setValue('c_ally')
    await wrapper.find('.combat-join-form input').setValue('ally')
    await wrapper.findAll('button').find(b => b.text().includes('加入战斗')).trigger('click')
    expect(wrapper.emitted('join')?.at(-1)).toEqual([{ actorId: 'c_ally', side: 'ally' }])

    await wrapper.findAll('button').find(b => b.text().includes('结束战斗并结算')).trigger('click')
    expect(wrapper.emitted('finish')).toBeTruthy()
  })
})
