import { expect, it, vi } from 'vitest'
import { readEvents } from './sse'

it('reassembles fragmented SSE frames and UTF-8 text', async () => {
  const bytes = new TextEncoder().encode('event: content\r\ndata: {"text":"café"}\r\n\r\nevent: completion\ndata: {}\n\n')
  const body = new ReadableStream<Uint8Array>({
    start(controller) {
      for (const byte of bytes) controller.enqueue(Uint8Array.of(byte))
      controller.close()
    },
  })
  const handler = vi.fn()
  await readEvents(body, handler)
  expect(handler.mock.calls).toEqual([
    [{ event: 'content', data: { text: 'café' } }], [{ event: 'completion', data: {} }],
  ])
})

it('cancels the reader when the server sends an error event', async () => {
  const cancel = vi.fn()
  const body = new ReadableStream<Uint8Array>({
    start(controller) {
      controller.enqueue(new TextEncoder().encode('event: error\ndata: {"message":"Unavailable"}\n\n'))
    },
    cancel,
  })
  await expect(readEvents(body, () => { throw new Error('Unavailable') })).rejects.toThrow('Unavailable')
  expect(cancel).toHaveBeenCalledOnce()
})
