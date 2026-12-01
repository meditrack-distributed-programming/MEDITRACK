import { Brand, LanguageSwitch } from '../components'
import { useLanguage } from '../i18n'

export function Home({ onSignIn, onRegister }: { onSignIn: () => void; onRegister: () => void }) {
  const { t } = useLanguage()
  const features = [
    ['✓', 'Secure sign-in', 'Your account is checked against the hospital directory.'],
    ['✉', 'Verified patient accounts', 'Patients confirm their email before they can sign in.'],
    ['☰', 'Notification inbox', 'Your notices in one place, newest first.'],
  ]
  return (
    <div className="home">
      <nav className="home-nav">
        <Brand />
        <LanguageSwitch />
      </nav>
      <main>
        <section className="hero">
          <h1>{t('Track medical referrals with confidence')}</h1>
          <p>{t('Administrative follow-up of traumatology referrals.')}</p>
          <div className="hero-actions">
            <button className="btn btn-primary" onClick={onSignIn}>{t('Sign in')}</button>
            <button className="btn btn-secondary" onClick={onRegister}>{t('Create patient account')}</button>
          </div>
        </section>
        <section className="features">
          {features.map(([icon, title, text]) => (
            <article className="feature" key={title}>
              <div className="feature-icon" aria-hidden="true">{icon}</div>
              <div>
                <h2>{t(title)}</h2>
                <p>{t(text)}</p>
              </div>
            </article>
          ))}
        </section>
      </main>
      <footer className="home-footer">{t('Academic project - synthetic data only')}</footer>
    </div>
  )
}
