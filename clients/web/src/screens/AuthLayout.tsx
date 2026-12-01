import type { ReactNode } from 'react'
import { Brand, LanguageSwitch } from '../components'
import { useLanguage } from '../i18n'

/** Brand panel and centered card shared by the sign-in and registration screens. */
export function AuthLayout({ title, intro, children, onHome }: {
  title: string
  intro: string
  children: ReactNode
  onHome: () => void
}) {
  const { t } = useLanguage()
  return (
    <div className="auth-layout">
      <aside className="brand-panel">
        <Brand />
        <h2>{t('Track medical referrals with confidence')}</h2>
        <p>{t('Administrative follow-up of traumatology referrals.')}</p>
        <div className="panel-foot">{t('Academic project - synthetic data only')}</div>
      </aside>
      <main className="form-panel">
        <div className="form-card">
          <div className="card-top">
            <button type="button" className="brand-button" onClick={onHome}><Brand /></button>
            <LanguageSwitch />
          </div>
          <h1>{title}</h1>
          <p className="form-intro">{intro}</p>
          {children}
        </div>
      </main>
    </div>
  )
}
