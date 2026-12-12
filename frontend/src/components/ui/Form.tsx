import { Eye, EyeOff, type LucideIcon } from 'lucide-react'
import { useState, type ComponentPropsWithRef, type ReactNode } from 'react'
import { cn } from '../../lib/cn'

const controlBase =
  'block w-full rounded-lg border bg-white px-3 text-sm text-ink shadow-sm transition placeholder:text-faint focus:outline-none focus:ring-4 disabled:cursor-not-allowed disabled:bg-slate-50 disabled:text-slate-500'
const controlIdle = 'border-slate-200 focus:border-brand-500 focus:ring-brand-500/10'
const controlError = 'border-red-300 focus:border-red-500 focus:ring-red-500/10'

function describedBy(
  id: string,
  error: string | undefined,
  hint: string | undefined,
  existing: string | undefined,
): string | undefined {
  const values = [existing, error ? `${id}-error` : undefined, hint ? `${id}-hint` : undefined]
    .filter(Boolean)
    .join(' ')
  return values || undefined
}

export function FieldShell({
  children,
  className,
  error,
  hint,
  id,
  label,
  required,
}: {
  children: ReactNode
  className?: string
  error?: string
  hint?: string
  id: string
  label: string
  required?: boolean
}) {
  return (
    <div className={cn('space-y-1.5', className)}>
      <span className="flex items-center gap-1">
        <label className="block text-[13px] font-medium text-slate-700" htmlFor={id}>
          {label}
        </label>
        {required && (
          <span aria-hidden="true" className="text-red-600">
            *
          </span>
        )}
      </span>
      {children}
      {hint && !error && (
        <p className="text-xs leading-5 text-muted" id={`${id}-hint`}>
          {hint}
        </p>
      )}
      {error && (
        <p className="text-xs font-medium leading-5 text-red-600" id={`${id}-error`}>
          {error}
        </p>
      )}
    </div>
  )
}

type BaseFieldProps = {
  id: string
  label: string
  error?: string
  hint?: string
  containerClassName?: string
}

export type TextInputProps = BaseFieldProps &
  Omit<ComponentPropsWithRef<'input'>, 'id'> & {
    leadingIcon?: LucideIcon
  }

export function TextInput({
  className,
  containerClassName,
  error,
  hint,
  id,
  label,
  leadingIcon: LeadingIcon,
  required,
  ...props
}: TextInputProps) {
  return (
    <FieldShell
      className={containerClassName}
      error={error}
      hint={hint}
      id={id}
      label={label}
      required={required}
    >
      <span className="relative block">
        {LeadingIcon && (
          <LeadingIcon
            aria-hidden="true"
            className="pointer-events-none absolute left-3 top-1/2 size-4 -translate-y-1/2 text-slate-400"
          />
        )}
        <input
          aria-describedby={describedBy(id, error, hint, props['aria-describedby'])}
          aria-invalid={error ? true : props['aria-invalid']}
          className={cn(
            controlBase,
            error ? controlError : controlIdle,
            'min-h-10',
            LeadingIcon && 'pl-9',
            className,
          )}
          id={id}
          required={required}
          {...props}
        />
      </span>
    </FieldShell>
  )
}

export function PasswordInput({
  className,
  containerClassName,
  error,
  hint,
  id,
  label,
  required,
  ...props
}: TextInputProps) {
  const [visible, setVisible] = useState(false)
  return (
    <FieldShell
      className={containerClassName}
      error={error}
      hint={hint}
      id={id}
      label={label}
      required={required}
    >
      <span className="relative block">
        <input
          aria-describedby={describedBy(id, error, hint, props['aria-describedby'])}
          aria-invalid={error ? true : props['aria-invalid']}
          className={cn(
            controlBase,
            error ? controlError : controlIdle,
            'min-h-11 pr-11',
            className,
          )}
          id={id}
          required={required}
          type={visible ? 'text' : 'password'}
          {...props}
        />
        <button
          aria-label={`${visible ? 'Hide' : 'Show'} ${label.toLowerCase()}`}
          className="absolute right-1.5 top-1/2 inline-flex size-8 -translate-y-1/2 items-center justify-center rounded-md text-slate-500 transition hover:bg-slate-100 hover:text-slate-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
          onClick={() => setVisible((current) => !current)}
          type="button"
        >
          {visible ? (
            <EyeOff aria-hidden="true" className="size-4" />
          ) : (
            <Eye aria-hidden="true" className="size-4" />
          )}
        </button>
      </span>
    </FieldShell>
  )
}

