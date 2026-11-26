const API_BASE = import.meta.env.VITE_API_BASE || '/api/v1'

export class ApiError extends Error {
  code: number

  constructor(code: number, message: string) {
    super(message)
    this.code = code
  }
}

export function getAccessToken(): string | null {
  return localStorage.getItem('accessToken')
}

export function getRefreshToken(): string | null {
  return localStorage.getItem('refreshToken')
}

export function setTokens(accessToken: string, refreshToken: string) {
  localStorage.setItem('accessToken', accessToken)
  localStorage.setItem('refreshToken', refreshToken)
}

export function clearTokens() {
  localStorage.removeItem('accessToken')
  localStorage.removeItem('refreshToken')
  localStorage.removeItem('currentUser')
}

let refreshing: Promise<boolean> | null = null

async function refreshTokens(): Promise<boolean> {
  if (refreshing) {
    return refreshing
  }
  refreshing = (async () => {
    const refreshToken = getRefreshToken()
    if (!refreshToken) {
      return false
    }
    try {
      const response = await fetch(`${API_BASE}/auth/refresh`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ refreshToken }),
      })
      const body = await response.json()
      if (!response.ok || body.code !== 0) {
        clearTokens()
        return false
      }
      setTokens(body.data.accessToken, body.data.refreshToken)
      localStorage.setItem('currentUser', JSON.stringify(body.data.user))
      return true
    } catch {
      return false
    } finally {
      refreshing = null
    }
  })()
  return refreshing
}

interface RequestOptions extends RequestInit {
  auth?: boolean
}

export async function request<T>(path: string, options: RequestOptions = {}, canRetry = true): Promise<T> {
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    ...((options.headers as Record<string, string>) || {}),
  }
  const token = getAccessToken()
  if (token && options.auth !== false) {
    headers.Authorization = `Bearer ${token}`
  }
  const response = await fetch(`${API_BASE}${path}`, { ...options, headers })
  if (response.status === 401 && canRetry && token && options.auth !== false) {
    const ok = await refreshTokens()
    if (ok) {
      return request<T>(path, options, false)
    }
  }
  const text = await response.text()
  const body = text ? JSON.parse(text) : { code: 0, data: null }
  if (!response.ok || (typeof body.code === 'number' && body.code !== 0)) {
    throw new ApiError(body.code ?? response.status, body.message || '请求失败')
  }
  return body.data as T
}

export interface SseHandlers {
  onEvent: (event: string, data: any) => void
  onError?: (error: Error) => void
  signal?: AbortSignal
}

/** 使用 fetch 读取 SSE（EventSource 无法携带 Authorization 头）。 */
export async function streamSse(
  path: string,
  body: unknown,
  handlers: SseHandlers,
  method: 'GET' | 'POST' = 'POST',
): Promise<void> {
  const token = getAccessToken()
  const response = await fetch(`${API_BASE}${path}`, {
    method,
    headers: {
      'Content-Type': 'application/json',
      Accept: 'text/event-stream',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    body: method === 'GET' ? undefined : JSON.stringify(body ?? {}),
    signal: handlers.signal,
  })
  if (!response.ok || !response.body) {
    throw new ApiError(response.status, '流式连接失败')
  }
  const reader = response.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''
  while (true) {
    const { done, value } = await reader.read()
    if (done) {
      break
    }
    buffer += decoder.decode(value, { stream: true })
    const blocks = buffer.split('\n\n')
    buffer = blocks.pop() || ''
    for (const block of blocks) {
      let event = 'message'
      const dataLines: string[] = []
      for (const line of block.split('\n')) {
        if (line.startsWith('event:')) {
          event = line.slice(6).trim()
        } else if (line.startsWith('data:')) {
          dataLines.push(line.slice(5).trim())
        }
      }
      if (!dataLines.length) {
        continue
      }
      const raw = dataLines.join('\n')
      let data: any = raw
      try {
        data = JSON.parse(raw)
      } catch {
        /* 纯文本 */
      }
      handlers.onEvent(event, data)
    }
  }
}
