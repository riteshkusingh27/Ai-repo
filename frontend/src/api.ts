export interface Health { service: string; status: string }
export type RepositoryStatus = 'PENDING' | 'INDEXING' | 'INGESTED' | 'READY' | 'FAILED'
export interface Repository { id: string; owner: string; name: string; url: string; status: RepositoryStatus; createdAt: string }
export interface IndexingJob {
  jobId: string
  repositoryId: string
  status: 'PENDING' | 'RUNNING' | 'INGESTED' | 'READY' | 'FAILED'
  stage: string
  attempts: number
  processedFiles: number
  skippedFiles: number
  error?: string
}
export interface Citation { id: string; filePath: string; startLine: number; endLine: number; commitSha: string; url: string }
export interface Conversation { id: string; snapshotId: string; title: string; createdAt: string; updatedAt: string }
export interface Message { sequence: number; role: 'USER' | 'ASSISTANT'; content: string; sources: Citation[] }
export interface MessagePage { messages: Message[]; nextBefore: number | null }
export interface ChatAnswer { answer: string; sources: Citation[] }

const base = (import.meta.env.VITE_API_BASE as string | undefined)?.replace(/\/$/, '') || '/api/v1'

export class ApiError extends Error {
  readonly status: number
  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

export interface Account { id: string; email: string }
let csrfToken: string | undefined
let pendingCsrf: Promise<string> | undefined
let pendingRefresh: Promise<boolean> | undefined

export function resetCsrf() {
  csrfToken = undefined
  pendingCsrf = undefined
}

function csrf(): Promise<string> {
  if (csrfToken) return Promise.resolve(csrfToken)
  if (pendingCsrf) return pendingCsrf
  pendingCsrf = fetch(base + '/auth/csrf', { credentials: 'same-origin', cache: 'no-store' })
    .then(async response => {
      if (!response.ok) throw new ApiError(response.status, 'Could not initialize request protection.')
      const result = await response.json() as { token: string }
      csrfToken = result.token
      return csrfToken
    }).finally(() => { pendingCsrf = undefined })
  return pendingCsrf
}

function refreshSession(): Promise<boolean> {
  if (!pendingRefresh) {
    pendingRefresh = csrf().then(token => fetch(base + '/auth/refresh', {
      method: 'POST', credentials: 'same-origin', headers: { 'X-XSRF-TOKEN': token },
    })).then(response => response.ok).finally(() => { pendingRefresh = undefined })
  }
  return pendingRefresh
}

export async function apiFetch(path: string, request: RequestInit = {}): Promise<Response> {
  const headers = new Headers(request.headers)
  if (request.body && !headers.has('Content-Type')) headers.set('Content-Type', 'application/json')
  const method = (request.method || 'GET').toUpperCase()
  if (!['GET', 'HEAD', 'OPTIONS'].includes(method)) headers.set('X-XSRF-TOKEN', await csrf())
  const send = () => fetch(base + path, { credentials: 'same-origin', ...request, headers })
  let response = await send()
  const protectedEndpoint = !path.startsWith('/auth/') || path === '/auth/me'
  if (response.status === 401 && protectedEndpoint && !request.signal?.aborted) {
    if (await refreshSession()) response = await send()
    if (response.status === 401) window.dispatchEvent(new Event('askrepo:session-expired'))
  }
  if (!response.ok) {
    const detail = await response.json().catch(() => ({})) as { detail?: string }
    throw new ApiError(response.status, detail.detail || `Request failed (${response.status}).`)
  }
  return response
}

export async function api<T>(path: string, request: RequestInit = {}): Promise<T> {
  const response = await apiFetch(path, request)
  if (response.status === 204) return undefined as T
  return response.json() as Promise<T>
}
