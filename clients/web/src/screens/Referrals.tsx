import { useCallback, useEffect, useMemo, useState } from 'react'
import { useLanguage } from '../i18n'
import { listFacilities } from '../referrals/api'
import { NewReferral } from '../referrals/NewReferral'
import { referralRole } from '../referrals/permissions'
import { ReferralDetail } from '../referrals/ReferralDetail'
import { ReferralList } from '../referrals/ReferralList'
import type { Facility, ReferralDetail as ReferralDetailData } from '../referrals/types'
import { facilityNamer } from '../referrals/helpers'
import type { Session } from '../session'
import { Shell, type View } from '../Shell'

// A referral just created or changed brings its own state: the read side may need a moment to show it
type Selection = { kind: 'none' } | { kind: 'detail'; id: string; initial?: ReferralDetailData } | { kind: 'new' }

const READ_MODEL_DELAY_MS = 1_500

/** The referrals of the person: the list with its search on one side, the detail or the form on the other. */
export function Referrals({ session, onNavigate, onSignOut, onExpired }: {
  session: Session
  onNavigate: (view: View) => void
  onSignOut: () => void
  onExpired: () => void
}) {
  const { t } = useLanguage()
  const role = referralRole(session.roles)
  const [selection, setSelection] = useState<Selection>({ kind: 'none' })
  const [refreshKey, setRefreshKey] = useState(0)
  const [facilities, setFacilities] = useState<Facility[]>([])
  const [catalogFailed, setCatalogFailed] = useState(false)

  // The names come from MS-02: the active facilities and the deactivated ones, because an old
  // referral may point to a facility that is no longer active
  useEffect(() => {
    let current = true
    Promise.all([listFacilities(session.token, true), listFacilities(session.token, false)])
      .then(([active, inactive]) => {
        if (current) setFacilities([...active, ...inactive])
      })
      .catch(() => {
        // Without the catalog the screens show ids and the form cannot offer destinations
        if (current) setCatalogFailed(true)
      })
    return () => {
      current = false
    }
  }, [session.token])

  const facilityName = useMemo(() => facilityNamer(facilities), [facilities])
  // The list is read from the read model (CQRS), which catches up with a command a moment later
  const changed = useCallback(() => {
    setTimeout(() => setRefreshKey((key) => key + 1), READ_MODEL_DELAY_MS)
  }, [])

  // Escape closes the open referral or the form, unless the shell used the key first
  useEffect(() => {
    const close = (event: KeyboardEvent) => {
      if (event.key === 'Escape' && !event.defaultPrevented) setSelection({ kind: 'none' })
    }
    window.addEventListener('keydown', close)
    return () => window.removeEventListener('keydown', close)
  }, [])

  if (!role) return null
  const selectedId = selection.kind === 'detail' ? selection.id : null
  const close = () => setSelection({ kind: 'none' })

  return (
    <Shell session={session} view="referrals" onNavigate={onNavigate} onSignOut={onSignOut}>
      <main className={`inbox-layout${selection.kind !== 'none' ? ' has-selection' : ''}`}>
        <ReferralList
          session={session}
          role={role}
          facilityName={facilityName}
          selectedId={selectedId}
          refreshKey={refreshKey}
          onSelect={(id) => setSelection({ kind: 'detail', id })}
          onNew={() => setSelection({ kind: 'new' })}
          onExpired={onExpired}
        />
        <section className="inbox-detail" aria-live="polite">
          {selection.kind === 'detail' && (
            <ReferralDetail
              session={session}
              role={role}
              id={selection.id}
              initial={selection.initial}
              facilities={facilities}
              facilityName={facilityName}
              onChanged={changed}
              onClose={close}
              onExpired={onExpired}
            />
          )}
          {selection.kind === 'new' && (
            <NewReferral
              session={session}
              facilities={facilities}
              catalogFailed={catalogFailed}
              onCreated={(created) => {
                changed()
                setSelection({ kind: 'detail', id: created.id, initial: created })
              }}
              onClose={close}
              onExpired={onExpired}
            />
          )}
          {selection.kind === 'none' && (
            <div className="empty-state detail-placeholder">
              <div className="icon" aria-hidden="true">⇄</div>
              <strong>{t('Select a referral')}</strong>
              <p>{t('Choose a referral from the list to see its details and its timeline.')}</p>
            </div>
          )}
        </section>
      </main>
    </Shell>
  )
}
