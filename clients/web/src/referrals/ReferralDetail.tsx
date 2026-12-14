import { useEffect, useEffectEvent, useState, type FormEvent } from 'react'
import { ApiError } from '../api'
import { Alert, Field, SelectField, TextAreaField } from '../components'
import { useLanguage } from '../i18n'
import type { Session } from '../session'
import { changeReferral, errorMessage, getReferral, resubmitReferral, returnReferral } from './api'
import { validateAuthorizationCode, validateSummary } from './validation'
import { actionsFor, type ReferralAction } from './permissions'
import type { Facility, ReferralDetail as Detail, ReferralRole } from './types'
import { StatusBadge } from './StatusBadge'
import { destinationsFor, useDateFormat } from './helpers'

type Load = 'loading' | 'ready' | 'error' | 'offline' | 'missing'
type Form = null | 'return' | 'resubmit'

const actionLabels: Record<ReferralAction, string> = {
  receive: 'Confirm receipt',
  accept: 'Accept',
  return: 'Return for correction',
  resubmit: 'Correct and resubmit',
  close: 'Close referral',
}

export function ReferralDetail({ session, role, id, initial, facilities, facilityName, onChanged, onClose, onExpired }: {
  session: Session
  role: ReferralRole
  id: string
  /** The state the screen already has (just created): shown without reading it again */
  initial?: Detail
  facilities: Facility[]
  facilityName: (id: string) => string
  /** The referral changed: the list must be read again */
  onChanged: () => void
  onClose: () => void
  onExpired: () => void
}) {
  const { t } = useLanguage()
  const formatDate = useDateFormat()
  const [referral, setReferral] = useState<Detail | null>(null)
  const [load, setLoad] = useState<Load>('loading')
  const [busy, setBusy] = useState(false)
  const [problem, setProblem] = useState('')
  const [form, setForm] = useState<Form>(null)

  // The token is renewed every few minutes; that must not reload the referral or close a form the
  // person is filling, so the effect reads the current token without depending on it
  const read = useEffectEvent(() => getReferral(session.token, id))

  useEffect(() => {
    let current = true
    if (initial && initial.id === id) {
      // oxlint-disable-next-line react-hooks/set-state-in-effect
      setReferral(initial)
      setLoad('ready')
      setForm(null)
      setProblem('')
      return
    }
    // A new referral was chosen: show the loading state until it arrives
    // oxlint-disable-next-line react-hooks/set-state-in-effect
    setLoad('loading')
    setForm(null)
    setProblem('')
    read()
      .then((detail) => {
        if (!current) return
        setReferral(detail)
        setLoad('ready')
      })
      .catch((error) => {
        if (!current) return
        const status = error instanceof ApiError ? error.status : 0
        if (status === 401) onExpired()
        setLoad(status === 0 ? 'offline' : status === 404 ? 'missing' : 'error')
      })
    return () => {
      current = false
    }
  }, [id, initial, onExpired])

  /** Runs a command; the answer is the complete new state, so the screen needs no second read. */
  async function run(command: () => Promise<Detail>) {
    setBusy(true)
    setProblem('')
    try {
      setReferral(await command())
      setForm(null)
      onChanged()
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) onExpired()
      setProblem(errorMessage(error))
    } finally {
      setBusy(false)
    }
  }

  const back = (
    <div className="detail-actions">
      <button type="button" className="link mobile-back" onClick={onClose}>← {t('Back')}</button>
      <button type="button" className="icon-button desktop-close" aria-label={t('Close')} onClick={onClose}>✕</button>
    </div>
  )

  if (load !== 'ready' || !referral) {
    return (
      <article className="detail-card" aria-busy={load === 'loading'}>
        {back}
        {load === 'loading' && <p>{t('Loading...')}</p>}
        {load === 'missing' && <Alert kind="error">{t('The referral was not found.')}</Alert>}
        {load === 'offline' && <Alert kind="error">{t("We can't reach MediTrack. Check your connection and try again.")}</Alert>}
        {load === 'error' && <Alert kind="error">{t('We could not load the referral.')}</Alert>}
      </article>
    )
  }

  const actions = actionsFor(role, referral, session)
  const shortId = referral.id.slice(0, 8)

  function start(action: ReferralAction) {
    if (action === 'return' || action === 'resubmit') {
      setForm(action)
      setProblem('')
    } else if (action === 'close') {
      void run(() => changeReferral(session.token, referral!.id, 'close'))
    } else {
      void run(() => changeReferral(session.token, referral!.id, action))
    }
  }

  return (
    <article className="detail-card" key={referral.id}>
      {back}
      <span className="detail-type">{t('Referral')} · {t(referral.referralType)}</span>
      <h2>{facilityName(referral.originFacilityId)} → {facilityName(referral.destinationFacilityId)}</h2>
      <div className="detail-date">
        <StatusBadge status={referral.status} /> · {t('Version {version}', { version: String(referral.version) })} · #{shortId}
      </div>

      {problem && <Alert kind="error">{t(problem)}</Alert>}

      <dl className="facts">
        <div><dt>{t('Patient')}</dt><dd>{referral.patientId}</dd></div>
        <div><dt>{t('Origin')}</dt><dd>{facilityName(referral.originFacilityId)}</dd></div>
        <div><dt>{t('Destination')}</dt><dd>{facilityName(referral.destinationFacilityId)}</dd></div>
        {referral.authorizationCode && <div><dt>{t('Authorization code')}</dt><dd>{referral.authorizationCode}</dd></div>}
        <div><dt>{t('Sent')}</dt><dd>{formatDate(referral.submittedAt)}</dd></div>
        <div><dt>{t('Last change')}</dt><dd>{formatDate(referral.updatedAt)}</dd></div>
        {referral.status === 'SUBMITTED' && (
          <div><dt>{t('Receipt due')}</dt><dd>{formatDate(referral.receiptDeadline)}</dd></div>
        )}
      </dl>

      {referral.summary && (
        <section aria-labelledby="summary-title">
          <h3 id="summary-title">{t('Summary')}</h3>
          <p className="detail-message">{referral.summary}</p>
        </section>
      )}

      {actions.length > 0 && form === null && (
        <div className="action-row">
          {actions.map((action) => (
            <button
              key={action}
              type="button"
              className={`btn ${action === 'return' ? 'btn-secondary' : 'btn-primary'}`}
              disabled={busy}
              onClick={() => start(action)}
            >
              {busy ? t('Saving...') : t(actionLabels[action])}
            </button>
          ))}
        </div>
      )}

      {form === 'return' && (
        <ReturnForm
          busy={busy}
          onCancel={() => setForm(null)}
          onSubmit={(reason) => void run(() => returnReferral(session.token, referral.id, reason))}
        />
      )}
      {form === 'resubmit' && (
        <ResubmitForm
          referral={referral}
          facilities={facilities}
          busy={busy}
          onCancel={() => setForm(null)}
          onSubmit={(request) => void run(() => resubmitReferral(session.token, referral.id, request))}
        />
      )}

      <section aria-labelledby="timeline-title">
        <h3 id="timeline-title">{t('Timeline')}</h3>
        <ol className="timeline">
          {/* An answer without the timeline must not blank the screen: show the rest */}
          {(referral.history ?? []).map((entry, index) => (
            <li key={`${entry.occurredAt}-${index}`}>
              <strong>{t(entry.action)}</strong>
              <span>{formatDate(entry.occurredAt)} · {t(entry.actorRole)} · {facilityName(entry.facilityId)}</span>
              {entry.reason && <span className="reason">{t('Reason')}: {entry.reason}</span>}
            </li>
          ))}
        </ol>
      </section>
    </article>
  )
}