type SelectFieldProps = BaseFieldProps &
  ComponentPropsWithRef<'select'> & {
    children: ReactNode
  }

export function SelectField({
  children,
  className,
  containerClassName,
  error,
  hint,
  id,
  label,
  required,
  ...props
}: SelectFieldProps) {
  return (
    <FieldShell
      className={containerClassName}
      error={error}
      hint={hint}
      id={id}
      label={label}
      required={required}
    >
      <span className="relative block">
        <select
          aria-describedby={describedBy(id, error, hint, props['aria-describedby'])}
          aria-invalid={error ? true : props['aria-invalid']}
          className={cn(
            controlBase,
            error ? controlError : controlIdle,
            'min-h-10 appearance-none pr-9',
            className,
          )}
          id={id}
          required={required}
          {...props}
        >
          {children}
        </select>
        <svg
          aria-hidden="true"
          className="pointer-events-none absolute right-3 top-1/2 size-4 -translate-y-1/2 text-slate-400"
          fill="none"
          viewBox="0 0 24 24"
        >
          <path
            d="m6 9 6 6 6-6"
            stroke="currentColor"
            strokeLinecap="round"
            strokeLinejoin="round"
            strokeWidth="1.8"
          />
        </svg>
      </span>
    </FieldShell>
  )
}

type TextareaFieldProps = BaseFieldProps &
  Omit<ComponentPropsWithRef<'textarea'>, 'id'>

export function TextareaField({
  className,
  containerClassName,
  error,
  hint,
  id,
  label,
  required,
  rows = 3,
  ...props
}: TextareaFieldProps) {
  return (
    <FieldShell
      className={containerClassName}
      error={error}
      hint={hint}
      id={id}
      label={label}
      required={required}
    >
      <textarea
        aria-describedby={describedBy(id, error, hint, props['aria-describedby'])}
        aria-invalid={error ? true : props['aria-invalid']}
        className={cn(
          controlBase,
          error ? controlError : controlIdle,
          'min-h-20 resize-y py-2.5',
          className,
        )}
        id={id}
        required={required}
        rows={rows}
        {...props}
      />
    </FieldShell>
  )
}

type DateFieldProps = BaseFieldProps & Omit<TextInputProps, 'id' | 'label' | 'type' | 'leadingIcon'>

export function DateField(props: DateFieldProps) {
  return <TextInput {...props} type="date" />
}

export function TimeField(props: DateFieldProps) {
  return <TextInput {...props} type="time" />
}

export function CheckboxField({
  className,
  description,
  id,
  label,
  ...props
}: {
  className?: string
  description?: string
  id: string
  label: string
} & Omit<ComponentPropsWithRef<'input'>, 'id' | 'type'>) {
  return (
    <div
      className={cn(
        'rounded-lg border border-slate-200 bg-white text-sm transition hover:border-slate-300 has-[:checked]:border-brand-300 has-[:checked]:bg-brand-50/50',
        className,
      )}
    >
      <label className="flex cursor-pointer items-start gap-3 p-3" htmlFor={id}>
        <input
          aria-describedby={description ? `${id}-description` : props['aria-describedby']}
          className="mt-0.5 size-4 shrink-0 rounded border-slate-300 text-primary accent-primary focus:ring-2 focus:ring-primary focus:ring-offset-1"
          id={id}
          type="checkbox"
          {...props}
        />
        <span className="block font-medium text-slate-700">{label}</span>
      </label>
      {description && (
        <p className="-mt-1 px-3 pb-3 pl-10 text-xs leading-5 text-muted" id={`${id}-description`}>
          {description}
        </p>
      )}
    </div>
  )
}
