import { Loader2, type LucideIcon } from 'lucide-react'
import type { ComponentPropsWithRef } from 'react'
import { cn } from '../../lib/cn'

export type ButtonVariant = 'primary' | 'secondary' | 'ghost' | 'subtle' | 'danger' | 'success'
export type ButtonSize = 'sm' | 'md' | 'lg' | 'icon' | 'icon-sm'

const variants: Record<ButtonVariant, string> = {
  primary:
    'border border-transparent bg-primary text-white shadow-sm hover:bg-brand-700 active:bg-brand-800',
  secondary:
    'border border-slate-200 bg-white text-slate-700 shadow-sm hover:border-slate-300 hover:bg-slate-50 active:bg-slate-100',
  ghost:
    'border border-transparent bg-transparent text-slate-600 hover:bg-slate-100 hover:text-slate-900',
  subtle:
    'border border-transparent bg-slate-100 text-slate-700 hover:bg-slate-200 active:bg-slate-200',
  danger:
    'border border-transparent bg-red-600 text-white shadow-sm hover:bg-red-700 active:bg-red-800',
  success:
    'border border-transparent bg-emerald-600 text-white shadow-sm hover:bg-emerald-700 active:bg-emerald-800',
}

const sizes: Record<ButtonSize, string> = {
  sm: 'min-h-8 gap-1.5 rounded-lg px-2.5 text-xs font-semibold',
  md: 'min-h-10 gap-2 rounded-lg px-3.5 text-sm font-semibold',
  lg: 'min-h-11 gap-2 rounded-xl px-5 text-sm font-semibold',
  icon: 'size-10 rounded-lg',
  'icon-sm': 'size-8 rounded-lg',
}

const base =
  'inline-flex select-none items-center justify-center whitespace-nowrap font-semibold transition duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55'

export function buttonClassName(
  variant: ButtonVariant = 'secondary',
  size: ButtonSize = 'md',
  className?: string,
): string {
  return cn(base, variants[variant], sizes[size], className)
}

export interface ButtonProps extends ComponentPropsWithRef<'button'> {
  variant?: ButtonVariant
  size?: ButtonSize
  isLoading?: boolean
  icon?: LucideIcon
  iconRight?: LucideIcon
}

export function Button({
  children,
  className,
  disabled,
  icon: Icon,
  iconRight: IconRight,
  isLoading = false,
  size = 'md',
  type = 'button',
  variant = 'secondary',
  ...props
}: ButtonProps) {
  return (
    <button
      aria-busy={isLoading || undefined}
      className={buttonClassName(variant, size, className)}
      disabled={disabled || isLoading}
      type={type}
      {...props}
    >
      {isLoading ? (
        <Loader2 aria-hidden="true" className="size-4 animate-spin" />
      ) : (
        Icon && <Icon aria-hidden="true" className="size-4" />
      )}
      {children}
      {IconRight && !isLoading && <IconRight aria-hidden="true" className="size-4" />}
    </button>
  )
}

