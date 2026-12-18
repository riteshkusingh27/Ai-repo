import { useEffect, useState } from 'react'
import { Link, Navigate, Route, Routes } from 'react-router-dom'
import { api, resetCsrf, type Account, type Health } from './api'
import { SignIn } from './SignIn'
import { Notice } from './Notice'
import { Repositories } from './Repositories'
import { ChatRoute } from './Chat'

export function App() {
  const [health, setHealth] = useState<Health>()
  const [error, setError] = useState('')
  const [account, setAccount] = useState<Account | null | undefined>()
  useEffect(() => {
    const abort = new AbortController()
    api<Health>('/health', { signal: abort.signal }).then(setHealth).catch((failure: Error) => {
      if (!abort.signal.aborted) setError(failure.message)
    })
    return () => abort.abort()
  }, [])
  useEffect(() => {
    const abort = new AbortController()
    const expired = () => setAccount(null)
    window.addEventListener('askrepo:session-expired', expired)
    api<Account>('/auth/me', { signal: abort.signal }).then(setAccount).catch(() => {
      if (!abort.signal.aborted) setAccount(null)
    })
    return () => { abort.abort(); window.removeEventListener('askrepo:session-expired', expired) }
  }, [])

  async function logout() {
    try {
      await api<void>('/auth/logout', { method: 'POST' })
      resetCsrf()
      setAccount(null)
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : 'Could not sign out.')
    }
  }
  return <div className="application">
    <header className="topbar">
      <Link to="/" className="brand">Ask<span>Repo</span></Link>
      <div className="account-status">
        <span className={health ? 'connection online' : 'connection'}>{health ? 'Backend connected' : error ? 'Backend unavailable' : 'Connecting'}</span>
        {account && <button className="subtle" onClick={() => void logout()} title={account.email}>Sign out</button>}
      </div>
    </header>
    <main>
      {error && <div className="connection-error"><Notice kind="error">{error}</Notice></div>}
      {account === undefined ? <div className="workspace"><Notice>Checking session…</Notice></div> : account === null
        ? <SignIn onAccount={setAccount} />
        : <Routes>
          <Route path="/" element={<Repositories />} />
          <Route path="/repositories/:id/chat" element={<ChatRoute />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>}
    </main>
  </div>
}
