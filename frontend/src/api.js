let csrf

export async function request(path, method = 'GET', data) {
  const headers = { Accept: 'application/json' }
  let body
  if (method !== 'GET') {
    if (!csrf) await session()
    headers[csrf.header] = csrf.token
    if (data instanceof URLSearchParams) body = data
    else if (data !== undefined) {
      body = JSON.stringify(data)
      headers['Content-Type'] = 'application/json'
    }
  }
  let response
  try {
    response = await fetch('/api/v1' + path, { method, headers, body, credentials: 'same-origin' })
  } catch {
    throw new Error('Nema veze sa serverom. Provjeri vezu pa pokušaj ponovo.')
  }
  const text = await response.text()
  let result
  if (text && response.headers.get('content-type')?.includes('json')) result = JSON.parse(text)
  if (!response.ok) {
    if (response.status === 403 || response.status === 401) csrf = undefined
    if (response.status === 401 && path !== '/auth/login') {
      window.dispatchEvent(new Event('session-expired'))
    }
    throw new Error(result?.message || 'Zahtjev nije uspio. Provjeri server i pokušaj ponovo.')
  }
  if (text && result === undefined) throw new Error('Neočekivan odgovor servera.')
  return result
}

export async function session() {
  csrf = await request('/auth/csrf')
  return csrf
}

export async function login(email, password) {
  await request('/auth/login', 'POST', new URLSearchParams({ email, password }))
  await session()
  return request('/auth/me')
}
