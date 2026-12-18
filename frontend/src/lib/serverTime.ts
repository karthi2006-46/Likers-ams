import { useEffect, useMemo, useReducer } from 'react'

/**
 * The browser clock is never trusted for attendance timers. The API client records
 * the server's Date header, and every live timer is anchored to that offset.
 */
let serverOffsetMs = 0

export function noteServerTime(dateHeader?: string | null): void {
  if (!dateHeader) return
  const serverMs = Date.parse(dateHeader)
  if (!Number.isNaN(serverMs)) {
    serverOffsetMs = serverMs - Date.now()
  }
}

export function serverNowMs(): number {
  return Date.now() + serverOffsetMs
}

export function useServerTick(active: boolean): number {
  const [, rerender] = useReducer((value: number) => value + 1, 0)
  useEffect(() => {
    if (!active) return
    const id = window.setInterval(rerender, 1000)
    return () => window.clearInterval(id)
  }, [active])
  return serverNowMs()
}

/** A live duration in seconds, anchored to the last server value. */
export function useLiveSeconds(baseSeconds: number, running: boolean): number {
  const anchor = useMemo(() => ({ baseSeconds, atMs: serverNowMs() }), [baseSeconds])
  const now = useServerTick(running)
  if (!running) return baseSeconds
  return anchor.baseSeconds + Math.max(0, Math.floor((now - anchor.atMs) / 1000))
}
