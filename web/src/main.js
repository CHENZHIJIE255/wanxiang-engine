import { createApp } from 'vue'
import App from './App.vue'
import i18n from './i18n'
import './style.css'

const reported = new Map()
function reportClientError(message, stack, source) {
  const msg = String(message || '').trim()
  if (!msg) return
  const key = `${source}:${msg}`.slice(0, 240)
  const now = Date.now()
  const last = reported.get(key)
  if (last && now - last < 30000) return
  reported.set(key, now)
  if (reported.size > 30) {
    for (const [k, ts] of reported) {
      if (now - ts > 60000) reported.delete(k)
    }
  }
  try {
    fetch('/api/logs/client-errors', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        message: msg.slice(0, 1000),
        stack: String(stack || '').slice(0, 4000),
        source: String(source || 'frontend').slice(0, 80),
        path: (location.hash || location.pathname || '').slice(0, 300)
      })
    }).catch(() => {})
  } catch (e) { /* 上报失败不影响页面 */ }
}

window.addEventListener('error', (event) => {
  reportClientError(event?.message || 'Script error', event?.error?.stack, 'window.error')
})
window.addEventListener('unhandledrejection', (event) => {
  const reason = event?.reason
  reportClientError(reason?.message || String(reason || 'Unhandled rejection'), reason?.stack, 'unhandledrejection')
})

createApp(App).use(i18n).mount('#app')
