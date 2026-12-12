import { useId } from 'react'
import { DateField } from './Form'

export function DateRangePicker({
  className,
  from,
  fromLabel = 'From',
  onFromChange,
  onToChange,
  to,
  toLabel = 'To',
}: {
  className?: string
  from: string
  fromLabel?: string
  onFromChange: (value: string) => void
  onToChange: (value: string) => void
  to: string
  toLabel?: string
}) {
  const prefix = useId()
  return (
    <div className={className}>
      <div className="grid gap-3 sm:grid-cols-2">
        <DateField
          id={`${prefix}-from`}
          label={fromLabel}
          max={to || undefined}
          onChange={(event) => onFromChange(event.target.value)}
          value={from}
        />
        <DateField
          id={`${prefix}-to`}
          label={toLabel}
          min={from || undefined}
          onChange={(event) => onToChange(event.target.value)}
          value={to}
        />
      </div>
    </div>
  )
}
