import { X } from 'lucide-react'
import {
  useEffect,
  useId,
  useRef,
  type ReactNode,
} from 'react'
import { createPortal } from 'react-dom'
import { cn } from '../../lib/cn'
import { Button } from './Button'

const sizes = {
  sm: 'max-w-md',
  md: 'max-w-lg',
  lg: 'max-w-2xl',
  xl: 'max-w-4xl',
}

export function Modal({
  children,
  description,
  footer,
  onClose,
  open,
  size = 'md',
  title,
}: {
  children?: ReactNode
  description?: ReactNode
  footer?: ReactNode
  onClose: () => void
  open: boolean
  size?: keyof typeof sizes
  title: string
}) {
  const titleId = useId()
  const descriptionId = useId()
  const panelRef = useRef<HTMLDivElement>(null)
  const onCloseRef = useRef(onClose)

  useEffect(() => {
    onCloseRef.current = onClose
  }, [onClose])

  useEffect(() => {
    if (!open) return

    const previouslyFocused = document.activeElement instanceof HTMLElement
      ? document.activeElement
      : null
    const originalOverflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    const panel = panelRef.current

    const focusableSelector =
      'a[href], button:not([disabled]), textarea:not([disabled]), input:not([disabled]), select:not([disabled]), [tabindex]:not([tabindex="-1"])'

    function focusableElements(): HTMLElement[] {
      if (!panel) return []
      return Array.from(panel.querySelectorAll<HTMLElement>(focusableSelector))
    }

    const autoFocusTarget = panel?.querySelector<HTMLElement>('[data-autofocus]')
    if (autoFocusTarget) autoFocusTarget.focus()
    else panel?.focus()

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        event.preventDefault()
        onCloseRef.current()
        return
      }
      if (event.key !== 'Tab') return
      const items = focusableElements()
      if (items.length === 0) {
        event.preventDefault()
        return
      }
      const first = items[0]
      const last = items[items.length - 1]
      const active = document.activeElement
      if (event.shiftKey && (active === first || !panel?.contains(active))) {
        event.preventDefault()
        last.focus()
      } else if (!event.shiftKey && active === last) {
        event.preventDefault()
        first.focus()
      }
    }

    document.addEventListener('keydown', handleKeyDown)
    return () => {
      document.removeEventListener('keydown', handleKeyDown)
      document.body.style.overflow = originalOverflow
      previouslyFocused?.focus()
    }
  }, [open])

  if (!open) return null

  return createPortal(
    <div
      className="fixed inset-0 z-50 overflow-y-auto bg-slate-950/45 p-4 backdrop-blur-[2px] animate-fade-in sm:p-6"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onCloseRef.current()
      }}
      role="presentation"
    >
      <div className="flex min-h-full items-center justify-center">
        <div
          aria-describedby={description ? descriptionId : undefined}
          aria-labelledby={titleId}
          aria-modal="true"
          className={cn(
            'relative w-full overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-pop outline-none animate-scale-in',
            sizes[size],
          )}
          ref={panelRef}
          role="dialog"
          tabIndex={-1}
        >
          <div className="flex items-start justify-between gap-4 border-b border-slate-100 px-5 py-4 sm:px-6">
            <div className="min-w-0">
              <h2
                className="text-base font-semibold tracking-tight text-ink"
                id={titleId}
              >
                {title}
              </h2>
              {description && (
                <div className="mt-1 text-[13px] leading-5 text-muted" id={descriptionId}>
                  {description}
                </div>
              )}
            </div>
            <Button
              aria-label="Close dialog"
              className="-mr-1 -mt-1 shrink-0"
              onClick={() => onCloseRef.current()}
              size="icon-sm"
              variant="ghost"
            >
              <X aria-hidden="true" className="size-4" />
            </Button>
          </div>
          {children && <div className="px-5 py-5 sm:px-6">{children}</div>}
          {footer && (
            <div className="flex flex-wrap items-center justify-end gap-2 border-t border-slate-100 bg-slate-50/70 px-5 py-4 sm:px-6">
              {footer}
            </div>
          )}
        </div>
      </div>
    </div>,
    document.body,
  )
}

export function ConfirmationDialog({
  cancelLabel = 'Cancel',
  children,
  confirmLabel = 'Confirm',
  description,
  isLoading = false,
  onClose,
  onConfirm,
  open,
  title,
  tone = 'danger',
}: {
  cancelLabel?: string
  children?: ReactNode
  confirmLabel?: string
  description?: ReactNode
  isLoading?: boolean
  onClose: () => void
  onConfirm: () => void
  open: boolean
  title: string
  tone?: 'danger' | 'primary' | 'success'
}) {
  return (
    <Modal
      description={description}
      footer={
        <>
          <Button disabled={isLoading} onClick={onClose} variant="secondary">
            {cancelLabel}
          </Button>
          <Button
            isLoading={isLoading}
            onClick={onConfirm}
            variant={tone === 'success' ? 'success' : tone === 'danger' ? 'danger' : 'primary'}
          >
            {confirmLabel}
          </Button>
        </>
      }
      onClose={onClose}
      open={open}
      size="sm"
      title={title}
    >
      {children}
    </Modal>
  )
}
