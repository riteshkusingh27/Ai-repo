import { useState, type FormEvent } from 'react'
import { api, resetCsrf, type Account } from './api'
import { Notice } from './Notice'
import './auth.css'

export function SignIn({ onAccount }: { onAccount: (account: Account) => void }) {
  const [register, setRegister] = useState(false)
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  async function submit(event: FormEvent) {
    event.preventDefault()
    if (busy) return
    setBusy(true)
    setError('')
    try {
      const account = await api<Account>(register ? '/auth/register' : '/auth/login', {
        method: 'POST', body: JSON.stringify({ email, password }),
      })
      resetCsrf()
      onAccount(account)
    } catch (failure) { setError(failure instanceof Error ? failure.message : 'Could not sign in.') }
    finally { setBusy(false) }
  }

  return <section className="auth-panel">
    <h1>{register ? 'Create your account' : 'Sign in to AskRepo'}</h1>
    {error && <Notice kind="error">{error}</Notice>}
    <form onSubmit={event => void submit(event)}>
      <label htmlFor="email">Email</label>
      <input id="email" type="email" autoComplete="username" value={email}
        onChange={event => setEmail(event.target.value)} maxLength={254} required />
      <label htmlFor="password">Password</label>
      <input id="password" type="password" autoComplete={register ? 'new-password' : 'current-password'} value={password}
        onChange={event => setPassword(event.target.value)} minLength={12} maxLength={72} required />
      {register && <p className="muted password-help">Use at least 12 characters.</p>}
      <button className="primary" disabled={busy}>{register ? 'Create account' : 'Sign in'}</button>
    </form>
    <button className="subtle" disabled={busy} onClick={() => { setRegister(!register); setError('') }}>
      {register ? 'I already have an account' : 'Create an account'}
    </button>
  </section>
}
