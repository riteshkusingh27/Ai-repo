import { readFile } from 'node:fs/promises'
import { performance } from 'node:perf_hooks'

const fixture = JSON.parse(await readFile(process.argv[2] || new URL('./evaluation.json', import.meta.url), 'utf8'))
const base = process.env.ASKREPO_BASE_URL || 'http://127.0.0.1:8080/api/v1'
const repository = process.env.ASKREPO_REPOSITORY_ID
const email = process.env.ASKREPO_EVAL_EMAIL
const password = process.env.ASKREPO_EVAL_PASSWORD
if (!repository || !email || !password) {
  throw new Error('Set ASKREPO_REPOSITORY_ID, ASKREPO_EVAL_EMAIL, and ASKREPO_EVAL_PASSWORD.')
}

const jar = new Map()
let csrf
async function request(path, body) {
  const headers = new Headers({ Accept: 'application/json' })
  const cookie = Array.from(jar, ([key, value]) => `${key}=${value}`).join('; ')
  if (cookie) headers.set('Cookie', cookie)
  if (body !== undefined) {
    headers.set('Content-Type', 'application/json')
    if (csrf) headers.set('X-XSRF-TOKEN', csrf)
  }
  const response = await fetch(base + path, {
    method: body === undefined ? 'GET' : 'POST',
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(120_000),
  })
  for (const line of response.headers.getSetCookie()) {
    const match = /^([^=]+)=([^;]*)/.exec(line)
    if (!match) continue
    if (match[2]) jar.set(match[1], match[2])
    else jar.delete(match[1])
  }
  const result = await response.json().catch(() => ({}))
  if (!response.ok) throw new Error(`HTTP ${response.status} for ${path}: ${result.detail || 'request failed'}`)
  return result
}

csrf = (await request('/auth/csrf')).token
await request('/auth/login', { email, password })
csrf = (await request('/auth/csrf')).token

const prefix = '/repositories/' + encodeURIComponent(repository)
const matches = (result, expected) => result.filePath === expected.path
  && result.startLine <= expected.end && result.endLine >= expected.start
const mean = values => values.length ? values.reduce((sum, value) => sum + value, 0) / values.length : null
const desired = fixture.questions.map(q => q.expected)
const retrieval = {}
for (const mode of ['SEMANTIC', 'KEYWORD', 'HYBRID']) {
  const times = [], recalls = [], reciprocal = []
  for (const test of fixture.questions) {
    const start = performance.now()
    const results = await request(prefix + '/search', { query: test.question, mode, limit: fixture.k })
    times.push(performance.now() - start)
    const found = test.expected.filter(label => results.some(result => matches(result, label))).length
    recalls.push(found / test.expected.length)
    const rank = results.findIndex(result => test.expected.some(label => matches(result, label))) + 1
    reciprocal.push(rank === 0 ? 0 : 1 / rank)
  }
  retrieval[mode] = { recallAtK: mean(recalls), mrr: mean(reciprocal), meanLatencyMs: mean(times) }
}

const answers = []
if (process.env.ASKREPO_EVAL_CHAT !== 'false') {
  for (const [index, test] of fixture.questions.entries()) {
    const result = await request(prefix + '/chat', { question: test.question })
    const correct = result.sources.filter(source => desired[index].some(label => matches(source, label))).length
    answers.push({
      question: test.question, answer: result.answer,
      citationPrecision: result.sources.length ? correct / result.sources.length : null,
      sources: result.sources, groundedness: 'manual review required',
    })
  }
}
console.log(JSON.stringify({ repository: fixture.repository, k: fixture.k, retrieval, answers }, null, 2))
