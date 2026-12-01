import { Brand, LanguageSwitch } from '../components'
import { useLanguage } from '../i18n'

export function CheckEmail({ email, onSignIn }: { email: string; onSignIn: () => void }) {
  const { t } = useLanguage()
  return (
    <div className="center-state">
      <div className="state-card">
        <div className="card-top"><Brand /><LanguageSwitch /></div>
        <div className="illustration" aria-hidden="true">✉</div>
        <h1>{t('Check your email')}</h1>
        <p>{t('We sent a verification link to {email}. It works once and expires in 24 hours.', { email })}</p>
        <button className="btn btn-primary full" onClick={onSignIn}>{t('Go to sign in')}</button>
      </div>
    </div>
  )
}
