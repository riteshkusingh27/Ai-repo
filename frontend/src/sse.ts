import { apiFetch, type ChatAnswer } from './api'

export interface StreamEvent { event: string; data: unknown }

export async function readEvents(body: ReadableStream<Uint8Array>, handle: (event: StreamEvent) => void) {
  const reader = body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''
  let complete = false
  try {
    while (!complete) {
      const update = await reader.read()
      complete = update.done
      buffer += decoder.decode(update.value, { stream: !complete })
      if (buffer.length > 1_000_000) throw new Error('The answer stream exceeded its event size limit.')
      let boundary: RegExpExecArray | null
      while ((boundary = /\r?\n\r?\n/.exec(buffer))) {
        const frame = buffer.slice(0, boundary.index)
        buffer = buffer.slice(boundary.index + boundary[0].length)
        let event = 'message'
        const data: string[] = []
        for (const line of frame.split(/\r?\n/)) {
          if (line.startsWith('event:')) event = line.slice(6).trim()
          if (line.startsWith('data:')) data.push(line.slice(5).replace(/^ /, ''))
        }
        if (data.length) handle({ event, data: JSON.parse(data.join('\n')) as unknown })
      }
    }
  } finally {
    if (!complete) await reader.cancel().catch(() => {})
    reader.releaseLock()
  }
}

export async function streamChat(path: string, question: string, conversationId: string, signal: AbortSignal,
                                 onFragment: (text: string) => void): Promise<ChatAnswer> {
  const response = await apiFetch(path + '/stream', {
    method: 'POST', headers: { Accept: 'text/event-stream' }, body: JSON.stringify({ question, conversationId }), signal,
  })
  if (!response.body) throw new Error('The server returned an empty stream.')
  let answer: ChatAnswer | undefined
  await readEvents(response.body, frame => {
    if (frame.event === 'content') onFragment((frame.data as { text: string }).text)
    if (frame.event === 'completion') answer = frame.data as ChatAnswer
    if (frame.event === 'error') throw new Error((frame.data as { message: string }).message)
  })
  if (!answer) throw new Error('The answer stream closed before completion.')
  return answer
}
