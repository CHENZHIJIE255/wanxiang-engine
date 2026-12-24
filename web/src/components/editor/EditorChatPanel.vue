<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { NButton, NInput, NSelect, NTag } from 'naive-ui'
import {
  Bot, User, Wrench, Sparkles, Eye, ChevronDown, ChevronRight,
  MessageSquarePlus, Clock3, Loader2, CircleDot, AlertTriangle, Square, Send, Trash2
} from 'lucide-vue-next'
import { agentStatusLabel, formatTime, toolArgsPreview } from '../../utils/editorHelpers'

const props = defineProps({
  sessions: { type: Array, default: () => [] },
  activeSessionId: { type: String, default: '' },
  session: { type: Object, default: null },
  chatInput: { type: String, default: '' },
  sending: { type: Boolean, default: false },
  pendingMentions: { type: Array, default: () => [] },
  mentionMenuOpen: { type: Boolean, default: false },
  mentionQuery: { type: String, default: '' },
  filteredMentions: { type: Array, default: () => [] },
  expandedTools: { type: Object, default: () => ({}) },
  isRunning: { type: Boolean, default: false },
  awaitingStageConfirm: { type: Boolean, default: false },
  hasDraft: { type: Boolean, default: false },
  mentionLabelFor: { type: Function, required: true }
})
const emit = defineEmits([
  'update:chatInput', 'create-session', 'select-session', 'delete-session',
  'quick-prompt', 'toggle-tool', 'open-diff', 'answer-ask', 'retry-chat',
  'confirm-next-stage', 'toggle-mentions', 'close-mentions', 'select-mention',
  'remove-mention', 'send', 'cancel'
])
const { t, locale } = useI18n()

const messagesEl = ref(null)
const chatInputModel = computed({
  get: () => props.chatInput,
  set: (value) => emit('update:chatInput', value)
})

function fmtTime(iso) {
  return formatTime(iso, locale.value)
}

function statusLabel(status) {
  return agentStatusLabel(status, t)
}

watch(() => [props.session, props.isRunning], async () => {
  await nextTick()
  const el = messagesEl.value
  if (el) el.scrollTop = el.scrollHeight
}, { deep: true })
</script>

