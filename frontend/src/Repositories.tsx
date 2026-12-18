import { useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { api, ApiError, type IndexingJob, type Repository } from './api'
import { Notice } from './Notice'
import './repositories.css'

const terminal = (job: IndexingJob) => job.status === 'READY' || job.status === 'FAILED' || job.status === 'INGESTED'

export function Repositories() {
  const [repositories, setRepositories] = useState<Repository[]>([])
  const [jobs, setJobs] = useState<Record<string, IndexingJob>>({})
  const [url, setUrl] = useState('')
  const [loading, setLoading] = useState(true)
  const [pending, setPending] = useState<string>()
  const [confirm, setConfirm] = useState<string>()
  const [error, setError] = useState('')
  const [refresh, setRefresh] = useState(0)
  const activeIds = repositories.filter(repo =>
    jobs[repo.id] ? !terminal(jobs[repo.id]) : ['PENDING', 'INDEXING'].includes(repo.status),
  ).map(repo => repo.id).sort().join(',')

  useEffect(() => {
    const abort = new AbortController()
    setLoading(true)
    api<Repository[]>('/repositories', { signal: abort.signal })
      .then(setRepositories)
      .catch((failure: Error) => { if (!abort.signal.aborted) setError(failure.message) })
      .finally(() => { if (!abort.signal.aborted) setLoading(false) })
    return () => abort.abort()
  }, [refresh])

  useEffect(() => {
    if (!activeIds) return
    const abort = new AbortController()
    const timers: ReturnType<typeof setTimeout>[] = []
    async function poll(id: string) {
      try {
        const job = await api<IndexingJob>(`/repositories/${id}/status`, { signal: abort.signal })
        if (terminal(job)) {
          const repo = await api<Repository>(`/repositories/${id}`, { signal: abort.signal })
          if (abort.signal.aborted) return
          setRepositories(previous => previous.map(item => item.id === id ? repo : item))
          setJobs(previous => ({ ...previous, [id]: job }))
        } else if (!abort.signal.aborted) {
          setJobs(previous => ({ ...previous, [id]: job }))
          timers.push(setTimeout(() => { void poll(id) }, 1600))
        }
      } catch (failure) {
        if (!abort.signal.aborted && !(failure instanceof ApiError && failure.status === 404)) {
          setError(failure instanceof Error ? failure.message : 'Could not read indexing progress.')
        }
      }
    }
    activeIds.split(',').forEach(id => { void poll(id) })
    return () => { abort.abort(); timers.forEach(clearTimeout) }
  }, [activeIds])

  async function operation(name: string, action: () => Promise<void>) {
    if (pending) return
    setPending(name)
    setError('')
    try { await action() }
    catch (failure) { setError(failure instanceof Error ? failure.message : 'Request failed.') }
    finally { setPending(undefined) }
  }

  function register(event: FormEvent) {
    event.preventDefault()
    void operation('register', async () => {
      const repo = await api<Repository>('/repositories', { method: 'POST', body: JSON.stringify({ url: url.trim() }) })
      setRepositories(previous => [repo, ...previous])
      setUrl('')
    })
  }

  function startIndex(id: string) {
    void operation(id, async () => {
      const job = await api<IndexingJob>(`/repositories/${id}/index`, { method: 'POST' })
      setJobs(previous => ({ ...previous, [id]: job }))
      setRepositories(previous => previous.map(repo => repo.id === id ? { ...repo, status: 'INDEXING' } : repo))
    })
  }

  function remove(id: string) {
    void operation(id, async () => {
      await api<void>(`/repositories/${id}`, { method: 'DELETE' })
      setRepositories(previous => previous.filter(repo => repo.id !== id))
      setConfirm(undefined)
    })
  }

  return <section className="workspace">
    <h1>Repositories</h1>
    <p className="muted">Index a public GitHub repository to ask questions about its source code.</p>
    <form className="register-panel" onSubmit={register}>
      <label htmlFor="repo-url">GitHub repository URL</label>
      <div className="register-input">
        <input id="repo-url" type="url" value={url} onChange={event => setUrl(event.target.value)}
          placeholder="https://github.com/owner/repository" required maxLength={200} />
        <button className="primary" disabled={loading || !!pending || !url.trim()}>Add repository</button>
      </div>
    </form>
    {error && <Notice kind="error">{error} <button className="subtle" onClick={() => { setError(''); setRefresh(i => i + 1) }}>Reload</button></Notice>}
    {loading ? <Notice>Loading repositories…</Notice> : repositories.length === 0 && <Notice>No repositories yet.</Notice>}
    <div className="repository-list">
      {repositories.map(repo => {
        const job = jobs[repo.id]
        const busy = !!job && !terminal(job)
        return <article key={repo.id} className="repository-card">
          <div className="repository-info">
            <a href={repo.url} target="_blank" rel="noreferrer" className="repository-name">{repo.owner}/{repo.name}</a>
            <span className={`status status-${busy ? 'indexing' : repo.status.toLowerCase()}`}>
              {busy ? job.stage.toLowerCase().replaceAll('_', ' ') : repo.status.toLowerCase()}
            </span>
            {job && <p className="muted counts">{job.processedFiles} processed · {job.skippedFiles} skipped</p>}
            {job?.error && <p className="job-error" role="status">{job.error}</p>}
          </div>
          <div className="repository-actions">
            <button disabled={busy || !!pending} onClick={() => startIndex(repo.id)}>{job?.status === 'FAILED' ? 'Retry' : 'Index repository'}</button>
            {repo.status === 'READY' && !busy ? <Link className="button primary" to={`/repositories/${repo.id}/chat`}>Open chat</Link> :
              <button disabled title="Index this repository to enable chat">Open chat</button>}
            {confirm === repo.id ? <>
              <button className="danger" disabled={!!pending} onClick={() => remove(repo.id)}>Confirm deletion</button>
              <button className="subtle" onClick={() => setConfirm(undefined)}>Cancel</button>
            </> : <button className="subtle danger" onClick={() => setConfirm(repo.id)} disabled={!!pending}>Delete</button>}
          </div>
        </article>
      })}
    </div>
  </section>
}
