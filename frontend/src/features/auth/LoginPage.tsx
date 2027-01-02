import { zodResolver } from '@hookform/resolvers/zod'
import {
  ArrowRight,
  BadgeCheck,
  Clock3,
  KeyRound,
  LockKeyhole,
  ShieldCheck,
  Sparkles,
  Users,
} from 'lucide-react'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import { Button } from '../../components/ui/Button'
import { PasswordInput, TextInput } from '../../components/ui/Form'

const loginSchema = z.object({
  loginId: z.string().trim().min(1, 'Enter your login ID.'),
  password: z.string().min(1, 'Enter your password.'),
})

export type LoginValues = z.infer<typeof loginSchema>

const features = [
  {
    icon: Clock3,
    title: 'Attendance on your terms',
    description: 'Your workday begins only when you explicitly clock in.',
  },
  {
    icon: ShieldCheck,
    title: 'Secure by design',
    description: 'Server-side sessions protect every action you take.',
  },
  {
    icon: Users,
    title: 'One source of truth',
    description: 'Live team presence, leave, tasks and hours in one place.',
  },
]

export function LoginPage({
  errorMessage,
  isSubmitting,
  notice,
  onSubmit,
}: {
  errorMessage: string | null
  isSubmitting: boolean
  notice: string | null
  onSubmit: (values: LoginValues) => Promise<void>
}) {
  const {
    formState: { errors },
    handleSubmit,
    register,
  } = useForm<LoginValues>({ resolver: zodResolver(loginSchema) })

  return (
    <div className="grid min-h-screen bg-background lg:grid-cols-[1.08fr_1fr]">
      <aside className="relative hidden flex-col justify-between overflow-hidden bg-navy px-12 py-10 text-white lg:flex xl:px-16">
        <div aria-hidden="true" className="absolute inset-0 bg-grid-light opacity-70" />
        <div
          aria-hidden="true"
          className="absolute -left-32 top-24 size-[28rem] rounded-full bg-brand-600/25 blur-3xl"
        />
        <div
          aria-hidden="true"
          className="absolute -bottom-40 right-0 size-[32rem] rounded-full bg-sky-500/10 blur-3xl"
        />

        <div className="relative">
          <div className="flex items-center gap-3">
            <span className="relative inline-flex size-10 items-center justify-center rounded-xl bg-white text-lg font-black tracking-tight text-navy shadow-sm">
              L
              <span
                aria-hidden="true"
                className="absolute bottom-1.5 right-1.5 size-1 rounded-full bg-brand-500"
              />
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
        </div>

        <div className="relative max-w-xl">
          <div className="inline-flex items-center gap-2 rounded-full border border-white/15 bg-white/[0.06] px-3 py-1.5 text-[11px] font-semibold uppercase tracking-[0.12em] text-brand-200">
            <Sparkles aria-hidden="true" className="size-3.5" />
            Secure employee workspace
          </div>
          <h1 className="mt-6 text-[44px] font-semibold leading-[1.05] tracking-[-0.035em] xl:text-[52px]">
            Focus on your work.
            <span className="mt-2 block text-brand-300">We&rsquo;ll keep the day clear.</span>
          </h1>
          <p className="mt-5 max-w-lg text-[15px] leading-7 text-slate-300">
            One calm place for attendance, schedules, leave and the work that matters. Built
            for the Likers team.
          </p>

          <ul className="mt-10 space-y-5">
            {features.map(({ description, icon: Icon, title }) => (
              <li className="flex items-start gap-3.5" key={title}>
                <span className="mt-0.5 inline-flex size-9 shrink-0 items-center justify-center rounded-lg border border-white/10 bg-white/[0.06] text-brand-200">
                  <Icon aria-hidden="true" className="size-[18px]" />
                </span>
                <div>
                  <p className="text-sm font-semibold text-white">{title}</p>
                  <p className="mt-0.5 text-[13px] leading-5 text-slate-400">{description}</p>
                </div>
              </li>
            ))}
          </ul>
        </div>

        <div className="relative flex items-center justify-between gap-4 border-t border-white/10 pt-6 text-xs text-slate-400">
          <p>© {new Date().getFullYear()} Likers Software Solutions</p>
          <span className="inline-flex items-center gap-1.5">
            <BadgeCheck aria-hidden="true" className="size-3.5 text-brand-300" />
            Your attendance starts automatically when you log in
          </span>
        </div>
      </aside>

      <main className="flex min-h-screen flex-col px-5 py-8 sm:px-8 lg:px-12">
        <div className="flex items-center justify-between lg:hidden">
          <div className="flex items-center gap-2.5">
            <span className="inline-flex size-9 items-center justify-center rounded-xl bg-navy text-base font-black text-white">
              L
            </span>
            <div>
              <p className="text-sm font-semibold leading-tight text-ink">
                Likers <span className="text-brand-600">AMS</span>
              </p>
              <p className="text-[10px] font-medium uppercase tracking-[0.14em] text-slate-400">
                Attendance suite
              </p>
            </div>
          </div>
          <span className="inline-flex items-center gap-1.5 rounded-full bg-emerald-50 px-2.5 py-1 text-[10px] font-semibold text-emerald-700">
            <span aria-hidden="true" className="size-1.5 rounded-full bg-emerald-500" />
            Secure
          </span>
        </div>

        <div className="flex flex-1 items-center justify-center py-10">
          <section aria-labelledby="login-heading" className="w-full max-w-[26rem] animate-slide-up">
            <div className="mb-6 flex size-12 items-center justify-center rounded-2xl border border-brand-100 bg-brand-50 text-brand-600 shadow-sm">
              <LockKeyhole aria-hidden="true" className="size-[22px]" />
            </div>
            <p className="text-[11px] font-semibold uppercase tracking-[0.16em] text-brand-600">
              Welcome back
            </p>
            <h2
              className="mt-1.5 text-[30px] font-semibold leading-tight tracking-[-0.03em] text-ink"
              id="login-heading"
            >
              Sign in to Likers AMS
            </h2>
            <p className="mt-2.5 text-sm leading-6 text-muted">
              Use your assigned login ID and password to continue to your workspace.
            </p>

            {notice && (
              <p
                className="mt-5 flex items-start gap-2 rounded-lg border border-emerald-200 bg-emerald-50 px-3.5 py-2.5 text-sm text-emerald-800"
                role="status"
              >
                <BadgeCheck aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
                {notice}
              </p>
            )}
            {errorMessage && (
              <p
                className="mt-5 rounded-lg border border-red-200 bg-red-50 px-3.5 py-2.5 text-sm leading-6 text-red-800"
                role="alert"
              >
                {errorMessage}
              </p>
            )}

            <form className="mt-6 space-y-4" noValidate onSubmit={handleSubmit(onSubmit)}>
              <TextInput
                autoComplete="username"
                autoFocus
                error={errors.loginId?.message}
                id="login-id"
                label="Login ID"
                placeholder="Enter your login ID"
                required
                {...register('loginId')}
              />
              <PasswordInput
                autoComplete="current-password"
                error={errors.password?.message}
                id="login-password"
                label="Password"
                placeholder="Enter your password"
                required
                {...register('password')}
              />
              <Button
                className="w-full"
                isLoading={isSubmitting}
                size="lg"
                type="submit"
                variant="primary"
              >
                {isSubmitting ? 'Signing in…' : 'Sign in'}
                {!isSubmitting && <ArrowRight aria-hidden="true" className="size-4" />}
              </Button>
            </form>

            <div className="mt-6 flex items-center gap-2.5 rounded-xl border border-slate-200 bg-white px-3.5 py-3 text-[13px] text-slate-500">
              <Clock3 aria-hidden="true" className="size-4 shrink-0 text-brand-600" />
              <span>Your attendance starts automatically when you log in</span>
            </div>

            <p className="mt-6 text-center text-[11px] font-medium uppercase tracking-[0.12em] text-slate-400">
              Protected access for authorized Likers team members
            </p>
          </section>
        </div>

        <p className="flex items-center justify-center gap-1.5 text-xs text-slate-400 lg:hidden">
          <KeyRound aria-hidden="true" className="size-3.5" />
          Your session is protected with secure cookies.
        </p>
      </main>
    </div>
  )
}
