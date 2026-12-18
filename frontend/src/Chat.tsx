import { useEffect, useRef, useState, type FormEvent, type KeyboardEvent } from 'react'
import { Link, useParams } from 'react-router-dom'
import Markdown from 'react-markdown'
import { api, type Citation, type Conversation, type Message, type MessagePage, type Repository } from './api'
import { Notice } from './Notice'
import { streamChat } from './sse'
import './chat.css'

export function ChatRoute() {
  const { id } = useParams()
  return id ? <Chat key={id} repositoryId={id} /> : null
}

function Chat({ repositoryId: id }: { repositoryId: string }) {
  const [repository, setRepository] = useState<Repository>()
  const [conversations, setConversations] = useState<Conversation[]>([])
  const [selected, setSelected] = useState<string>()
  const [messages, setMessages] = useState<Message[]>([])
  const [cursor, setCursor] = useState<number | null>(null)
  const [question, setQuestion] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [initializing, setInitializing] = useState(true)
  const [loadingMessages, setLoadingMessages] = useState(false)
  const [retry, setRetry] = useState(0)
  const sendController = useRef<AbortController | null>(null)
  const endOfThread = useRef<HTMLDivElement | null>(null)
  const prefix = `/repositories/${id}`
  const conversationPath = prefix + '/conversations'

  useEffect(() => {
    const abort = new AbortController()
    setInitializing(true)
    Promise.all([api<Repository>(prefix, { signal: abort.signal }), api<Conversation[]>(conversationPath, { signal: abort.signal })])
      .then(([repo, threads]) => {
        setRepository(repo)
        setConversations(threads)
        setSelected(previous => previous ?? threads[0]?.id)
      })
      .catch((failure: Error) => { if (!abort.signal.aborted) setError(failure.message) })
      .finally(() => { if (!abort.signal.aborted) setInitializing(false) })
    return () => { abort.abort(); sendController.current?.abort() }
  }, [prefix, conversationPath, retry])

  useEffect(() => {
    setMessages([])
    setCursor(null)
    if (!selected) return
    const abort = new AbortController()
    setLoadingMessages(true)
    api<MessagePage>(`${conversationPath}/${selected}/messages`, { signal: abort.signal })
      .then(page => { setMessages([...page.messages].reverse()); setCursor(page.nextBefore) })
      .catch((failure: Error) => { if (!abort.signal.aborted) setError(failure.message) })
      .finally(() => { if (!abort.signal.aborted) setLoadingMessages(false) })
    return () => abort.abort()
  }, [conversationPath, selected, retry])

  async function create() {
    if (busy) return
    setBusy(true)
    setError('')
    try {
      const thread = await api<Conversation>(conversationPath, { method: 'POST', body: '{}' })
      setConversations(prior => [thread, ...prior])
      setSelected(thread.id)
    } catch (failure) { setError(failure instanceof Error ? failure.message : 'Could not create a chat.') }
    finally { setBusy(false) }
  }

  async function remove(thread: Conversation) {
    if (busy || !window.confirm(`Delete “${thread.title}”?`)) return
    setBusy(true)
    setError('')
    try {
      await api<void>(`${conversationPath}/${thread.id}`, { method: 'DELETE' })
      const remaining = conversations.filter(item => item.id !== thread.id)
      setConversations(remaining)
      if (selected === thread.id) setSelected(remaining[0]?.id)
    } catch (failure) { setError(failure instanceof Error ? failure.message : 'Could not delete the chat.') }
    finally { setBusy(false) }
  }

  async function older() {
    if (!selected || !cursor || loadingMessages || busy) return
    setLoadingMessages(true)
    try {
      const page = await api<MessagePage>(`${conversationPath}/${selected}/messages?before=${cursor}`)
      setMessages(prior => [...[...page.messages].reverse(), ...prior])
      setCursor(page.nextBefore)
    } catch (failure) { setError(failure instanceof Error ? failure.message : 'Could not load older messages.') }
    finally { setLoadingMessages(false) }
  }

  async function send(event?: FormEvent) {
    event?.preventDefault()
    const text = question.trim()
    if (!selected || !text || busy || loadingMessages || sendController.current) return
    const controller = new AbortController()
    sendController.current = controller
    setBusy(true)
    setQuestion('')
    setError('')
    const localId = -Date.now()
    const assistantId = localId - 1
    setMessages(prior => [...prior, { sequence: localId, role: 'USER', content: text, sources: [] },
      { sequence: assistantId, role: 'ASSISTANT', content: '', sources: [] }])
    try {
      const answer = await streamChat(prefix + '/chat', text, selected, controller.signal, fragment => {
        setMessages(prior => prior.map(message => message.sequence === assistantId
          ? { ...message, content: message.content + fragment } : message))
      })
      setMessages(prior => prior.map(message => message.sequence === assistantId
        ? { ...message, content: answer.answer, sources: answer.sources } : message))
      requestAnimationFrame(() => endOfThread.current?.scrollIntoView({ block: 'end', behavior: 'smooth' }))
    } catch (failure) {
      if (!controller.signal.aborted) setError(failure instanceof Error ? failure.message : 'Could not answer the question.')
      setMessages(prior => prior.filter(message => message.sequence !== localId && message.sequence !== assistantId))
      setQuestion(text)
    } finally {
      sendController.current = null
      setBusy(false)
    }
  }

  function submitWithEnter(event: KeyboardEvent<HTMLTextAreaElement>) {
    if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault()
      void send()
    }
  }

  return <div className="chat-layout">
    <aside className="chat-sidebar">
      <Link to="/" className="back-link">← Repositories</Link>
      <p className="current-repository">{repository ? `${repository.owner}/${repository.name}` : 'Repository chat'}</p>
      <button className="primary" onClick={() => void create()} disabled={busy || initializing || repository?.status !== 'READY'}>New chat</button>
      <h2 className="chat-nav-title">Conversations</h2>
      <ul className="conversations">
        {conversations.map(thread => <li key={thread.id} className={selected === thread.id ? 'selected' : ''}>
          <button className="thread-title" disabled={busy || loadingMessages} onClick={() => setSelected(thread.id)}>{thread.title}</button>
          <button className="subtle thread-delete" disabled={busy} aria-label={`Delete ${thread.title}`}
            onClick={() => void remove(thread)}>×</button>
        </li>)}
      </ul>
    </aside>
    <section className="chat-workspace" aria-label="Conversation">
      <div className="message-scroll">
        {initializing ? <Notice>Loading conversation…</Notice> : null}
        {error && <Notice kind="error">{error} <button className="subtle" onClick={() => { setError(''); setRetry(i => i + 1) }}>Reload</button></Notice>}
        {!initializing && !selected && <div className="chat-empty"><h1>Ask this repository</h1><p className="muted">Start a conversation to ask about the source code.</p></div>}
        {selected && !loadingMessages && messages.length === 0 && <div className="chat-empty"><h1>Ask this repository</h1><p className="muted">Ask about a class, a workflow, or how a feature is implemented.</p></div>}
        {cursor && <button onClick={() => void older()} disabled={loadingMessages || busy}>Load older messages</button>}
        {messages.map(message => <article key={message.sequence} className={`message ${message.role.toLowerCase()}`}>
          <h2>{message.role === 'USER' ? 'You' : 'AskRepo'}</h2>
          {message.role === 'USER' ? <p>{message.content}</p> : <div className="markdown"><Markdown skipHtml disallowedElements={['img']}>{message.content}</Markdown></div>}
          <Sources sources={message.sources} />
        </article>)}
        {busy && sendController.current && <p className="muted" role="status">Looking through the repository…</p>}
        <div ref={endOfThread} />
      </div>
      {selected && <form className="composer" onSubmit={event => void send(event)}>
        <label className="sr-only" htmlFor="question">Ask about the repository</label>
        <textarea id="question" rows={2} maxLength={1000} value={question} onChange={event => setQuestion(event.target.value)}
          onKeyDown={submitWithEnter} placeholder="Ask about your code…" disabled={busy || loadingMessages} />
        {busy && sendController.current
          ? <button type="button" onClick={() => sendController.current?.abort()}>Stop</button>
          : <button className="primary" disabled={busy || loadingMessages || !question.trim()}>Send</button>}
      </form>}
    </section>
  </div>
}

function Sources({ sources }: { sources: Citation[] }) {
  if (!sources.length) return null
  return <div className="citations" aria-label="Sources">
    {sources.map(source => <a key={source.id} href={source.url} target="_blank" rel="noreferrer">
      <strong>{source.filePath}</strong>
      <span>Lines {source.startLine}–{source.endLine} · {source.id}</span>
    </a>)}
  </div>
}
