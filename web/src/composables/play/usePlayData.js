import { computed, ref, watch } from 'vue'
import { api } from '../../api'
import { buildLocationPath, formatClock } from '../../utils/playHelpers'

/** 游玩页数据区：场景/存档/图鉴/记忆/印象/事件读取与展示派生状态。 */
export function usePlayData({ t, locale }) {
  const health = ref(null)
  const meta = ref({ name: '', nodes: 0, locations: {}, regionParents: {}, endings: {} })
  const state = ref(null)
  const snapshots = ref({ availableSteps: 0, currentTurn: 0, snapshots: [] })
  const snapshotsError = ref(false)
  const events = ref([])
  const facts = ref({ facts: [], clues: [], people: [], threats: [] })
  const memories = ref([])
  const impressions = ref({})
  const factsError = ref('')
  const memoriesError = ref('')
  const impressionsError = ref('')
  const codex = ref({ currentId: '', regions: [], factions: [], items: [], people: [] })
  const codexError = ref('')

  const llmLabel = computed(() => {
    if (!health.value) return ''
    return health.value.llm === 'mock'
      ? t('play.llmMock', { model: health.value.model })
      : t('play.llmModel', { model: health.value.model })
  })
  const clockText = computed(() => formatClock(state.value?.clock, locale.value))
  const availableSteps = computed(() => Number(snapshots.value?.availableSteps || 0))
  const rollbackInfoText = computed(() => {
    if (snapshotsError.value) return t('play.rollbackInfoUnavailable')
    const turn = snapshots.value?.currentTurn ?? 0
    const avail = availableSteps.value
    return avail > 0
      ? t('play.rollbackAvailable', { steps: avail, turn })
      : t('play.rollbackNone', { turn })
  })
  const locationText = computed(() => {
    const st = state.value
    if (!st) return '—'
    return (st.data && st.data.location) || meta.value.locations?.[st.location] || st.location || '—'
  })
  // 当前地区及上级地区的名称链（根 → 当前），用于向玩家展示 浙江 › 温州 › 鹿城 的地区分级
  const locationPath = computed(() => buildLocationPath(state.value, meta.value))
  const endingTextValue = computed(() => {
    const st = state.value
    if (!st) return '—'
    return (st.data && st.data.ending) || '—'
  })
  const inventory = computed(() => state.value?.data?.inventory || [])
  const npcList = computed(() => {
    const ns = state.value?.data?.npcStatus || {}
    return Object.keys(ns).map(k => ({ name: k, status: translateNpcStatus(ns[k]) }))
  })
  const sideQuestList = computed(() => facts.value?.sideQuests || [])
  const pendingProposalList = computed(() => state.value?.pendingProposals || [])
  const playerGoalList = computed(() => state.value?.goals || [])
  const outgoingProposalList = computed(() => state.value?.outgoingProposals || [])
  const privateMessageList = computed(() => state.value?.privateMessages || [])
  const privateTargets = computed(() => state.value?.privateTargets || [])
  const peopleList = computed(() => {
    const source = (codex.value.people && codex.value.people.length) ? codex.value.people : (facts.value.people || [])
    return source.map(p => ({
      ...p,
      statusLabel: p.status ? translatePersonStatus(p.status) : ''
    }))
  })
  const impressionsList = computed(() => {
    const imps = impressions.value || {}
    return Object.keys(imps).map(k => {
      const v = imps[k] || {}
      return {
        key: k,
        name: v.knownAs || v.name || k,
        attitude: v.attitude ? translateAttitude(v.attitude) : '',
        knowsIdentity: !!v.knowsIdentity,
        secretCount: Array.isArray(v.knowsSecretIds) ? v.knowsSecretIds.length : 0,
        summary: v.summary || v.text || v.impression || ''
      }
    })
  })

  function translateNpcStatus(s) {
    const key = s || 'free'
    return t(`play.status.${key}`) === `play.status.${key}` ? key : t(`play.status.${key}`)
  }

  function translatePersonStatus(s) {
    const key = String(s || '')
    return t(`play.facts.status.${key}`) === `play.facts.status.${key}` ? key : t(`play.facts.status.${key}`)
  }

  function translateAttitude(a) {
    const key = String(a || '')
    return t(`play.impressions.attitude.${key}`) === `play.impressions.attitude.${key}` ? key : t(`play.impressions.attitude.${key}`)
  }

  function metaEnding(id) {
    if (!id) return ''
    return meta.value.endings?.[id] || t('play.gameEnding', { id })
  }

  function setDocumentTitle() {
    document.title = meta.value.name || t('play.defaultTitle')
  }

  async function loadMeta() {
    const r = await api('/api/meta')
    meta.value = r || meta.value
    setDocumentTitle()
  }

  async function refreshState() {
    const st = await api('/api/state')
    state.value = st
  }

  async function refreshEvents() {
    try {
      events.value = (await api('/api/events')) || []
    } catch (e) {
      events.value = []
    }
  }

  async function refreshSnapshots() {
    try {
      snapshots.value = (await api('/api/snapshots')) || snapshots.value
      snapshotsError.value = false
    } catch (e) {
      snapshotsError.value = true
    }
  }

  async function refreshFacts() {
    try {
      facts.value = (await api('/api/facts')) || facts.value
      factsError.value = ''
    } catch (e) {
      factsError.value = t('common.loadFailed', { msg: e.message })
    }
  }

  async function refreshMemories() {
    try {
      memories.value = (await api('/api/memories')) || []
      memoriesError.value = ''
    } catch (e) {
      memoriesError.value = t('common.loadFailed', { msg: e.message })
    }
  }

  async function refreshImpressions() {
    try {
      const d = await api('/api/impressions')
      impressions.value = d?.impressions || {}
      impressionsError.value = ''
    } catch (e) {
      impressionsError.value = t('common.loadFailed', { msg: e.message })
    }
  }

  async function refreshCodex() {
    try {
      const d = await api('/api/codex')
      codex.value = d || { currentId: '', regions: [], factions: [], items: [], people: [] }
      codexError.value = ''
    } catch (e) {
      codexError.value = t('common.loadFailed', { msg: e.message })
    }
  }

  async function refreshSideData() {
    await Promise.allSettled([refreshEvents(), refreshSnapshots(), refreshFacts(), refreshMemories(), refreshImpressions(), refreshCodex()])
  }

  watch(locale, () => setDocumentTitle())

  return {
    health, meta, state, snapshots, snapshotsError, events, facts, memories, impressions,
    factsError, memoriesError, impressionsError, codex, codexError,
    llmLabel, clockText, availableSteps, rollbackInfoText, locationText, locationPath,
    endingTextValue, inventory, npcList, sideQuestList, pendingProposalList, playerGoalList,
    outgoingProposalList, privateMessageList, privateTargets, peopleList, impressionsList,
    metaEnding, loadMeta, refreshState, refreshEvents, refreshSnapshots, refreshFacts,
    refreshMemories, refreshImpressions, refreshCodex, refreshSideData
  }
}
