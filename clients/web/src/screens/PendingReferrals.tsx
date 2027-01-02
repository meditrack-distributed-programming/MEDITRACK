import { useCallback, useEffect, useMemo, useState } from 'react'
import { ApiError } from '../api'
import { useLanguage } from '../i18n'
import { listFacilities } from '../referrals/api'
import { facilityNamer, useDateFormat } from '../referrals/helpers'
import type { Facility } from '../referrals/types'
import type { Session } from '../session'
import { Shell, type View } from '../Shell'
import { listPendingReferrals, pendingErrorMessage, type PendingReferral } from '../tracking/api'
import { liveAlertsAvailable, watchLiveAlerts, type LiveAlert } from '../tracking/liveAlerts'

type Load =
  | { kind: 'loading' }
  | { kind: 'ready'; lines: PendingReferral[] }
  | { kind: 'error'; message: string }

const stageLabel: Record<PendingReferral['stage'], string> = {
  SUBMITTED: 'Waiting for receipt',
  RECEIVED: 'Waiting for review',
}

/**
 * "Pending and overdue" (SRS FR-028): the referrals that wait for the facility of the receiving
 * coordinator, read from MS-05 with the overdue ones first. The list is kept by MS-05, so nothing
 * is lost while the coordinator is away. While the screen is open, a live alert (MQTT) announces a
 * referral that passed its deadline and reloads the list, where the web client has a live channel. It shows ids, stages and times only, no
 * clinical data.
 */
export function PendingReferrals({ session, onNavigate, onSignOut, onExpired }: {
  session: Session
  onNavigate: (view: View) => void
  onSignOut: () => void
  onExpired: () => void
}) {
  const { t } = useLanguage()
  const date = useDateFormat()
  const [load, setLoad] = useState<Load>({ kind: 'loading' })
  const [facilities, setFacilities] = useState<Facility[]>([])
  const [live, setLive] = useState(false)
  const [lastAlert, setLastAlert] = useState<LiveAlert | null>(null)

  const read = useCallback(async () => {
    try {
      setLoad({ kind: 'ready', lines: await listPendingReferrals(session.token) })
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) onExpired()
      setLoad({ kind: 'error', message: pendingErrorMessage(error) })
    }
  }, [session.token, onExpired])

  useEffect(() => {
    // Reads when the screen opens; the state changes only after MS-05 answers
    // oxlint-disable-next-line react-hooks/set-state-in-effect
    void read()
  }, [read])

  // The live alerts of the own facility; each one reloads the list, where the referral is overdue now
  useEffect(() => {
    if (!session.facilityId || !liveAlertsAvailable) return undefined
    return watchLiveAlerts(session.facilityId, session.token, (alert) => {
      setLastAlert(alert)
      void read()
    }, setLive)
  }, [session.facilityId, session.token, read])

  const refresh = () => {
    setLoad({ kind: 'loading' })
    void read()
  }

  // The names of the origin facilities come from MS-02; without the catalog the ids are shown
  useEffect(() => {
    let current = true
    Promise.all([listFacilities(session.token, true), listFacilities(session.token, false)])
      .then(([active, inactive]) => {
        if (current) setFacilities([...active, ...inactive])
      })
      .catch(() => {
        // The list still works with the ids
      })
    return () => {
      current = false
    }
  }, [session.token])

  const facilityName = useMemo(() => facilityNamer(facilities), [facilities])
  const overdueCount = load.kind === 'ready' ? load.lines.filter((line) => line.overdue).length : 0

  return (
    <Shell session={session} view="pending" onNavigate={onNavigate} onSignOut={onSignOut}>
      <main className="profile-page">
        <div className="inbox-heading">
          <h1 id="pending-title">{t('Pending and overdue')}</h1>
          <button type="button" className="btn btn-secondary" onClick={refresh}>{t('Refresh')}</button>
        </div>
        <p className="profile-note">
          {t('Referrals that wait for your facility to confirm the receipt or to review them. Overdue ones first.')}
        </p>
        {liveAlertsAvailable && (
          <p className={`live-state ${live ? 'live-on' : ''}`}>{t(live ? 'Live alerts on' : 'Live alerts off')}</p>
        )}
        {lastAlert && (
          <div className="alert alert-error" role="alert">
            <span aria-hidden="true">⏱</span>
            <span>
              {t('Referral {id} passed its deadline: {stage}.', {
                id: lastAlert.referralId.slice(0, 8),
                stage: t(stageLabel[lastAlert.stage]),
              })}
            </span>
          </div>
        )}

        {load.kind === 'loading' && (
          <div aria-busy="true" aria-label={t('Loading...')}>
            {[0, 1, 2].map((i) => <div className="skeleton" key={i}><i /><i /></div>)}
          </div>
        )}
        {load.kind === 'error' && (
          <div className="empty-state" role="alert">
            <div className="icon" aria-hidden="true">ⓘ</div>
            <p>{t(load.message)}</p>
          </div>
        )}
        {load.kind === 'ready' && load.lines.length === 0 && (
          <div className="empty-state" role="status">
            <div className="icon" aria-hidden="true">✓</div>
            <p>{t('Nothing is waiting for your facility.')}</p>
          </div>
        )}
        {load.kind === 'ready' && load.lines.length > 0 && (
          <>
            <p className="result-count" role="status">
              {t('{count} pending, {overdue} overdue', {
                count: String(load.lines.length),
                overdue: String(overdueCount),
              })}
            </p>
            <div className="audit-table-wrap">
              <table className="audit-table" aria-labelledby="pending-title">
                <thead>
                  <tr>
                    <th scope="col">{t('Referral')}</th>
                    <th scope="col">{t('Stage')}</th>
                    <th scope="col">{t('Origin')}</th>
                    <th scope="col">{t('Waiting since')}</th>
                    <th scope="col">{t('Deadline')}</th>
                    <th scope="col">{t('Elapsed')}</th>
                    <th scope="col">{t('Status')}</th>
                  </tr>
                </thead>
                <tbody>
                  {load.lines.map((line) => (
                    <tr key={line.referralId}>
                      {/* The notices name a referral by the first 8 characters of its id */}
                      <td><code title={line.referralId}>{line.referralId.slice(0, 8)}</code></td>
                      <td>{t(stageLabel[line.stage])}</td>
                      <td>{facilityName(line.originFacilityId)}</td>
                      <td><time dateTime={line.waitingSince}>{date(line.waitingSince)}</time></td>
                      <td><time dateTime={line.deadline}>{date(line.deadline)}</time></td>
                      <td>{t('{hours} h', { hours: String(line.elapsedHours) })}</td>
                      <td>
                        <span className={`status ${line.overdue ? 'status-overdue' : 'status-in-time'}`}>
                          {t(line.overdue ? 'Overdue' : 'In time')}
                        </span>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </>
        )}
      </main>
    </Shell>
  )
}
