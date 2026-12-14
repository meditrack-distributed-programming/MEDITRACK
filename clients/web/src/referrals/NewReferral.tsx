import { useState, type FormEvent } from 'react'
import { ApiError } from '../api'
import { Alert, Field, SelectField, TextAreaField } from '../components'
import { useLanguage } from '../i18n'
import type { Session } from '../session'
import { errorMessage, submitReferral } from './api'
import type { Facility, ReferralDetail } from './types'
import { destinationsFor } from './helpers'
import { validateAuthorizationCode, validatePatientId, validateSummary } from './validation'

/**
 * The form of a physician to send a referral. The origin facility is not asked: MS-03 takes it from
 * the token. The destination list comes from MS-02 and offers only facilities that can receive.
 */
export function NewReferral({ session, facilities, catalogFailed, onCreated, onClose, onExpired }: {
  session: Session
  facilities: Facility[]
  /** MS-02 did not answer: without its list no destination can be chosen */
  catalogFailed: boolean
  onCreated: (referral: ReferralDetail) => void
  onClose: () => void
  onExpired: () => void
}) {
  const { t } = useLanguage()
  const options = destinationsFor(facilities, session.facilityId)
  const [patientId, setPatientId] = useState('')
  const [destination, setDestination] = useState('')
  const [code, setCode] = useState('')
  const [summary, setSummary] = useState('')
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [problem, setProblem] = useState('')
  const [busy, setBusy] = useState(false)

  // An authorization is required when the destination is in another network than the origin; if
  // the network of the origin is unknown the field stays optional and the service decides
  const origin = facilities.find((facility) => facility.id === session.facilityId)
  const target = options.find((facility) => facility.id === destination)
  const external = Boolean(origin && target && origin.networkId !== target.networkId)

  async function submit(event: FormEvent) {
    event.preventDefault()
    const found: Record<string, string> = {}
    const patientProblem = validatePatientId(patientId)
    if (patientProblem) found.patientId = patientProblem
    if (!destination) found.destination = 'This field is required'
    if (external || code.trim()) {
      const codeProblem = code.trim() ? validateAuthorizationCode(code) : 'This field is required'
      if (codeProblem) found.code = codeProblem
    }
    const summaryProblem = validateSummary(summary)
    if (summaryProblem) found.summary = summaryProblem
    setErrors(found)
    if (Object.keys(found).length > 0) return

    setBusy(true)
    setProblem('')
    try {
      onCreated(await submitReferral(session.token, {
        patientId: patientId.trim(),
        destinationFacilityId: destination,
        ...(code.trim() && { authorizationCode: code.trim() }),
        summary: summary.trim(),
      }))
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) onExpired()
      setProblem(errorMessage(error))
    } finally {
      setBusy(false)
    }
  }

  return (
    <article className="detail-card">
      <div className="detail-actions">
        <button type="button" className="link mobile-back" onClick={onClose}>← {t('Back')}</button>
        <button type="button" className="icon-button desktop-close" aria-label={t('Close')} onClick={onClose}>✕</button>
      </div>
      <span className="detail-type">{t('Referral')}</span>
      <h2>{t('New referral')}</h2>
      <div className="detail-date">
        {t('From {facility}', { facility: origin?.name ?? session.facilityId ?? '' })}
      </div>

      {catalogFailed && <Alert kind="error">{t('We could not load the facilities. Try again in a few minutes.')}</Alert>}
      {problem && <Alert kind="error">{t(problem)}</Alert>}

      <form onSubmit={(event) => void submit(event)} noValidate>
        <Field
          label={t('Patient code')}
          helper={t('Synthetic code, for example PAT-SYN-0001')}
          error={errors.patientId ? t(errors.patientId) : undefined}
          value={patientId}
          maxLength={12}
          autoComplete="off"
          onChange={(event) => setPatientId(event.target.value.toUpperCase())}
        />
        <SelectField
          label={t('Destination')}
          helper={t('Only active facilities with traumatology')}
          error={errors.destination ? t(errors.destination) : undefined}
          value={destination}
          onChange={(event) => setDestination(event.target.value)}
        >
          <option value="">{t('Choose a facility')}</option>
          {options.map((facility) => <option key={facility.id} value={facility.id}>{facility.name}</option>)}
        </SelectField>
        <Field
          label={external ? t('Authorization code') : t('Authorization code (optional)')}
          helper={external
            ? t('The destination is in another network: its authorization is required.')
            : t('Needed when the destination is in another network. 6 to 20 capital letters, digits or hyphens.')}
          error={errors.code ? t(errors.code) : undefined}
          value={code}
          maxLength={20}
          autoComplete="off"
          onChange={(event) => setCode(event.target.value.toUpperCase())}
        />
        <TextAreaField
          label={t('Summary')}
          helper={t('Up to 500 characters. Do not write clinical records.')}
          error={errors.summary ? t(errors.summary) : undefined}
          value={summary}
          maxLength={500}
          rows={5}
          onChange={(event) => setSummary(event.target.value)}
        />
        <div className="dialog-actions">
          <button type="button" className="btn btn-secondary" disabled={busy} onClick={onClose}>{t('Cancel')}</button>
          <button type="submit" className="btn btn-primary" disabled={busy || catalogFailed}>
            {busy ? t('Saving...') : t('Send referral')}
          </button>
        </div>
      </form>
    </article>
  )
}
