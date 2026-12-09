import { zodResolver } from '@hookform/resolvers/zod'
import { BadgeCheck, KeyRound, ShieldCheck, UserRound } from 'lucide-react'
import { useEffect } from 'react'
import { useForm } from 'react-hook-form'
import { useLocation } from 'react-router-dom'
import { z } from 'zod'
import { changePassword } from '../../api/auth'
import { useSession } from '../../app/session'
import { Avatar } from '../../components/ui/Avatar'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { PasswordInput, TextInput } from '../../components/ui/Form'
import { PageHeader } from '../../components/ui/PageHeader'
import { useToast } from '../../components/ui/Toast'
import { isSessionExpired, responseMessage } from '../../lib/errors'
import {
  fitsBcryptPasswordByteLimit,
  MIN_PASSWORD_LENGTH,
  PASSWORD_BCRYPT_BYTE_LIMIT_MESSAGE,
} from '../../utils/passwordPolicy'

const schema = z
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

type Values = z.infer<typeof schema>

export default function ProfileSettings() {
  const { signOut, user } = useSession()
  const { toast } = useToast()
  const location = useLocation()
  const {
    formState: { errors, isSubmitting },
    handleSubmit,
    register,
    reset,
    setError,
  } = useForm<Values>({ resolver: zodResolver(schema) })

  useEffect(() => {
    if (location.hash === '#password') {
      document.getElementById('password')?.scrollIntoView({ behavior: 'smooth', block: 'start' })
    }
  }, [location.hash])

  async function submit(values: Values) {
    try {
      await changePassword({
        currentPassword: values.currentPassword,
        newPassword: values.newPassword,
      })
      reset()
      toast({
        title: 'Password updated',
        description: 'Use your new password the next time you sign in.',
        tone: 'success',
      })
    } catch (error) {
      if (isSessionExpired(error)) {
        signOut()
        return
      }
      setError('currentPassword', {
        message: responseMessage(error, 'Password could not be changed. Try again.'),
      })
    }
  }

  const roleLabel = user.role === 'ADMIN' ? 'Administrator' : 'Employee'

  return (
    <div>
      <PageHeader
        description="Review your account details and update the password used to protect your workspace."
        eyebrow="Personal settings"
        title="Profile & security"
      />

      <div className="grid gap-5 xl:grid-cols-[minmax(0,0.9fr)_minmax(0,1.1fr)]">
        <div className="space-y-5">
          <Card>
            <CardBody className="flex flex-col gap-5 sm:flex-row sm:items-center">
              <Avatar className="size-16 text-lg" name={user.loginId} size="xl" />
              <div className="min-w-0">
                <p className="text-[11px] font-semibold uppercase tracking-[0.12em] text-brand-600">
                  {roleLabel} account
                </p>
                <h2 className="mt-1 truncate text-xl font-semibold tracking-tight text-ink">
                  {user.loginId}
                </h2>
                <p className="mt-1 flex items-center gap-1.5 text-sm text-muted">
                  <BadgeCheck aria-hidden="true" className="size-4 text-emerald-500" />
                  Active workspace session
                </p>
              </div>
            </CardBody>
          </Card>

          <Card>
            <CardHeader
              description="Details come directly from your authenticated session."
              icon={UserRound}
              title="Account"
            />
            <CardBody className="space-y-3">
              <TextInput
                disabled
                id="profile-login-id"
                label="Login ID"
                readOnly
                value={user.loginId}
              />
              <TextInput
                disabled
                id="profile-role"
                label="Workspace role"
                readOnly
                value={roleLabel}
              />
            </CardBody>
          </Card>

          <Card>
            <CardHeader
              description="How this workspace protects your account."
              icon={ShieldCheck}
              title="Security"
            />
            <CardBody>
              <ul className="space-y-3 text-[13px] leading-5 text-slate-600">
                {[
                  'Sessions are held in secure, HttpOnly cookies.',
                  'Every change is checked against your role on the server.',
                  'Business actions are recorded in the audit history.',
                  'Passwords are stored as one-way BCrypt hashes.',
                ].map((item) => (
                  <li className="flex items-start gap-2.5" key={item}>
                    <BadgeCheck aria-hidden="true" className="mt-0.5 size-4 shrink-0 text-emerald-500" />
                    {item}
                  </li>
                ))}
              </ul>
            </CardBody>
          </Card>
        </div>

        <Card className="h-fit scroll-mt-24" id="password">
          <CardHeader
            description="Choose a strong password you do not use anywhere else."
            icon={KeyRound}
            title="Change password"
          />
          <CardBody>
            <form className="space-y-4" noValidate onSubmit={handleSubmit(submit)}>
              <PasswordInput
                autoComplete="current-password"
                error={errors.currentPassword?.message}
                id="profile-current-password"
                label="Current password"
                required
                {...register('currentPassword')}
              />
              <PasswordInput
                autoComplete="new-password"
                error={errors.newPassword?.message}
                hint={`At least ${MIN_PASSWORD_LENGTH} characters, 72 UTF-8 bytes maximum.`}
                id="profile-new-password"
                label="New password"
                required
                {...register('newPassword')}
              />
              <PasswordInput
                autoComplete="new-password"
                error={errors.confirmPassword?.message}
                id="profile-confirm-password"
                label="Confirm new password"
                required
                {...register('confirmPassword')}
              />
              <div className="flex flex-wrap items-center gap-3 pt-1">
                <Button isLoading={isSubmitting} type="submit" variant="primary">
                  {isSubmitting ? 'Updating password…' : 'Update password'}
                </Button>
                <p className="text-xs text-muted">You stay signed in after this change.</p>
              </div>
            </form>
          </CardBody>
        </Card>
      </div>
    </div>
  )
}
