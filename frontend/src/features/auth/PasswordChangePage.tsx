import { zodResolver } from '@hookform/resolvers/zod'
import { BadgeCheck, KeyRound, LockKeyhole, ShieldCheck } from 'lucide-react'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import { Button } from '../../components/ui/Button'
import { PasswordInput } from '../../components/ui/Form'
import {
  fitsBcryptPasswordByteLimit,
  MIN_PASSWORD_LENGTH,
  PASSWORD_BCRYPT_BYTE_LIMIT_MESSAGE,
} from '../../utils/passwordPolicy'

const passwordChangeSchema = z
  .object({
    currentPassword: z.string().min(1, 'Enter your current password.'),
    newPassword: z
      .string()
      .min(MIN_PASSWORD_LENGTH, `Use at least ${MIN_PASSWORD_LENGTH} characters.`),
    confirmPassword: z.string().min(1, 'Confirm your new password.'),
  })
  .refine((value) => fitsBcryptPasswordByteLimit(value.newPassword), {
    path: ['newPassword'],
    message: PASSWORD_BCRYPT_BYTE_LIMIT_MESSAGE,
  })
  .refine((value) => value.newPassword === value.confirmPassword, {
    path: ['confirmPassword'],
    message: 'The passwords do not match.',
  })

export type PasswordChangeValues = z.infer<typeof passwordChangeSchema>

export function PasswordChangePage({
  errorMessage,
  isSubmitting,
  onSubmit,
}: {
  errorMessage: string | null
  isSubmitting: boolean
  onSubmit: (values: PasswordChangeValues) => Promise<void>
}) {
  const {
    formState: { errors },
    handleSubmit,
    register,
  } = useForm<PasswordChangeValues>({ resolver: zodResolver(passwordChangeSchema) })

  return (
    <div className="grid min-h-screen bg-background lg:grid-cols-[1.08fr_1fr]">
      <aside className="relative hidden flex-col justify-between overflow-hidden bg-navy px-12 py-10 text-white lg:flex xl:px-16">
        <div aria-hidden="true" className="absolute inset-0 bg-grid-light opacity-70" />
        <div
          aria-hidden="true"
          className="absolute -bottom-36 -left-24 size-[30rem] rounded-full bg-brand-600/20 blur-3xl"
        />
        <div className="relative flex items-center gap-3">
          <span className="inline-flex size-10 items-center justify-center rounded-xl bg-white text-lg font-black tracking-tight text-navy shadow-sm">
            L
          </span>
          <div>
            <p className="text-[15px] font-semibold leading-tight tracking-tight">
              Likers <span className="text-brand-300">AMS</span>
            </p>
            <p className="text-[10px] font-medium uppercase tracking-[0.16em] text-slate-400">
              Attendance management suite
            </p>
          </div>
        </div>

        <div className="relative max-w-lg">
          <div className="inline-flex items-center gap-2 rounded-full border border-white/15 bg-white/[0.06] px-3 py-1.5 text-[11px] font-semibold uppercase tracking-[0.12em] text-brand-200">
            <ShieldCheck aria-hidden="true" className="size-3.5" />
            First sign-in security
          </div>
          <h1 className="mt-6 text-[42px] font-semibold leading-[1.08] tracking-[-0.035em]">
            A fresh password
            <span className="mt-2 block text-brand-300">for a clean start.</span>
          </h1>
          <p className="mt-5 max-w-md text-[15px] leading-7 text-slate-300">
            Your temporary password has served its purpose. Set a private passphrase that only
            you know before entering the workspace.
          </p>
          <ul className="mt-8 space-y-3 text-[13px] text-slate-300">
            {[
              `At least ${MIN_PASSWORD_LENGTH} characters`,
              'No more than 72 UTF-8 bytes',
              'You will sign in again after changing it',
            ].map((item) => (
              <li className="flex items-center gap-2.5" key={item}>
                <BadgeCheck aria-hidden="true" className="size-4 text-brand-300" />
                {item}
              </li>
            ))}
          </ul>
        </div>

        <p className="relative border-t border-white/10 pt-6 text-xs text-slate-400">
          © {new Date().getFullYear()} Likers Software Solutions
        </p>
      </aside>

      <main className="flex min-h-screen flex-col px-5 py-8 sm:px-8 lg:px-12">
        <div className="flex items-center gap-2.5 lg:hidden">
          <span className="inline-flex size-9 items-center justify-center rounded-xl bg-navy text-base font-black text-white">
            L
          </span>
          <p className="text-sm font-semibold text-ink">
            Likers <span className="text-brand-600">AMS</span>
          </p>
        </div>

        <div className="flex flex-1 items-center justify-center py-10">
          <section
            aria-labelledby="password-change-heading"
            className="w-full max-w-[26rem] animate-slide-up"
          >
            <div className="mb-6 flex size-12 items-center justify-center rounded-2xl border border-amber-100 bg-amber-50 text-amber-600 shadow-sm">
              <KeyRound aria-hidden="true" className="size-[22px]" />
            </div>
            <p className="text-[11px] font-semibold uppercase tracking-[0.16em] text-amber-600">
              First sign-in security
            </p>
            <h2
              className="mt-1.5 text-[28px] font-semibold leading-tight tracking-[-0.03em] text-ink"
              id="password-change-heading"
            >
              Change your temporary password
            </h2>
            <p className="mt-2.5 text-sm leading-6 text-muted">
              Choose a new password with at least {MIN_PASSWORD_LENGTH} characters and no more
              than 72 UTF-8 bytes. You&rsquo;ll sign in again after it changes.
            </p>

            {errorMessage && (
              <p
                className="mt-5 rounded-lg border border-red-200 bg-red-50 px-3.5 py-2.5 text-sm leading-6 text-red-800"
                role="alert"
              >
                {errorMessage}
              </p>
            )}

            <form className="mt-6 space-y-4" noValidate onSubmit={handleSubmit(onSubmit)}>
              <PasswordInput
                autoComplete="current-password"
                error={errors.currentPassword?.message}
                id="current-password"
                label="Current password"
                placeholder="Your temporary password"
                required
                {...register('currentPassword')}
              />
              <PasswordInput
                autoComplete="new-password"
                error={errors.newPassword?.message}
                hint={`At least ${MIN_PASSWORD_LENGTH} characters, 72 UTF-8 bytes maximum.`}
                id="new-password"
                label="New password"
                placeholder="Create a new password"
                required
                {...register('newPassword')}
              />
              <PasswordInput
                autoComplete="new-password"
                error={errors.confirmPassword?.message}
                id="confirm-new-password"
                label="Confirm new password"
                placeholder="Repeat your new password"
                required
                {...register('confirmPassword')}
              />
              <Button
                className="w-full"
                isLoading={isSubmitting}
                size="lg"
                type="submit"
                variant="primary"
              >
                {isSubmitting ? 'Updating password…' : 'Change password'}
              </Button>
            </form>

            <div className="mt-6 flex items-start gap-2.5 rounded-xl border border-slate-200 bg-white px-3.5 py-3 text-[13px] leading-5 text-slate-500">
              <LockKeyhole aria-hidden="true" className="mt-0.5 size-4 shrink-0 text-slate-400" />
              <span>For your security, the workspace remains locked until this step is complete.</span>
            </div>
          </section>
        </div>
      </main>
    </div>
  )
}
