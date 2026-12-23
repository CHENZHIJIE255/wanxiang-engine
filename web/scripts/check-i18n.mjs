import zh from '../src/locales/zh.js'
import en from '../src/locales/en.js'

function flatten(value, prefix = '') {
  const out = new Map()
  if (value && typeof value === 'object' && !Array.isArray(value)) {
    for (const [key, child] of Object.entries(value)) {
      const path = prefix ? `${prefix}.${key}` : key
      for (const [k, v] of flatten(child, path)) out.set(k, v)
    }
  } else {
    out.set(prefix, value)
  }
  return out
}

const zhFlat = flatten(zh)
const enFlat = flatten(en)
const errors = []

const onlyZh = [...zhFlat.keys()].filter(k => !enFlat.has(k)).sort()
const onlyEn = [...enFlat.keys()].filter(k => !zhFlat.has(k)).sort()
if (onlyZh.length) errors.push(`Keys only in zh: ${onlyZh.join(', ')}`)
if (onlyEn.length) errors.push(`Keys only in en: ${onlyEn.join(', ')}`)

const placeholders = text => [...String(text).matchAll(/\{([a-zA-Z0-9_]+)\}/g)].map(m => m[1]).sort().join(',')
for (const [key, zhValue] of zhFlat) {
  if (!enFlat.has(key)) continue
  const enValue = enFlat.get(key)
  if (typeof enValue === 'string' && /[\u4e00-\u9fff]/.test(enValue) && enValue !== '中文') {
    errors.push(`English value contains Chinese characters at ${key}: ${enValue}`)
  }
  if (placeholders(zhValue) !== placeholders(enValue)) {
    errors.push(`Placeholder mismatch at ${key}: zh={${placeholders(zhValue)}} en={${placeholders(enValue)}}`)
  }
}
for (const [key, enValue] of enFlat) {
  if (!zhFlat.has(key)) continue
  if (typeof enValue !== 'string' || !enValue.trim()) {
    errors.push(`Empty/non-string English value at ${key}`)
  }
}

if (errors.length) {
  console.error(`i18n check failed (${errors.length}):`)
  for (const e of errors) console.error(' - ' + e)
  process.exit(1)
}
console.log(`i18n check passed: ${zhFlat.size} keys aligned (zh/en), placeholders match.`)
