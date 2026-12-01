import { useState, type FormEvent } from 'react'
import { ApiError, registerPatient } from '../api'
import { Alert, Field } from '../components'
import { useLanguage } from '../i18n'
import { EMAIL, NAME, passwordChecks, USERNAME } from '../validation'
import { AuthLayout } from './AuthLayout'

type Errors = Partial<Record<'givenName' | 'familyName' | 'username' | 'email' | 'password' | 'confirm', string>>
type Failure = 'unavailable' | 'offline' | null

export function Register({ onRegistered, onSignIn, onHome }: {
  onRegistered: (email: string) => void
  onSignIn: () => void
  onHome: () => void
}) {
  const { t } = useLanguage()
  const [form, setForm] = useState({ givenName: '', familyName: '', username: '', email: '', password: '', confirm: '' })
  const [errors, setErrors] = useState<Errors>({})
  const [failure, setFailure] = useState<Failure>(null)
  const [busy, setBusy] = useState(false)

  const username = form.username.trim().toLowerCase()
  const checks = passwordChecks(form.password, username)
  const set = (name: keyof typeof form) => (e: { target: { value: string } }) =>
    setForm({ ...form, [name]: e.target.value })

  function validate(): Errors {
    const required = t('This field is required')
    const found: Errors = {}
    for (const field of ['givenName', 'familyName'] as const) {
      const value = form[field].trim()
      if (!value) found[field] = required
      else if (!NAME.test(value)) found[field] = t('Use letters, spaces, apostrophes or hyphens only')
    }
    if (!username) found.username = required
    else if (!USERNAME.test(username)) found.username = t('The username does not have the required format')
    if (!form.email.trim()) found.email = required
    else if (form.email.length > 254 || !EMAIL.test(form.email.trim())) found.email = t('Enter a valid email address')
    if (!form.password) found.password = required
    else if (!checks.length || !checks.variety || !checks.noUsername)
      found.password = t('The password does not meet the password policy')
    if (!form.confirm) found.confirm = required
    else if (form.confirm !== form.password) found.confirm = t('Passwords do not match')
    return found
  }

  async function submit(event: FormEvent) {
    event.preventDefault()
    const found = validate()
    setErrors(found)
    setFailure(null)
    if (Object.keys(found).length) return
    setBusy(true)
    try {
      await registerPatient({
        username,
        password: form.password,
        email: form.email.trim(),
        givenName: form.givenName.trim().replace(/\s+/g, ' '),
        familyName: form.familyName.trim().replace(/\s+/g, ' '),
      })
      onRegistered(form.email.trim())
    } catch (error) {
      const { status, detail } = error instanceof ApiError ? error : new ApiError(0)
      if (status === 409) setErrors({ username: t('Username not available') })
      else if (status === 400 && detail.startsWith('username'))
        setErrors({ username: t('The username does not have the required format') })
      else if (status === 400 && detail.startsWith('email')) setErrors({ email: t('Enter a valid email address') })
      else if (status === 400 && detail.startsWith('given name'))
        setErrors({ givenName: t('Use letters, spaces, apostrophes or hyphens only') })
      else if (status === 400 && detail.startsWith('surname'))
        setErrors({ familyName: t('Use letters, spaces, apostrophes or hyphens only') })
      else if (status === 400) setErrors({ password: t('The password does not meet the password policy') })
      else setFailure(status === 0 ? 'offline' : 'unavailable')
      setBusy(false)
    }
  }

  const check = (passed: boolean, text: string) => (
    <li className={passed ? 'pass' : ''}>
      <span className="visually-hidden">{passed ? '✓ ' : '✗ '}</span>
      {t(text)}
    </li>
  )

  return (
    <AuthLayout
      title={t('Create patient account')}
      intro={t('Register as a patient to access MediTrack.')}
      onHome={onHome}
    >
      {failure === 'unavailable' && (
        <Alert kind="error">{t('The service is temporarily unavailable. Please try again in a few minutes.')}</Alert>
      )}
      {failure === 'offline' && (
        <Alert kind="error">{t("We can't reach MediTrack. Check your connection and try again.")}</Alert>
      )}
      <form onSubmit={submit} noValidate>
        <div className="field-row">
          <Field
            label={t('Given name')}
            autoComplete="given-name"
            value={form.givenName}
            onChange={set('givenName')}
            error={errors.givenName}
            disabled={busy}
          />
          <Field
            label={t('Surname')}
            autoComplete="family-name"
            value={form.familyName}
            onChange={set('familyName')}
            error={errors.familyName}
            disabled={busy}
          />
        </div>
        <Field
          label={t('Username')}
          autoComplete="username"
          value={form.username}
          onChange={set('username')}
          helper={t("3 to 20 characters: letters, digits, '.', '_' or '-', starting with a letter. Saved in lowercase.")}
          error={errors.username}
          disabled={busy}
        />
        <Field
          label={t('Email')}
          type="email"
          autoComplete="email"
          value={form.email}
          onChange={set('email')}
          error={errors.email}
          disabled={busy}
        />
        <Field
          label={t('Password')}
          type="password"
          autoComplete="new-password"
          revealable
          value={form.password}
          onChange={set('password')}
          error={errors.password}
          disabled={busy}
        />
        <div className="checklist" aria-live="polite">
          <strong>{t('Password requirements')}</strong>
          <ul>
            {check(checks.length, '8 to 128 characters')}
            {check(checks.variety, 'At least three of: uppercase, lowercase, number, symbol')}
            {check(checks.noUsername, 'Does not contain your username')}
          </ul>
        </div>
        <Field
          label={t('Confirm password')}
          type="password"
          autoComplete="new-password"
          value={form.confirm}
          onChange={set('confirm')}
          error={errors.confirm}
          disabled={busy}
        />
        <button className="btn btn-primary full" type="submit" disabled={busy}>
          {busy ? t('Creating account...') : t('Create account')}
        </button>
      </form>
      <div className="form-links">
        <button type="button" className="link" onClick={onSignIn}>{t('Already have an account? Sign in')}</button>
      </div>
    </AuthLayout>
  )
}
