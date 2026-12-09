import { type LucideIcon } from 'lucide-react'
import type { ComponentPropsWithRef, ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { buttonClassName, type ButtonSize, type ButtonVariant } from './Button'

export function LinkButton({
  children,
  className,
  icon: Icon,
  size = 'md',
  variant = 'secondary',
  ...props
}: Omit<ComponentPropsWithRef<typeof Link>, 'className'> & {
  children: ReactNode
  className?: string
  icon?: LucideIcon
  size?: ButtonSize
  variant?: ButtonVariant
}) {
  return (
    <Link className={buttonClassName(variant, size, className)} {...props}>
      {Icon && <Icon aria-hidden="true" className="size-4" />}
      {children}
    </Link>
  )
}
