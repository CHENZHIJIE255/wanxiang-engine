export async function api(url, options) {
  const res = await fetch(url, options)
  const text = await res.text()
  let data = null
  try {
    data = text ? JSON.parse(text) : null
  } catch (e) {
    data = null
  }
  if (!res.ok) {
    let msg = data && data.error ? data.error : `HTTP ${res.status}`
    if (!data && text) msg += `: ${text.slice(0, 200)}`
    throw new Error(msg)
  }
  return data
}

export function postJson(url, body) {
  return api(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body ?? {})
  })
}
