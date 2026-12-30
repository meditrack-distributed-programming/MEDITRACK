import { useCallback, useEffect, useState } from 'react'
import { ApiError } from '../api'
import { getFacility } from '../facilities/api'
import { useLanguage } from '../i18n'
import { getPatientProfile, profileErrorMessage, type PatientProfile } from '../patients/api'
import type { Session } from '../session'
import { Shell, type View } from '../Shell'

type Load = { kind: 'loading' } | { kind: 'ready'; profile: PatientProfile } | { kind: 'error'; message: string }

/**
 * "My profile": the administrative data that MS-11 keeps about the signed-in patient. Read only;
 * a coordinator of the health center corrects it.
 */
export function Profile({ session, onNavigate, onSignOut, onExpired }: {
  session: Session
  onNavigate: (view: View) => void
  onSignOut: () => void
  onExpired: () => void
}) {
  const { t, language } = useLanguage()
  const [load, setLoad] = useState<Load>({ kind: 'loading' })
  // The name of the home facility comes from MS-02; until it answers, or if it fails, the id is shown
  const [facilityName, setFacilityName] = useState<string | null>(null)

  const read = useCallback(async () => {
    setLoad({ kind: 'loading' })
    try {
      const profile = await getPatientProfile(session.token, session.patientId ?? '')
      setLoad({ kind: 'ready', profile })
      getFacility(session.token, profile.homeFacilityId)
        .then((facility) => setFacilityName(facility.name))
        .catch(() => setFacilityName(null))
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) onExpired()
      setLoad({ kind: 'error', message: profileErrorMessage(error) })
    }
  }, [session.token, session.patientId, onExpired])

  useEffect(() => {
    // Reads the profile when the screen opens; the state changes after the request answers
    // oxlint-disable-next-line react-hooks/set-state-in-effect
    void read()
  }, [read])

  // The birth date is a calendar day: read and shown in UTC so it never moves to the day before
  const birthDate = (iso: string) =>
    new Intl.DateTimeFormat(language === 'es' ? 'es-EC' : 'en-US', { dateStyle: 'long', timeZone: 'UTC' })
      .format(new Date(`${iso}T00:00:00Z`))
  const orNone = (value: string | null) => value ?? t('Not registered')

  return (
    <Shell session={session} view="profile" onNavigate={onNavigate} onSignOut={onSignOut}>
      <main className="profile-page">
        <div className="inbox-heading">
          <h1 id="profile-title">{t('My profile')}</h1>
        </div>
        {load.kind === 'loading' && (
          <div aria-busy="true" aria-label={t('Loading...')}>
            {[0, 1, 2].map((i) => <div className="skeleton" key={i}><i /><i /></div>)}
          </div>
        )}
        {load.kind === 'error' && (
          <div className="empty-state" role="alert">
            <div className="icon" aria-hidden="true">ⓘ</div>
            <p>{t(load.message)}</p>
            <button className="btn btn-secondary" onClick={() => void read()}>{t('Try again')}</button>
          </div>
        )}
        {load.kind === 'ready' && (
          <article className="detail-card" aria-labelledby="profile-title">
            <span className="detail-type">{t('Patient registry')}</span>
            <h2>{load.profile.givenNames} {load.profile.surnames}</h2>
            <div className="detail-date">{t(load.profile.status)} · {load.profile.patientId}</div>
            <dl className="facts">
              <div><dt>{t('National ID')}</dt><dd>{load.profile.nationalId}</dd></div>
              <div><dt>{t('Birth date')}</dt><dd>{birthDate(load.profile.birthDate)}</dd></div>
              <div><dt>{t('Sex')}</dt><dd>{t(load.profile.sex)}</dd></div>
              <div><dt>{t('Phone')}</dt><dd>{orNone(load.profile.phone)}</dd></div>
              <div><dt>{t('Email')}</dt><dd>{orNone(load.profile.email)}</dd></div>
              <div><dt>{t('Address')}</dt><dd>{orNone(load.profile.address)}</dd></div>
              <div><dt>{t('Home facility')}</dt><dd>{facilityName ?? load.profile.homeFacilityId}</dd></div>
            </dl>
            <p className="profile-note">
              {t('If something is wrong, ask the coordinator of your health center to correct it.')}
            </p>
          </article>
        )}
      </main>
    </Shell>
  )
}