<template>
        <aside class="editor-chat">
          <div class="chat-head">
            <div class="chat-head-title"><Bot :size="15" /> {{ t('editor.chat.title') }}</div>
            <span class="spacer"></span>
            <NButton size="tiny" secondary @click="emit('create-session')">
              <template #icon><MessageSquarePlus :size="12" /></template>
              {{ t('editor.chat.new') }}
            </NButton>
          </div>
          <div class="chat-session-bar">
            <NSelect
              v-if="sessions.length"
              size="tiny"
              :value="activeSessionId"
              :options="sessions.map(s => ({ label: `${s.title || s.id} · ${statusLabel(s.status)}`, value: s.id }))"
              @update:value="v => emit('select-session', v)"
            />
            <span v-if="session" class="chat-status" :class="session.status">{{ statusLabel(session.status) }}</span>
            <button v-if="activeSessionId" class="icon-btn danger" :title="t('editor.chat.deleteTitle')" @click="emit('delete-session', activeSessionId)"><Trash2 :size="12" /></button>
          </div>

          <div v-if="session?.plan?.length" class="plan-panel">
            <div class="plan-title"><CircleDot :size="12" /> {{ t('editor.chat.plan') }}</div>
            <div v-for="p in session.plan" :key="p.id" class="plan-row" :class="p.status">
              <span class="plan-dot"></span>
              <span class="plan-text">{{ p.title }}</span>
              <span class="plan-state">{{ t(`editor.chat.planStatus.${p.status}`) }}</span>
            </div>
          </div>

          <div ref="messagesEl" class="chat-messages">
            <div v-if="!session || !(session.messages || []).length" class="chat-welcome">
              <div class="chat-welcome-icon"><Sparkles :size="22" /></div>
              <h4>{{ t('editor.chat.welcomeTitle') }}</h4>
              <p>{{ t('editor.chat.welcomeDesc') }}</p>
              <div class="quick-prompts">
                <button @click="emit('quick-prompt', 'full')">{{ t('editor.chat.quickLabel.full') }}</button>
                <button @click="emit('quick-prompt', 'world')">{{ t('editor.chat.quickLabel.world') }}</button>
                <button @click="emit('quick-prompt', 'fix')">{{ t('editor.chat.quickLabel.fix') }}</button>
              </div>
            </div>
            <template v-else>
              <template v-for="m in session.messages" :key="m.id">
                <div v-if="m.role === 'user'" class="msg msg-user">
                  <div class="msg-avatar"><User :size="13" /></div>
                  <div class="msg-body">
                    <div class="msg-meta"><b>{{ t('editor.chat.you') }}</b><span>{{ fmtTime(m.time) }}</span></div>
                    <div v-if="m.mentions?.length" class="msg-mentions">
                      <span v-for="(mm, mi) in m.mentions" :key="mi" class="mention-chip small">@{{ mentionLabelFor(mm) }}</span>
                    </div>
                    <div class="msg-content">{{ m.content }}</div>
                  </div>
                </div>

                <div v-else-if="m.role === 'assistant' && m.kind === 'tool_call'" class="msg msg-tool-call">
                  <div class="msg-avatar tool"><Wrench :size="13" /></div>
                  <div class="msg-body">
                    <div class="msg-meta"><b>{{ t('editor.chat.toolCall') }} · {{ m.tool }}</b><span>{{ fmtTime(m.time) }}</span></div>
                    <div v-if="m.content" class="msg-content thought">{{ m.content }}</div>
                    <code class="tool-args" @click="emit('toggle-tool', m.id)">{{ toolArgsPreview(m.args) }}</code>
                  </div>
                </div>

                <div v-else-if="m.role === 'tool'" class="msg msg-tool-result" :class="{ failed: m.ok === false }">
                  <div class="tool-result-head" @click="emit('toggle-tool', m.id)">
                    <component :is="expandedTools[m.id] ? ChevronDown : ChevronRight" :size="12" />
                    <Wrench :size="12" />
                    <b>{{ m.tool }}</b>
                    <NTag size="tiny" :type="m.ok === false ? 'error' : 'success'" round :bordered="false">{{ m.ok === false ? t('editor.chat.toolFailed') : t('editor.chat.toolOk') }}</NTag>
                    <span class="spacer"></span>
                    <span class="msg-time">{{ fmtTime(m.time) }}</span>
                  </div>
                  <pre v-if="expandedTools[m.id]" class="tool-result-body">{{ m.content }}</pre>
                  <div v-else-if="m.ok === false" class="tool-error-preview">{{ m.content }}</div>
                </div>

                <div v-else-if="m.role === 'assistant' && m.kind === 'ask'" class="msg msg-assistant ask">
                  <div class="msg-avatar bot"><Bot :size="13" /></div>
                  <div class="msg-body">
                    <div class="msg-meta"><b>{{ t('editor.chat.askUser') }}</b><span>{{ fmtTime(m.time) }}</span></div>
                    <div class="msg-content">{{ m.content }}</div>
                    <div v-if="m.diffFrom != null && m.diffTo > m.diffFrom" class="msg-diff-actions">
                      <button type="button" class="link-btn" @click="emit('open-diff', m.diffTo, m.diffFrom)">
                        <Eye :size="12" /> {{ t('editor.chat.viewTurnDiff', { from: m.diffFrom, to: m.diffTo }) }}
                      </button>
                    </div>
                    <div v-if="m.ask?.options?.length" class="ask-options">
                      <button v-for="(opt, i) in m.ask.options" :key="i" :disabled="isRunning" @click="emit('answer-ask', opt)">{{ opt }}</button>
                    </div>
                  </div>
                </div>

                <div v-else-if="m.role === 'assistant' && (m.kind === 'error' || m.kind === 'invalid')" class="msg msg-system error">
                  <AlertTriangle :size="13" />
                  <div class="msg-content">{{ m.kind === 'invalid' ? (m.error ? t('editor.chat.invalidOutputWithReason', { reason: m.error }) : t('editor.chat.invalidOutput')) : m.content }}</div>
                </div>

                <div v-else-if="m.role === 'assistant'" class="msg msg-assistant">
                  <div class="msg-avatar bot"><Bot :size="13" /></div>
                  <div class="msg-body">
                    <div class="msg-meta"><b>{{ t('editor.chat.agent') }}</b><span>{{ fmtTime(m.time) }}</span></div>
                    <div class="msg-content">{{ m.content }}</div>
                    <div v-if="m.diffFrom != null && m.diffTo > m.diffFrom" class="msg-diff-actions">
                      <button type="button" class="link-btn" @click="emit('open-diff', m.diffTo, m.diffFrom)">
                        <Eye :size="12" /> {{ t('editor.chat.viewTurnDiff', { from: m.diffFrom, to: m.diffTo }) }}
                      </button>
                    </div>
                  </div>
                </div>
              </template>
              <div v-if="isRunning" class="chat-thinking"><Loader2 :size="13" class="spin" /> {{ t('editor.chat.running') }}</div>
            </template>
          </div>

          <div v-if="session?.lastError && session.status === 'error'" class="chat-error-bar">
            <span :title="session.lastError">{{ session.lastError }}</span>
            <NButton size="tiny" secondary :disabled="isRunning" @click="emit('retry-chat')">{{ t('editor.chat.retry') }}</NButton>
          </div>

          <div v-if="session?.usage" class="chat-usage">
            <Clock3 :size="11" />
            {{ t('editor.chat.usage', {
              req: session.usage.requests || 0,
              tokens: session.usage.totalTokens || 0,
              sec: ((session.usage.elapsedMs || 0) / 1000).toFixed(1)
            }) }}
          </div>

          <div v-if="awaitingStageConfirm" class="stage-confirm-bar">
            <span>{{ t('editor.chat.stageConfirmHint') }}</span>
            <NButton size="tiny" type="primary" :disabled="isRunning" @click="emit('confirm-next-stage')">
              {{ t('editor.chat.stageConfirm') }}
            </NButton>
          </div>

          <div class="chat-input-wrap">
            <div v-if="mentionMenuOpen" class="mention-menu">
              <div class="mention-menu-head">
                <span>{{ t('editor.chat.mentions.menuTitle') }}</span>
                <span class="mention-menu-tip">{{ mentionQuery ? t('editor.chat.mentions.filterHint', { q: mentionQuery }) : t('editor.chat.mentions.hint') }}</span>
                <button type="button" class="mention-close" :title="t('common.close')" @click="emit('close-mentions')">×</button>
              </div>
              <div v-if="!filteredMentions.length" class="mention-empty">{{ t('editor.chat.mentions.empty') }}</div>
              <button
                v-for="opt in filteredMentions.slice(0, 50)"
                :key="`${opt.type}:${opt.id}`"
                type="button"
                class="mention-option"
                @mousedown.prevent="emit('select-mention', opt)"
              >
                <span class="mention-token">{{ opt.token }}</span>
                <span class="mention-hint">{{ opt.displayHint }}</span>
              </button>
            </div>
            <div v-if="pendingMentions.length" class="pending-mentions">
              <span v-for="(pm, pi) in pendingMentions" :key="`${pm.type}:${pm.id}:${pi}`" class="mention-chip">
                @{{ pm.label }}
                <button type="button" :title="t('editor.chat.mentions.remove')" @click="emit('remove-mention', pi)">×</button>
              </span>
            </div>
            <NInput
              id="editor-chat-input"
              v-model:value="chatInputModel"
              type="textarea"
              :autosize="{ minRows: 2, maxRows: 6 }"
              :placeholder="t('editor.chat.placeholder')"
              :disabled="sending || isRunning"
              @keydown.enter.exact.prevent="emit('send')"
              @keydown.esc="emit('close-mentions')"
            />
            <div class="chat-actions">
              <NButton size="tiny" secondary :disabled="isRunning || !hasDraft" @click="emit('toggle-mentions')">
                @ {{ t('editor.chat.mentions.button') }}
              </NButton>
              <span class="spacer"></span>
              <NButton v-if="isRunning" size="small" type="error" secondary @click="emit('cancel')">
                <template #icon><Square :size="12" /></template>
                {{ t('editor.chat.cancel') }}
              </NButton>
              <NButton v-else size="small" type="primary" :loading="sending" :disabled="!chatInput.trim() && !pendingMentions.length" @click="emit('send')">
                <template #icon><Send :size="12" /></template>
                {{ t('editor.chat.send') }}
              </NButton>
            </div>
          </div>
        </aside>
