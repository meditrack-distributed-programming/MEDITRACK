import { useState, type FormEvent } from 'react'
import { ApiError, signIn } from '../api'
import { Alert, Field } from '../components'
import { useLanguage } from '../i18n'
import { createSession, type Session } from '../session'
import { AuthLayout } from './AuthLayout'

type Failure = 'invalid' | 'unavailable' | 'offline' | null

export function SignIn({ expired, onSignedIn, onRegister, onHome }: {
  expired: boolean
  onSignedIn: (session: Session) => void
  onRegister: () => void
  onHome: () => void
}) {
  const { t } = useLanguage()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [missing, setMissing] = useState({ username: false, password: false })
  const [failure, setFailure] = useState<Failure>(null)
  const [busy, setBusy] = useState(false)

  async function submit(event: FormEvent) {
    event.preventDefault()
    const name = username.trim()
    const empty = { username: !name, password: !password }
    setMissing(empty)
    setFailure(null)
    if (empty.username || empty.password) return
    setBusy(true)
    try {
      const { token, expiresIn } = await signIn(name, password)
      onSignedIn(createSession(token, name.toLowerCase(), expiresIn))
    } catch (error) {
      const status = error instanceof ApiError ? error.status : 0
      // Every refusal looks the same, as in the API: no hint of which value was wrong
      setFailure(status === 0 ? 'offline' : status >= 500 ? 'unavailable' : 'invalid')
      setPassword('')
      setBusy(false)
    }
  }

  const required = t('This field is required')
  return (
    <AuthLayout title={t('Sign in')} intro={t('Welcome back. Enter your credentials.')} onHome={onHome}>
      {expired && !failure && <Alert kind="info">{t('Your session expired. Sign in again.')}</Alert>}
      {failure === 'invalid' && <Alert kind="error">{t('Invalid credentials')}</Alert>}
      {failure === 'unavailable' && (
        <Alert kind="error">{t('The service is temporarily unavailable. Please try again in a few minutes.')}</Alert>
      )}
      {failure === 'offline' && (
        <Alert kind="error">{t("We can't reach MediTrack. Check your connection and try again.")}</Alert>
      )}
      <form onSubmit={submit} noValidate>
        <Field
          label={t('Username')}
          autoComplete="username"
          value={username}
          onChange={(e) => setUsername(e.target.value)}
          error={missing.username ? required : undefined}
          disabled={busy}
        />
        <Field
          label={t('Password')}
          type="password"
          autoComplete="current-password"
          revealable
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          error={missing.password ? required : undefined}
          disabled={busy}
        />
        <button className="btn btn-primary full" type="submit" disabled={busy}>
          {busy ? t('Signing in...') : t('Sign in')}
        </button>
      </form>
      <div className="form-links">
        <button type="button" className="link" onClick={onRegister}>{t('New patient? Create an account')}</button>
        <p>{t('If you just registered, open the link in your email first.')}</p>
      </div>
    </AuthLayout>
  )
}
