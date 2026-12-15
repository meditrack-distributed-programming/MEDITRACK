import { useState, type FormEvent } from 'react'
import { ApiError } from '../api'
import { Alert, Field, SelectField } from '../components'
import { useLanguage } from '../i18n'
import type { Session } from '../session'
import { createFacility, facilityErrorMessage, updateFacility } from './api'
import { careLevels, type CareLevel, type Facility, type UpdateFacilityRequest } from './types'
import { validateFacilityId, validateFacilityName, validateNetworkId } from './validation'

type Values = Required<Omit<UpdateFacilityRequest, 'active'>>

/** Only the fields that changed travel in the update, as the contract of MS-02 asks. */
function changedFields(before: Facility, after: Values): UpdateFacilityRequest {
  const changes: UpdateFacilityRequest = {}
  if (after.name !== before.name) changes.name = after.name
  if (after.networkId !== before.networkId) changes.networkId = after.networkId
  if (after.careLevel !== before.careLevel) changes.careLevel = after.careLevel
  if (after.traumatologyEnabled !== before.traumatologyEnabled) changes.traumatologyEnabled = after.traumatologyEnabled
  return changes
}

/**
 * The administrator's form to add a facility or, when `facility` is given, to change it. The id is
 * chosen once and never changes. MS-02 checks everything again and refuses anyone but ADMIN.
 */
export function FacilityForm({ session, facility, onSaved, onClose, onExpired }: {
  session: Session
  /** The facility to change; without it the form creates a new one */
  facility?: Facility
  onSaved: (facility: Facility) => void
  onClose: () => void
  onExpired: () => void
}) {
  const { t } = useLanguage()
  const [id, setId] = useState(facility?.id ?? '')
  const [name, setName] = useState(facility?.name ?? '')
  const [networkId, setNetworkId] = useState(facility?.networkId ?? '')
  const [careLevel, setCareLevel] = useState<CareLevel | ''>(facility?.careLevel ?? '')
  const [traumatology, setTraumatology] = useState(facility ? (facility.traumatologyEnabled ? 'yes' : 'no') : '')
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [problem, setProblem] = useState('')
  const [busy, setBusy] = useState(false)

  async function submit(event: FormEvent) {
    event.preventDefault()
    const found: Record<string, string> = {}
    const idProblem = facility ? null : validateFacilityId(id)
    if (idProblem) found.id = idProblem
    const nameProblem = validateFacilityName(name)
    if (nameProblem) found.name = nameProblem
    const networkProblem = validateNetworkId(networkId)
    if (networkProblem) found.networkId = networkProblem
    if (!careLevel) found.careLevel = 'This field is required'
    if (!traumatology) found.traumatology = 'This field is required'
    setErrors(found)
    if (Object.keys(found).length > 0) return

    const values: Values = {
      name: name.trim(),
      networkId: networkId.trim(),
      careLevel: careLevel as CareLevel,
      traumatologyEnabled: traumatology === 'yes',
    }
    const changes = facility ? changedFields(facility, values) : {}
    if (facility && Object.keys(changes).length === 0) {
      setProblem('Nothing changed.')
      return
    }

    setBusy(true)
    setProblem('')
    try {
      onSaved(facility
        ? await updateFacility(session.token, facility.id, changes)
        : await createFacility(session.token, { id: id.trim(), ...values }))
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) onExpired()
      setProblem(facilityErrorMessage(error))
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
      <span className="detail-type">{t('Facility')}</span>
      <h2>{facility ? t('Edit facility') : t('New facility')}</h2>
      <div className="detail-date">{facility ? facility.name : t('Only the administrator changes the catalog.')}</div>

      {problem && <Alert kind="error">{t(problem)}</Alert>}

      <form onSubmit={(event) => void submit(event)} noValidate>
        <Field
          label={t('Facility id')}
          helper={facility ? t('The id never changes.') : t('Lowercase letters, digits and hyphens, for example clinic-e. It cannot be changed later.')}
          error={errors.id ? t(errors.id) : undefined}
          value={id}
          maxLength={40}
          autoComplete="off"
          disabled={Boolean(facility)}
          onChange={(event) => setId(event.target.value.toLowerCase())}
        />
        <Field
          label={t('Name')}
          error={errors.name ? t(errors.name) : undefined}
          value={name}
          maxLength={120}
          autoComplete="off"
          onChange={(event) => setName(event.target.value)}
        />
        <Field
          label={t('Network')}
          helper={t('Facilities with the same network are in the same network, for example network-north.')}
          error={errors.networkId ? t(errors.networkId) : undefined}
          value={networkId}
          maxLength={40}
          autoComplete="off"
          onChange={(event) => setNetworkId(event.target.value)}
        />
        <SelectField
          label={t('Care level')}
          error={errors.careLevel ? t(errors.careLevel) : undefined}
          value={careLevel}
          onChange={(event) => setCareLevel(event.target.value as CareLevel | '')}
        >
          <option value="">{t('Choose a level')}</option>
          {careLevels.map((level) => <option key={level} value={level}>{t(level)}</option>)}
        </SelectField>
        <SelectField
          label={t('Traumatology')}
          helper={t('Only facilities with traumatology can receive referrals.')}
          error={errors.traumatology ? t(errors.traumatology) : undefined}
          value={traumatology}
          onChange={(event) => setTraumatology(event.target.value)}
        >
          <option value="">{t('Choose an option')}</option>
          <option value="yes">{t('Yes')}</option>
          <option value="no">{t('No')}</option>
        </SelectField>
        <div className="dialog-actions">
          <button type="button" className="btn btn-secondary" disabled={busy} onClick={onClose}>{t('Cancel')}</button>
          <button type="submit" className="btn btn-primary" disabled={busy}>
            {busy ? t('Saving...') : facility ? t('Save changes') : t('Create facility')}
          </button>
        </div>
      </form>
    </article>
  )
}
