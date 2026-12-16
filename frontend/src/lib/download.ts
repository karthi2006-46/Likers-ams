/** Saves a server-generated file without leaving the page. */
export function saveBlob(blob: Blob, filename: string): void {
  if (typeof URL.createObjectURL !== 'function') return
  const url = URL.createObjectURL(blob)
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = filename
  anchor.rel = 'noopener'
  document.body.appendChild(anchor)
  anchor.click()
  anchor.remove()
  URL.revokeObjectURL(url)
}

export function csvCell(value: string | number | null | undefined): string {
  if (typeof value === 'number') return String(value)
  const text = value == null ? '' : String(value)
  const trimmed = text.trimStart()
  // Same spreadsheet formula-injection rule as the Excel export.
  const safe = trimmed !== '' && '=+-@'.includes(trimmed[0]) ? `'${text}` : text
  return `"${safe.replaceAll('"', '""')}"`
}

export function toCsv(headers: string[], rows: Array<Array<string | number | null | undefined>>): string {
  return [headers, ...rows].map((row) => row.map(csvCell).join(',')).join('\r\n')
}
