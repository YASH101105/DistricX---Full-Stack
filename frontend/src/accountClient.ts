// Access tokens live only in this tab; the browser manages the HttpOnly refresh cookie.
let accessToken = ''
let inFlight: Promise<boolean> | undefined
export function remember(token: string) { accessToken = token }

export async function request(path: string, method = 'GET', body?: unknown) {
  const form=body instanceof FormData
  return fetch('/api/v1' + path, {
    method, credentials: 'same-origin', cache: 'no-store',
    headers: {
      'X-DistrictX-Request': '1',
      ...(accessToken ? {Authorization: 'Bearer ' + accessToken} : {}),
      ...(body === undefined || form ? {} : {'Content-Type': 'application/json'})
    },
    body: body === undefined ? undefined : form ? body : JSON.stringify(body)
  })
}

async function rotate() {
  const res = await request('/auth/refresh','POST')
  if (res.status === 401) { remember(''); return false }
  if (!res.ok) throw new Error('Unable to restore your session.')
  remember((await res.json()).accessToken)
  return true
}

export function restore() {
  if (!inFlight) {
    const operation = navigator.locks ? navigator.locks.request('districtx-refresh', rotate) : rotate()
    inFlight = operation.finally(() => { inFlight = undefined })
  }
  return inFlight
}
export async function api(path: string, method = 'GET', body?: unknown) {
  const original = accessToken
  let res = await request(path, method, body)
  if (res.status === 401 && (path.startsWith('/me')||path.startsWith('/cinema-management')||path.startsWith('/activity-management')||path.startsWith('/event-management')||path.startsWith('/verification')||path.startsWith('/admin')||path.startsWith('/support')||path.startsWith('/business')) && await restore()) {
    // Only retry within the original session. Another tab may have signed in as a different user.
    const sessionId = (token: string) => JSON.parse(atob(token.split('.')[1].replace(/-/g,'+').replace(/_/g,'/'))).sid
    if (original && sessionId(original) !== sessionId(accessToken)) {
      location.reload()
      throw new Error('Your session changed. Reloading your account.')
    }
    res = await request(path, method, body)
  }
  if (!res.ok) {
    const problem = await res.json().catch(() => ({}))
    throw new Error(res.status === 429 ? 'Too many attempts. Try again in ten minutes.' :
      problem.detail || (res.status === 401 ? 'Sign in again or check your credentials.' : 'Request failed. Check your details and try again.'))
  }
  return res
}
