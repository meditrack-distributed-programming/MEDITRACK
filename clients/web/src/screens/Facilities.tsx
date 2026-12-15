import { useLanguage } from '../i18n'
import type { Session } from '../session'
import { Shell, type View } from '../Shell'

/** The catalog of healthcare facilities. The list and the administrator forms arrive in the next tasks. */
export function Facilities({ session, onNavigate, onSignOut }: {
  session: Session
  onNavigate: (view: View) => void
  onSignOut: () => void
}) {
  const { t } = useLanguage()
  return (
    <Shell session={session} view="facilities" onNavigate={onNavigate} onSignOut={onSignOut}>
      <main className="inbox-detail">
        <div className="empty-state">
          <div className="icon" aria-hidden="true">⌂</div>
          <h1>{t('Facilities')}</h1>
          <p>{t('Healthcare facilities of the network.')}</p>
        </div>
      </main>
    </Shell>
  )
}
