import { cn } from '../../lib/cn'
import { initials } from '../../lib/format'

const palettes = [
  'bg-brand-100 text-brand-700 ring-brand-200',
  'bg-emerald-100 text-emerald-700 ring-emerald-200',
  'bg-amber-100 text-amber-800 ring-amber-200',
  'bg-violet-100 text-violet-700 ring-violet-200',
  'bg-sky-100 text-sky-700 ring-sky-200',
  'bg-rose-100 text-rose-700 ring-rose-200',
  'bg-teal-100 text-teal-700 ring-teal-200',
]

function paletteFor(name: string): string {
  let hash = 0
  for (let index = 0; index < name.length; index += 1) {
    hash = (hash * 31 + name.charCodeAt(index)) % 997
  }
  return palettes[hash % palettes.length]
}

const sizes = {
  xs: 'size-7 text-[10px]',
  sm: 'size-8 text-[11px]',
  md: 'size-9 text-xs',
  lg: 'size-11 text-sm',
  xl: 'size-14 text-base',
}

export function Avatar({
  name,
  size = 'md',
  className,
  ring = true,
}: {
  name: string
  size?: keyof typeof sizes
  className?: string
  ring?: boolean
}) {
  return (
    <span
      aria-hidden="true"
      className={cn(
        'inline-flex shrink-0 select-none items-center justify-center rounded-full font-semibold uppercase tracking-wide',
        paletteFor(name || '?'),
        sizes[size],
        ring && 'ring-1 ring-inset',
        className,
      )}
    >
      {initials(name)}
    </span>
  )
}

export function AvatarWithName({
  name,
  secondary,
  size = 'md',
  className,
}: {
  name: string
  secondary?: string
  size?: keyof typeof sizes
  className?: string
}) {
  return (
    <span className={cn('flex min-w-0 items-center gap-2.5', className)}>
      <Avatar name={name} size={size} />
      <span className="min-w-0">
        <span className="block truncate text-sm font-medium text-ink">{name}</span>
        {secondary && <span className="block truncate text-xs text-muted">{secondary}</span>}
      </span>
    </span>
  )
}
