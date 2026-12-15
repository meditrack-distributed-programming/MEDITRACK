import { useState } from 'react'
import { ApiError } from '../api'
import { Alert } from '../components'
import { useLanguage } from '../i18n'
import type { Session } from '../session'
import { facilityErrorMessage, updateFacility } from './api'
import { FacilityStatus } from './FacilityStatus'
import type { Facility } from './types'

/**
 * One facility of the catalog. The administrator also sees Edit and Activate or Deactivate; the
 * change of state asks for a confirmation first. A facility is never deleted.
 */
export function FacilityDetail({ session, facility, canChange, onEdit, onChanged, onClose, onExpired }: {
  session: Session
  facility: Facility
  /** True for the administrator: the only role that may change the catalog */
  canChange: boolean
  onEdit: () => void
  onChanged: (facility: Facility) => void
  onClose: () => void
  onExpired: () => void
}) {
  const { t } = useLanguage()
  const [confirming, setConfirming] = useState(false)
  const [problem, setProblem] = useState('')
  const [busy, setBusy] = useState(false)
  const action = facility.active ? 'Deactivate' : 'Activate'

  async function changeState() {
    setBusy(true)
    setProblem('')
    try {
      onChanged(await updateFacility(session.token, facility.id, { active: !facility.active }))
      setConfirming(false)
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) onExpired()
      setProblem(facilityErrorMessage(error))
    } finally {
      setBusy(false)
    }
  }

  return (
    <article className="detail-card" key={facility.id}>
      <div className="detail-actions">
        <button type="button" className="link mobile-back" onClick={onClose}>← {t('Back')}</button>
        <button type="button" className="icon-button desktop-close" aria-label={t('Close')} onClick={onClose}>✕</button>
      </div>
      <span className="detail-type">{t('Facility')}</span>
      <h2>{facility.name}</h2>
      <div className="detail-date">
        <FacilityStatus active={facility.active} /> · {facility.id}
      </div>

      {problem && <Alert kind="error">{t(problem)}</Alert>}

      <dl className="facts">
        <div><dt>{t('Network')}</dt><dd>{facility.networkId}</dd></div>
        <div><dt>{t('Care level')}</dt><dd>{t(facility.careLevel)}</dd></div>
        <div><dt>{t('Traumatology')}</dt><dd>{facility.traumatologyEnabled ? t('Yes') : t('No')}</dd></div>
      </dl>

      {canChange && !confirming && (
        <div className="action-row">
          <button type="button" className="btn btn-primary" onClick={onEdit}>{t('Edit')}</button>
          <button type="button" className="btn btn-secondary" onClick={() => setConfirming(true)}>{t(action)}</button>
        </div>
      )}
      {canChange && confirming && (
        <section className="inline-form" aria-labelledby="confirm-state-title">
          <h3 id="confirm-state-title">{t(`${action} {name}?`, { name: facility.name })}</h3>
          <p>
            {facility.active
              ? t('It leaves the list of active facilities and is no longer offered as a destination of new referrals. Old referrals keep showing its name.')
              : t('It returns to the list of active facilities and can be chosen again as a destination.')}
          </p>
          <div className="dialog-actions">
            <button type="button" className="btn btn-secondary" disabled={busy} onClick={() => setConfirming(false)}>{t('Cancel')}</button>
            <button type="button" className="btn btn-primary" disabled={busy} onClick={() => void changeState()}>
              {busy ? t('Saving...') : t(action)}
            </button>
          </div>
        </section>
      )}
    </article>
  )
}
