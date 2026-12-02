export async function api(path, method = 'GET', data) {
  const headers = { 'X-Frame-Request': '1' }
  let body = data
  if (data !== undefined && !(data instanceof FormData)) {
    headers['Content-Type'] = 'application/json'
    body = JSON.stringify(data)
  }
  const response = await fetch('/api' + path, { method, headers, body, credentials: 'same-origin' })
  const result = await response.json().catch(() => ({ message: '服务暂时不可用，请检查后端连接' }))
  if (!response.ok) {
    if (response.status === 401 && !path.startsWith('/auth/')) window.dispatchEvent(new Event('frame-expired'))
    throw Object.assign(new Error(result.message || '请求失败'), { status: response.status, data: result.data })
  }
  return result.data
}

export const mediaUrl = id => '/api/assets/' + id + '/media'
export const duration = seconds => Math.floor(seconds / 60) + ':' + String(Math.floor(seconds % 60)).padStart(2, '0')
export function bytes(n) {
  if (Number(n) < 1024) return n + ' B'
  if (Number(n) < 1048576) return (n / 1024).toFixed(1) + ' KB'
  return (n / 1048576).toFixed(1) + ' MB'
}
