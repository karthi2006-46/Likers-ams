import { describe, expect, it } from 'vitest'
import { formatLateMinutes } from './format'

describe('formatLateMinutes', () => {
  it('formats hours and minutes with zero padding', () => {
    expect(formatLateMinutes(0)).toBe('0h 00m')
    expect(formatLateMinutes(59)).toBe('0h 59m')
    expect(formatLateMinutes(60)).toBe('1h 00m')
    expect(formatLateMinutes(61)).toBe('1h 01m')
    expect(formatLateMinutes(1439)).toBe('23h 59m')
  })

  it('guards against negative and non-finite values', () => {
    expect(formatLateMinutes(-5)).toBe('0h 00m')
    expect(formatLateMinutes(Number.NaN)).toBe('0h 00m')
  })
})