</template>

<style scoped>
.editor-chat {
  min-height: 0; display: flex; flex-direction: column;
  border: 1px solid var(--line); border-radius: 14px;
  background: rgba(23, 26, 32, .92); overflow: hidden;
}
.chat-head {
  flex: none; display: flex; align-items: center; gap: 6px; padding: 8px 10px;
  border-bottom: 1px solid var(--line-soft); background: rgba(17, 20, 25, .6);
}
.chat-head-title { display: inline-flex; align-items: center; gap: 6px; font-size: 12.5px; font-weight: 700; color: var(--text); }
.chat-session-bar { flex: none; display: flex; align-items: center; gap: 6px; padding: 6px 8px; border-bottom: 1px solid var(--line-soft); }
.chat-session-bar .n-select { flex: 1; min-width: 0; }
.chat-status { font-size: 10px; padding: 2px 6px; border-radius: 999px; background: #12151a; border: 1px solid var(--line); color: var(--dim); white-space: nowrap; }
.chat-status.running { color: #9fc1e6; border-color: rgba(159, 193, 230, .4); }
.chat-status.error { color: #f0a39d; border-color: rgba(213, 107, 99, .45); }
.chat-status.waiting_user, .chat-status.cancelled { color: var(--accent-2); border-color: rgba(217, 164, 65, .45); }
.chat-status.idle { color: var(--ok); }
.plan-panel {
  flex: none; max-height: 152px; overflow-y: auto; padding: 6px 10px;
  border-bottom: 1px solid var(--line-soft); background: rgba(217, 164, 65, .05);
}
.plan-title { display: flex; align-items: center; gap: 5px; font-size: 10.5px; color: var(--accent-2); font-weight: 600; margin-bottom: 4px; }
.plan-row { display: flex; align-items: center; gap: 6px; font-size: 11px; padding: 2px 0; color: var(--text-soft); }
.plan-dot { width: 7px; height: 7px; border-radius: 50%; background: var(--dim); flex: none; }
.plan-row.in_progress .plan-dot { background: #9fc1e6; box-shadow: 0 0 0 3px rgba(159, 193, 230, .18); }
.plan-row.done .plan-dot { background: var(--ok); }
.plan-row.blocked .plan-dot { background: var(--danger); }
.plan-row.done .plan-text { color: var(--dim); text-decoration: line-through; }
.plan-text { flex: 1; line-height: 1.4; }
.plan-state { font-size: 9.5px; color: var(--dim); flex: none; }
.chat-messages { flex: 1; min-height: 120px; overflow-y: auto; padding: 10px; display: flex; flex-direction: column; gap: 10px; }
.chat-welcome { margin: auto; text-align: center; color: var(--dim); padding: 18px 8px; max-width: 320px; }
.chat-welcome-icon {
  width: 46px; height: 46px; border-radius: 14px; margin: 0 auto 8px;
  display: flex; align-items: center; justify-content: center; background: var(--accent-soft); color: var(--accent-2);
}
.chat-welcome h4 { margin: 0 0 6px; color: var(--text); font-size: 13.5px; }
.chat-welcome p { margin: 0 0 10px; font-size: 11.5px; line-height: 1.65; }
.quick-prompts { display: flex; flex-wrap: wrap; gap: 6px; justify-content: center; }
.quick-prompts button {
  background: #1b1f26; border: 1px solid var(--line); color: var(--text-soft);
  border-radius: 999px; padding: 4px 9px; font-size: 10.5px; cursor: pointer;
}
.quick-prompts button:hover { border-color: var(--accent); color: var(--accent-2); }
.msg { display: flex; gap: 7px; align-items: flex-start; }
.msg-avatar {
  width: 24px; height: 24px; border-radius: 7px; flex: none;
  display: flex; align-items: center; justify-content: center;
  background: #1b1f26; color: var(--dim); border: 1px solid var(--line);
}
.msg-avatar.bot { background: var(--accent-soft); color: var(--accent-2); border-color: rgba(217, 164, 65, .25); }
.msg-avatar.tool { color: #9fc1e6; border-color: rgba(159, 193, 230, .25); }
.msg-body { flex: 1; min-width: 0; }
.msg-meta { display: flex; align-items: center; gap: 6px; font-size: 10.5px; color: var(--dim); margin-bottom: 2px; }
.msg-meta b { color: var(--text-soft); font-weight: 600; }
.msg-content { font-size: 12px; line-height: 1.65; color: var(--text); white-space: pre-wrap; word-break: break-word; }
.msg-content.thought { color: var(--dim); font-size: 11px; font-style: italic; }
.msg-user .msg-content { background: rgba(159, 193, 230, .09); border: 1px solid rgba(159, 193, 230, .16); border-radius: 10px; padding: 7px 9px; }
.msg-system { align-items: flex-start; color: #f0a39d; background: rgba(213, 107, 99, .09); border: 1px solid rgba(213, 107, 99, .22); border-radius: 9px; padding: 7px 9px; font-size: 11.5px; }
.msg-system .msg-content { color: #f0c4c0; font-size: 11.5px; }
.msg-assistant.ask .msg-content { background: rgba(217, 164, 65, .09); border: 1px solid rgba(217, 164, 65, .22); border-radius: 10px; padding: 8px 10px; }
.ask-options { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 7px; }
.ask-options button {
  background: #1b1f26; border: 1px solid var(--line); color: var(--text-soft);
  border-radius: 8px; padding: 4px 9px; font-size: 11px; cursor: pointer;
}
.ask-options button:hover:not(:disabled) { border-color: var(--accent); color: var(--accent-2); }
.tool-args {
  display: block; margin-top: 3px; padding: 4px 7px; border-radius: 6px;
  background: #111419; border: 1px solid var(--line-soft); color: #9fc1e6;
  font-size: 10.5px; font-family: ui-monospace, Consolas, monospace;
  white-space: nowrap; overflow: hidden; text-overflow: ellipsis; cursor: pointer;
}
.msg-tool-result { display: block; padding-left: 31px; }
.tool-result-head {
  display: flex; align-items: center; gap: 5px; font-size: 10.5px; color: var(--dim);
  cursor: pointer; padding: 2px 0;
}
.tool-result-head b { color: var(--text-soft); }
.msg-time { font-size: 10px; color: var(--dim); }
.tool-result-body {
  margin: 4px 0 0; padding: 8px; max-height: 220px; overflow: auto;
  background: #0f1216; border: 1px solid var(--line-soft); border-radius: 8px;
  font-size: 10.5px; line-height: 1.5; color: #c8c2b6; white-space: pre-wrap; word-break: break-word;
}
.tool-error-preview { margin-top: 2px; font-size: 11px; color: #f0a39d; white-space: pre-wrap; word-break: break-word; }
.chat-thinking { display: flex; align-items: center; gap: 6px; font-size: 11px; color: #9fc1e6; padding: 2px 4px; }
.spin { animation: spin 1s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }
.chat-error-bar {
  flex: none; display: flex; align-items: center; gap: 8px; padding: 6px 10px;
  border-top: 1px solid rgba(213, 107, 99, .25); background: rgba(213, 107, 99, .08);
  color: #f0a39d; font-size: 11px;
}
.chat-error-bar span { flex: 1; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.chat-usage {
  flex: none; display: flex; align-items: center; gap: 5px; padding: 4px 10px;
  font-size: 10px; color: var(--dim); border-top: 1px solid var(--line-soft); background: rgba(15, 17, 22, .5);
}
.stage-confirm-bar {
  flex: none; display: flex; align-items: center; gap: 8px; padding: 6px 10px;
  border-top: 1px solid rgba(217, 164, 65, .25); background: rgba(217, 164, 65, .09);
  color: var(--accent-2); font-size: 11px; line-height: 1.4;
}
.stage-confirm-bar span { flex: 1; }
.chat-input-wrap { flex: none; padding: 8px 10px 10px; border-top: 1px solid var(--line-soft); background: rgba(17, 20, 25, .7); position: relative; }
.chat-actions { display: flex; align-items: center; justify-content: flex-end; gap: 6px; margin-top: 6px; }
.mention-menu {
  position: relative; flex: none;
  max-height: 170px; overflow-y: auto; padding: 6px; margin-bottom: 6px;
  background: #14171c; border: 1px solid var(--line); border-radius: 10px;
  display: flex; flex-direction: column; gap: 2px;
}
.mention-menu-head {
  position: relative; display: flex; flex-direction: column; gap: 2px; padding: 2px 22px 6px 6px;
  border-bottom: 1px solid var(--line-soft); margin-bottom: 3px;
  font-size: 11px; color: var(--text-soft); font-weight: 600;
}
.mention-menu-tip { font-size: 10px; color: var(--dim); font-weight: 400; }
.mention-close {
  position: absolute; top: 0; right: 2px; background: transparent; border: 0;
  color: var(--dim); font-size: 16px; line-height: 1; cursor: pointer; padding: 0 4px;
}
.mention-close:hover { color: var(--text); }
.mention-empty { padding: 10px 6px; font-size: 11px; color: var(--dim); }
.mention-option {
  display: flex; align-items: center; gap: 8px; width: 100%; text-align: left;
  background: transparent; border: 0; border-radius: 7px; padding: 5px 7px; cursor: pointer;
}
.mention-option:hover { background: var(--accent-soft); }
.mention-token { flex: none; font-size: 11px; font-weight: 600; color: var(--accent-2); }
.mention-hint { flex: 1; font-size: 10.5px; color: var(--dim); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.pending-mentions { display: flex; flex-wrap: wrap; gap: 4px; margin-bottom: 6px; }
.msg-diff-actions { margin-top: 6px; }
.link-btn { background: transparent; border: 0; color: var(--accent-2); font-size: 10.5px; cursor: pointer; padding: 0 2px; text-decoration: underline; }
.msg-mentions { display: flex; flex-wrap: wrap; gap: 4px; margin-bottom: 4px; }
.mention-chip {
  display: inline-flex; align-items: center; gap: 4px; padding: 2px 6px;
  border-radius: 999px; background: var(--accent-soft); border: 1px solid rgba(217, 164, 65, .3);
  color: var(--accent-2); font-size: 10.5px; line-height: 1.4;
}
.mention-chip.small { font-size: 10px; padding: 1px 6px; }
.mention-chip button {
  background: transparent; border: 0; color: inherit; cursor: pointer;
  padding: 0 1px; font-size: 12px; line-height: 1;
}
@media (max-width: 900px) {
  .editor-chat { max-height: 72vh; }
  .chat-messages { max-height: 52vh; }
}
</style>
