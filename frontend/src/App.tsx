import { useEffect, useState } from 'react'
import { Link, Navigate, Route, Routes } from 'react-router-dom'
import { api, type Health } from './api'
import { Notice } from './Notice'
import { Repositories } from './Repositories'
import { ChatRoute } from './Chat'

export function App() {
  const [health, setHealth] = useState<Health>()
  const [error, setError] = useState('')
  useEffect(() => {
    const abort = new AbortController()
    api<Health>('/health', { signal: abort.signal }).then(setHealth).catch((failure: Error) => {
      if (!abort.signal.aborted) setError(failure.message)
    })
    return () => abort.abort()
  }, [])
  return <div className="application">
    <header className="topbar">
      <Link to="/" className="brand">Ask<span>Repo</span></Link>
      <span className={health ? 'connection online' : 'connection'}>{health ? 'Backend connected' : 'Connecting'}</span>
    </header>
    <main>
      {error && <div className="connection-error"><Notice kind="error">{error}</Notice></div>}
      <Routes>
        <Route path="/" element={<Repositories />} />
        <Route path="/repositories/:id/chat" element={<ChatRoute />} />
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </main>
  </div>
}