function ReturnForm({ busy, onCancel, onSubmit }: {
  busy: boolean
  onCancel: () => void
  onSubmit: (reason: string) => void
}) {
  const { t } = useLanguage()
  const [reason, setReason] = useState('')
  const [error, setError] = useState('')

  function submit(event: FormEvent) {
    event.preventDefault()
    const problem = validateSummary(reason)
    setError(problem ?? '')
    if (!problem) onSubmit(reason.trim())
  }

  return (
    <form className="inline-form" onSubmit={submit} noValidate>
      <TextAreaField
        label={t('What must the origin correct?')}
        helper={t('Up to 500 characters. Staff of both facilities read it; the patient does not.')}
        error={error ? t(error) : undefined}
        value={reason}
        maxLength={500}
        rows={4}
        onChange={(event) => setReason(event.target.value)}
      />
      <div className="dialog-actions">
        <button type="button" className="btn btn-secondary" disabled={busy} onClick={onCancel}>{t('Cancel')}</button>
        <button type="submit" className="btn btn-primary" disabled={busy}>{busy ? t('Saving...') : t('Return referral')}</button>
      </div>
    </form>
  )
}

function ResubmitForm({ referral, facilities, busy, onCancel, onSubmit }: {
  referral: Detail
  facilities: Facility[]
  busy: boolean
  onCancel: () => void
  onSubmit: (request: { destinationFacilityId?: string; authorizationCode?: string; summary?: string }) => void
}) {
  const { t } = useLanguage()
  const [destination, setDestination] = useState(referral.destinationFacilityId)
  const [code, setCode] = useState(referral.authorizationCode ?? '')
  const [summary, setSummary] = useState(referral.summary ?? '')
  const [errors, setErrors] = useState<{ code?: string; summary?: string }>({})
  const options = destinationsFor(facilities, referral.originFacilityId)
  // The current destination stays in the list even if the catalog no longer offers it
  const known = options.some((facility) => facility.id === referral.destinationFacilityId)

  function submit(event: FormEvent) {
    event.preventDefault()
    const found = {
      code: code.trim() ? validateAuthorizationCode(code) ?? undefined : undefined,
      summary: validateSummary(summary) ?? undefined,
    }
    setErrors(found)
    if (found.code || found.summary) return
    // Only what changed travels: an absent field keeps its value in the service
    onSubmit({
      ...(destination !== referral.destinationFacilityId && { destinationFacilityId: destination }),
      ...(code.trim() && code.trim() !== referral.authorizationCode && { authorizationCode: code.trim() }),
      ...(summary.trim() !== referral.summary && { summary: summary.trim() }),
    })
  }

  return (
    <form className="inline-form" onSubmit={submit} noValidate>
      <SelectField label={t('Destination')} value={destination} onChange={(event) => setDestination(event.target.value)}>
        {!known && <option value={referral.destinationFacilityId}>{referral.destinationFacilityId}</option>}
        {options.map((facility) => <option key={facility.id} value={facility.id}>{facility.name}</option>)}
      </SelectField>
      <Field
        label={t('Authorization code')}
        helper={t('Needed when the destination is in another network. 6 to 20 capital letters, digits or hyphens.')}
        error={errors.code ? t(errors.code) : undefined}
        value={code}
        maxLength={20}
        onChange={(event) => setCode(event.target.value.toUpperCase())}
      />
      <TextAreaField
        label={t('Summary')}
        helper={t('Up to 500 characters. Do not write clinical records.')}
        error={errors.summary ? t(errors.summary) : undefined}
        value={summary}
        maxLength={500}
        rows={4}
        onChange={(event) => setSummary(event.target.value)}
      />
      <div className="dialog-actions">
        <button type="button" className="btn btn-secondary" disabled={busy} onClick={onCancel}>{t('Cancel')}</button>
        <button type="submit" className="btn btn-primary" disabled={busy}>{busy ? t('Saving...') : t('Resubmit referral')}</button>
      </div>
    </form>
  )
}
