import { describe, expect, it } from 'vitest'
import { csvCell, toCsv } from './download'

describe('CSV export', () => {
  it('prefixes every spreadsheet formula prefix with an apostrophe', () => {
    expect(csvCell('=cmd|calc')).toBe('"\'=cmd|calc"')
    expect(csvCell('+SUM(A1)')).toBe('"\'+SUM(A1)"')
    expect(csvCell('-2+3')).toBe('"\'-2+3"')
    expect(csvCell('@HYPERLINK')).toBe('"\'@HYPERLINK"')
  })

  it('protects a formula hidden behind leading spaces', () => {
    expect(csvCell('  =1+1')).toBe('"\'  =1+1"')
  })

  it('does not mangle numeric cells', () => {
    expect(csvCell(-5)).toBe('-5')
    expect(csvCell(120)).toBe('120')
  })

  it('escapes quotes and builds a full document', () => {
    expect(csvCell('say "hi"')).toBe('"say ""hi"""')
    expect(toCsv(['Task', 'Minutes'], [['=danger', 30]])).toBe(
      '"Task","Minutes"\r\n"\'=danger",30',
    )
  })
})
