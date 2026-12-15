import { useEffect, useState } from 'react'
import { FacilityDetail } from '../facilities/FacilityDetail'
import { FacilityForm } from '../facilities/FacilityForm'
import { FacilityList } from '../facilities/FacilityList'
import { canChangeFacilities } from '../facilities/permissions'
import type { Facility } from '../facilities/types'
import { useLanguage } from '../i18n'
import type { Session } from '../session'
import { Shell, type View } from '../Shell'

type Selection =
  | { kind: 'none' }
  | { kind: 'detail'; facility: Facility }
  | { kind: 'edit'; facility: Facility }
  | { kind: 'new' }

/**
 * The catalog of healthcare facilities: the list with its search on one side, the facility or the
 * administrator's form on the other.
 */
export function Facilities({ session, onNavigate, onSignOut, onExpired }: {
  session: Session
  onNavigate: (view: View) => void
  onSignOut: () => void
  onExpired: () => void
}) {
  const { t } = useLanguage()
  const admin = canChangeFacilities(session.roles)
  const [selection, setSelection] = useState<Selection>({ kind: 'none' })
  const [refreshKey, setRefreshKey] = useState(0)

  // Escape closes the open facility or the form, unless the shell used the key first
  useEffect(() => {
    const close = (event: KeyboardEvent) => {
      if (event.key === 'Escape' && !event.defaultPrevented) setSelection({ kind: 'none' })
    }
    window.addEventListener('keydown', close)
    return () => window.removeEventListener('keydown', close)
  }, [])

  // MS-02 answers with the facility as it is now: show it and read the list again
  const saved = (facility: Facility) => {
    setRefreshKey((key) => key + 1)
    setSelection({ kind: 'detail', facility })
  }
  const close = () => setSelection({ kind: 'none' })
  const selectedId = selection.kind === 'detail' || selection.kind === 'edit' ? selection.facility.id : null

  return (
    <Shell session={session} view="facilities" onNavigate={onNavigate} onSignOut={onSignOut}>
      <main className={`inbox-layout${selection.kind !== 'none' ? ' has-selection' : ''}`}>
        <FacilityList
          session={session}
          selectedId={selectedId}
          refreshKey={refreshKey}
          onSelect={(facility) => setSelection({ kind: 'detail', facility })}
          onNew={admin ? () => setSelection({ kind: 'new' }) : undefined}
          onExpired={onExpired}
        />
        <section className="inbox-detail" aria-live="polite">
          {selection.kind === 'detail' && (
            <FacilityDetail
              session={session}
              facility={selection.facility}
              canChange={admin}
              onEdit={() => setSelection({ kind: 'edit', facility: selection.facility })}
              onChanged={saved}
              onClose={close}
              onExpired={onExpired}
            />
          )}
          {selection.kind === 'edit' && (
            <FacilityForm
              key={selection.facility.id}
              session={session}
              facility={selection.facility}
              onSaved={saved}
              onClose={() => setSelection({ kind: 'detail', facility: selection.facility })}
              onExpired={onExpired}
            />
          )}
          {selection.kind === 'new' && <FacilityForm session={session} onSaved={saved} onClose={close} onExpired={onExpired} />}
          {selection.kind === 'none' && (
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
