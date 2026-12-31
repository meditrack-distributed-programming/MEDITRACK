import { useEffect, useState, type FormEvent } from 'react'
import { ApiError, registerPatient } from '../api'
import { Alert, Field, SelectField } from '../components'
import { listPublicFacilities } from '../facilities/api'
import type { Facility } from '../facilities/types'
import { useLanguage } from '../i18n'
import { EMAIL, NAME, NATIONAL_ID, passwordChecks, USERNAME } from '../validation'
import { AuthLayout } from './AuthLayout'

type FieldName =
  | 'givenName' | 'familyName' | 'nationalId' | 'birthDate' | 'sex' | 'homeFacilityId'
  | 'username' | 'email' | 'password' | 'confirm'
type Errors = Partial<Record<FieldName, string>>
type Failure = 'unavailable' | 'offline' | null

// Today in the local calendar (YYYY-MM-DD): nobody is born in the future
const today = () => new Date().toLocaleDateString('en-CA')

/**
 * Registration of a patient. Besides the account it asks for the data of the patient profile
 * (section I of form 053): identity card, birth date, sex and the health center where the person
 * is treated, read from the public catalog of MS-02 because the person is not signed in yet.
 */
export function Register({ onRegistered, onSignIn, onHome }: {
  onRegistered: (email: string) => void
  onSignIn: () => void
  onHome: () => void
}) {
  const { t } = useLanguage()
  const [form, setForm] = useState({
    givenName: '', familyName: '', nationalId: '', birthDate: '', sex: '', homeFacilityId: '',
    username: '', email: '', password: '', confirm: '',
  })
  const [errors, setErrors] = useState<Errors>({})
  const [failure, setFailure] = useState<Failure>(null)
  const [busy, setBusy] = useState(false)
  const [facilities, setFacilities] = useState<Facility[]>([])
  const [facilitiesFailed, setFacilitiesFailed] = useState(false)

  useEffect(() => {
    let current = true
    listPublicFacilities()
      .then((items) => current && setFacilities(items))
      .catch(() => current && setFacilitiesFailed(true))
    return () => {
      current = false
    }
  }, [])

  const username = form.username.trim().toLowerCase()
  const checks = passwordChecks(form.password, username)
  const set = (name: keyof typeof form) => (e: { target: { value: string } }) =>
    setForm({ ...form, [name]: e.target.value })

  function validate(): Errors {
    const required = t('This field is required')
    const found: Errors = {}
    for (const field of ['givenName', 'familyName'] as const) {
      const value = form[field].trim()
      if (!value) found[field] = required
      else if (!NAME.test(value)) found[field] = t('Use letters, spaces, apostrophes or hyphens only')
    }
    if (!form.nationalId.trim()) found.nationalId = required
    else if (!NATIONAL_ID.test(form.nationalId.trim())) found.nationalId = t('Enter the 10 digits of your identity card')
    if (!form.birthDate) found.birthDate = required
    else if (form.birthDate < '1900-01-01' || form.birthDate > today()) found.birthDate = t('Enter a valid birth date')
    if (!form.sex) found.sex = required
    if (!form.homeFacilityId) found.homeFacilityId = required
    if (!username) found.username = required
    else if (!USERNAME.test(username)) found.username = t('The username does not have the required format')
    if (!form.email.trim()) found.email = required
    else if (form.email.length > 254 || !EMAIL.test(form.email.trim())) found.email = t('Enter a valid email address')
    if (!form.password) found.password = required
    else if (!checks.length || !checks.variety || !checks.noUsername)
      found.password = t('The password does not meet the password policy')
    if (!form.confirm) found.confirm = required
    else if (form.confirm !== form.password) found.confirm = t('Passwords do not match')
    return found
  }

  // A refused field is named at the start of the detail of MS-01
  function refused(detail: string): Errors {
    if (detail.startsWith('username')) return { username: t('The username does not have the required format') }
    if (detail.startsWith('email')) return { email: t('Enter a valid email address') }
    if (detail.startsWith('given name')) return { givenName: t('Use letters, spaces, apostrophes or hyphens only') }
    if (detail.startsWith('surname')) return { familyName: t('Use letters, spaces, apostrophes or hyphens only') }
    if (detail.startsWith('national id')) return { nationalId: t('Enter the 10 digits of your identity card') }
    if (detail.startsWith('birth date')) return { birthDate: t('Enter a valid birth date') }
    if (detail.startsWith('home facility')) return { homeFacilityId: t('This field is required') }
    return { password: t('The password does not meet the password policy') }
  }

  async function submit(event: FormEvent) {
    event.preventDefault()
    const found = validate()
    setErrors(found)
    setFailure(null)
    if (Object.keys(found).length) return
    setBusy(true)
    try {
      await registerPatient({
        username,
        password: form.password,
        email: form.email.trim(),
        givenName: form.givenName.trim().replace(/\s+/g, ' '),
        familyName: form.familyName.trim().replace(/\s+/g, ' '),
        nationalId: form.nationalId.trim(),
        birthDate: form.birthDate,
        sex: form.sex as 'FEMALE' | 'MALE',
        homeFacilityId: form.homeFacilityId,
      })
      onRegistered(form.email.trim())
    } catch (error) {
      const { status, detail } = error instanceof ApiError ? error : new ApiError(0)
      if (status === 409 && detail.toLowerCase().includes('identity card'))
        setErrors({ nationalId: t('This identity card is already registered') })
      else if (status === 409) setErrors({ username: t('Username not available') })
      else if (status === 400) setErrors(refused(detail))
      else setFailure(status === 0 ? 'offline' : 'unavailable')
      setBusy(false)
    }
  }

  const check = (passed: boolean, text: string) => (
    <li className={passed ? 'pass' : ''}>
      <span className="visually-hidden">{passed ? '✓ ' : '✗ '}</span>
      {t(text)}
    </li>
  )

  return (
    <AuthLayout
      title={t('Create patient account')}
      intro={t('Register as a patient to access MediTrack.')}
      onHome={onHome}
    >
      {failure === 'unavailable' && (
        <Alert kind="error">{t('The service is temporarily unavailable. Please try again in a few minutes.')}</Alert>
      )}
      {failure === 'offline' && (
        <Alert kind="error">{t("We can't reach MediTrack. Check your connection and try again.")}</Alert>
      )}
      {facilitiesFailed && (
        <Alert kind="error">{t('We could not load the health centers. Please try again in a few minutes.')}</Alert>
      )}
      <form onSubmit={submit} noValidate>
        <div className="field-row">
          <Field
            label={t('Given name')}
            autoComplete="given-name"
            value={form.givenName}
            onChange={set('givenName')}
            error={errors.givenName}
            disabled={busy}
          />
          <Field
            label={t('Surname')}
            autoComplete="family-name"
            value={form.familyName}
            onChange={set('familyName')}
            error={errors.familyName}
            disabled={busy}
          />
        </div>
        <Field
          label={t('National ID')}
          inputMode="numeric"
          maxLength={10}
          value={form.nationalId}
          onChange={set('nationalId')}
          helper={t('10 digits, without hyphens')}
          error={errors.nationalId}
          disabled={busy}
        />
        <div className="field-row">
          <Field
            label={t('Birth date')}
            type="date"
            autoComplete="bday"
            min="1900-01-01"
            max={today()}
            value={form.birthDate}
            onChange={set('birthDate')}
            error={errors.birthDate}
            disabled={busy}
          />
          <SelectField label={t('Sex')} value={form.sex} onChange={set('sex')} error={errors.sex} disabled={busy}>
            <option value="">{t('Choose an option')}</option>
            <option value="FEMALE">{t('FEMALE')}</option>
            <option value="MALE">{t('MALE')}</option>
          </SelectField>
        </div>
        <SelectField
          label={t('Which health center do you attend?')}
          value={form.homeFacilityId}
          onChange={set('homeFacilityId')}
          error={errors.homeFacilityId}
          disabled={busy || facilitiesFailed}
        >
          <option value="">{t('Choose a health center')}</option>
          {facilities.map((facility) => (
            <option key={facility.id} value={facility.id}>{facility.name}</option>
          ))}
        </SelectField>
        <Field
          label={t('Username')}
          autoComplete="username"
          value={form.username}
          onChange={set('username')}
          helper={t("3 to 20 characters: letters, digits, '.', '_' or '-', starting with a letter. Saved in lowercase.")}
          error={errors.username}
          disabled={busy}
        />
        <Field
          label={t('Email')}
          type="email"
          autoComplete="email"
          value={form.email}
          onChange={set('email')}
          error={errors.email}
          disabled={busy}
        />
        <Field
          label={t('Password')}
          type="password"
          autoComplete="new-password"
          revealable
          value={form.password}
          onChange={set('password')}
          error={errors.password}
          disabled={busy}
        />
        <div className="checklist" aria-live="polite">
          <strong>{t('Password requirements')}</strong>
          <ul>
            {check(checks.length, '8 to 128 characters')}
            {check(checks.variety, 'At least three of: uppercase, lowercase, number, symbol')}
            {check(checks.noUsername, 'Does not contain your username')}
          </ul>
        </div>
        <Field
          label={t('Confirm password')}
          type="password"
          autoComplete="new-password"
          value={form.confirm}
          onChange={set('confirm')}
          error={errors.confirm}
          disabled={busy}
        />
        <button className="btn btn-primary full" type="submit" disabled={busy}>
          {busy ? t('Creating account...') : t('Create account')}
        </button>
      </form>
      <div className="form-links">
        <button type="button" className="link" onClick={onSignIn}>{t('Already have an account? Sign in')}</button>
      </div>
    </AuthLayout>
  )
}
