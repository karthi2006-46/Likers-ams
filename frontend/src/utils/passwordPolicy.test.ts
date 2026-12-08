import { describe, expect, it } from 'vitest'
import { fitsBcryptPasswordByteLimit } from './passwordPolicy'

describe('BCrypt password length policy', () => {
  it('accepts a password at the 72-byte limit', () => {
    expect(fitsBcryptPasswordByteLimit('x'.repeat(72))).toBe(true)
  })

  it('rejects a password beyond the limit', () => {
    expect(fitsBcryptPasswordByteLimit('x'.repeat(73))).toBe(false)
  })

  it('measures UTF-8 bytes rather than JavaScript characters', () => {
    expect(fitsBcryptPasswordByteLimit('é'.repeat(37))).toBe(false)
  })
})
