import { MoreHorizontal, type LucideIcon } from 'lucide-react'
import { useEffect, useId, useRef, useState } from 'react'
import { createPortal } from 'react-dom'
import { cn } from '../../lib/cn'
import { Button } from './Button'

export interface ActionMenuItem {
  label: string
  icon?: LucideIcon
  onSelect: () => void
  tone?: 'default' | 'danger'
  disabled?: boolean
}

export function ActionMenu({
  items,
  label,
}: {
  items: ActionMenuItem[]
  label: string
}) {
  const [open, setOpen] = useState(false)
  const [coords, setCoords] = useState({ left: 0, top: 0 })
  const triggerRef = useRef<HTMLButtonElement>(null)
  const menuRef = useRef<HTMLDivElement>(null)
  const menuId = useId()

  useEffect(() => {
    if (!open) return

    function close() {
      setOpen(false)
    }

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        close()
        triggerRef.current?.focus()
      }
    }

    document.addEventListener('keydown', handleKeyDown)
    window.addEventListener('resize', close)
    document.addEventListener('scroll', close, true)
    const timer = window.setTimeout(() => {
      menuRef.current?.querySelector<HTMLElement>('[role="menuitem"]:not([disabled])')?.focus()
    }, 0)

    return () => {
      document.removeEventListener('keydown', handleKeyDown)
      window.removeEventListener('resize', close)
      document.removeEventListener('scroll', close, true)
      window.clearTimeout(timer)
    }
  }, [open])

  function openMenu() {
    const rect = triggerRef.current?.getBoundingClientRect()
    if (!rect) return
    const width = 208
    const estimatedHeight = items.length * 40 + 12
    const top =
      rect.bottom + estimatedHeight + 8 > window.innerHeight
        ? Math.max(8, rect.top - estimatedHeight - 6)
        : rect.bottom + 6
    const left = Math.min(Math.max(8, rect.right - width), window.innerWidth - width - 8)
    setCoords({ left, top })
    setOpen(true)
  }

  return (
    <>
      <Button
        aria-expanded={open}
        aria-haspopup="menu"
        aria-label={label}
        className="text-slate-500"
        onClick={() => (open ? setOpen(false) : openMenu())}
        ref={triggerRef}
        size="icon-sm"
        variant="ghost"
      >
        <MoreHorizontal aria-hidden="true" className="size-4" />
      </Button>
      {open &&
        createPortal(
          <>
            <div
              className="fixed inset-0 z-[70]"
              onMouseDown={() => setOpen(false)}
              role="presentation"
            />
            <div
              aria-label={label}
              className="fixed z-[71] w-52 overflow-hidden rounded-xl border border-slate-200 bg-white p-1 shadow-pop animate-scale-in"
              id={menuId}
              ref={menuRef}
              role="menu"
              style={{ left: coords.left, top: coords.top }}
            >
              {items.map((item) => {
                const Icon = item.icon
                return (
                  <button
                    className={cn(
                      'flex w-full items-center gap-2.5 rounded-lg px-2.5 py-2 text-left text-[13px] font-medium transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary disabled:cursor-not-allowed disabled:opacity-45',
                      item.tone === 'danger'
                        ? 'text-red-600 hover:bg-red-50'
                        : 'text-slate-600 hover:bg-slate-100 hover:text-slate-900',
                    )}
                    disabled={item.disabled}
                    key={item.label}
                    onClick={() => {
                      setOpen(false)
                      item.onSelect()
                    }}
                    role="menuitem"
                    type="button"
                  >
                    {Icon && <Icon aria-hidden="true" className="size-4" />}
                    {item.label}
                  </button>
                )
              })}
            </div>
          </>,
          document.body,
        )}
    </>
  )
}
