import { useEffect, useState } from 'react'
import { FacilityDetail } from '../facilities/FacilityDetail'
import { FacilityList } from '../facilities/FacilityList'
import type { Facility } from '../facilities/types'
import { useLanguage } from '../i18n'
import type { Session } from '../session'
import { Shell, type View } from '../Shell'

/** The catalog of healthcare facilities: the list with its search on one side, the facility on the other. */
export function Facilities({ session, onNavigate, onSignOut, onExpired }: {
  session: Session
  onNavigate: (view: View) => void
  onSignOut: () => void
  onExpired: () => void
}) {
  const { t } = useLanguage()
  const [selected, setSelected] = useState<Facility | null>(null)

  // Escape closes the open facility, unless the shell used the key first
  useEffect(() => {
    const close = (event: KeyboardEvent) => {
      if (event.key === 'Escape' && !event.defaultPrevented) setSelected(null)
    }
    window.addEventListener('keydown', close)
    return () => window.removeEventListener('keydown', close)
  }, [])

  return (
    <Shell session={session} view="facilities" onNavigate={onNavigate} onSignOut={onSignOut}>
      <main className={`inbox-layout${selected ? ' has-selection' : ''}`}>
        <FacilityList session={session} selectedId={selected?.id ?? null} onSelect={setSelected} onExpired={onExpired} />
        <section className="inbox-detail" aria-live="polite">
          {selected ? (
            <FacilityDetail facility={selected} onClose={() => setSelected(null)} />
          ) : (
            <div className="empty-state detail-placeholder">
              <div className="icon" aria-hidden="true">⌂</div>
              <strong>{t('Select a facility')}</strong>
              <p>{t('Choose a facility from the list to see its details.')}</p>
            </div>
          )}
        </section>
      </main>
    </Shell>
  )
}
