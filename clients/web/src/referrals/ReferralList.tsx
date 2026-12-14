import { useCallback, useEffect, useRef, useState } from 'react'
import { ApiError } from '../api'
import { useLanguage } from '../i18n'
import type { Session } from '../session'
import { searchReferrals } from './api'
import { dayEnd, dayStart } from './dates'
import { canSubmit } from './permissions'
import { referralStatuses, type Referral, type ReferralRole, type ReferralStatus } from './types'
import { useDebounced } from './useDebounced'
import { StatusBadge } from './StatusBadge'
import { useDateFormat } from './helpers'

type Load = 'loading' | 'ready' | 'error' | 'offline'
const PAGE_SIZE = 20

const titles: Record<ReferralRole, string> = {
  ORIGINATING_PHYSICIAN: 'My referrals',
  ORIGINATING_COORDINATOR: 'Referrals of my facility',
  RECEIVING_COORDINATOR: 'Incoming referrals',
  PATIENT: 'My referrals',
}

/**
 * The referrals the person may see, with the search bar. The server applies the filter of the role
 * first, so the person never sees more than their own, whatever they type here.
 */
export function ReferralList({ session, role, facilityName, selectedId, refreshKey, onSelect, onNew, onExpired }: {
  session: Session
  role: ReferralRole
  facilityName: (id: string) => string
  selectedId: string | null
  /** Changes when a referral was changed or created, so the list is read again */
  refreshKey: number
  onSelect: (id: string) => void
  onNew: () => void
  onExpired: () => void
}) {
  const { t } = useLanguage()
  const formatDate = useDateFormat()
  const [text, setText] = useState('')
  const [status, setStatus] = useState<ReferralStatus | ''>('')
  const [fromDay, setFromDay] = useState('')
  const [toDay, setToDay] = useState('')
  const [items, setItems] = useState<Referral[]>([])
  const [total, setTotal] = useState(0)
  const [page, setPage] = useState(0)
  const [load, setLoad] = useState<Load>('loading')
  const [loadingMore, setLoadingMore] = useState(false)
  // Each search gets a number; an answer that arrives after a newer search is thrown away
  const latest = useRef(0)

  // One search after a pause in typing, not one per key
  const q = useDebounced(text.trim())

  const failed = useCallback((error: unknown): Load => {
    const code = error instanceof ApiError ? error.status : 0
    if (code === 401) onExpired()
    return code === 0 ? 'offline' : 'error'
  }, [onExpired])

  const search = useCallback(async (pageNumber: number) => {
    const mine = ++latest.current
    if (pageNumber === 0) setLoad('loading')
    else setLoadingMore(true)
    try {
      const result = await searchReferrals(session.token, {
        q,
        status: status || undefined,
        from: fromDay ? dayStart(fromDay) : undefined,
        to: toDay ? dayEnd(toDay) : undefined,
        page: pageNumber,
        size: PAGE_SIZE,
      })
      if (mine !== latest.current) return
      setItems((current) => (pageNumber === 0 ? result.items : [...current, ...result.items]))
      setTotal(result.totalItems)
      setPage(pageNumber)
      setLoad('ready')
    } catch (error) {
      if (mine === latest.current) setLoad(failed(error))
    } finally {
      if (mine === latest.current) setLoadingMore(false)
    }
  }, [session.token, q, status, fromDay, toDay, failed])

  useEffect(() => {
    // Searches when the screen opens and when a filter or the refresh key changes
    // oxlint-disable-next-line react-hooks/set-state-in-effect
    void search(0)
  }, [search, refreshKey])

  const filtered = Boolean(q || status || fromDay || toDay)

  return (
    <section className="inbox-list" aria-labelledby="referrals-title">
      <div className="inbox-heading">
        <h1 id="referrals-title">{t(titles[role])}</h1>
        {canSubmit(role) && (
          <button type="button" className="btn btn-primary btn-small" onClick={onNew}>{t('New referral')}</button>
        )}
      </div>

      <form className="search-bar" role="search" onSubmit={(event) => event.preventDefault()}>
        <div className="field">
          <label htmlFor="referral-search">{t('Search referrals')}</label>
          <input
            id="referral-search"
            type="search"
            maxLength={100}
            value={text}
            placeholder={t('Referral, patient, facility or text')}
            onChange={(event) => setText(event.target.value)}
          />
        </div>
        <div className="filter-row">
          <div className="field">
            <label htmlFor="referral-status">{t('Status')}</label>
            <select id="referral-status" value={status} onChange={(event) => setStatus(event.target.value as ReferralStatus | '')}>
              <option value="">{t('All statuses')}</option>
              {referralStatuses.map((value) => <option key={value} value={value}>{t(value)}</option>)}
            </select>
          </div>
          <div className="field">
            <label htmlFor="referral-from">{t('From')}</label>
            <input id="referral-from" type="date" value={fromDay} max={toDay || undefined} onChange={(event) => setFromDay(event.target.value)} />
          </div>
          <div className="field">
            <label htmlFor="referral-to">{t('To')}</label>
            <input id="referral-to" type="date" value={toDay} min={fromDay || undefined} onChange={(event) => setToDay(event.target.value)} />
          </div>
        </div>
      </form>

      {load === 'loading' && (
        <div aria-busy="true" aria-label={t('Loading...')}>
          {[0, 1, 2, 3].map((i) => <div className="skeleton" key={i}><i /><i /></div>)}
        </div>
      )}
      {(load === 'error' || load === 'offline') && (
        <div className="empty-state" role="alert">
          <div className="icon" aria-hidden="true">ⓘ</div>
          <p>
            {load === 'error'
              ? t('We could not load the referrals.')
              : t("We can't reach MediTrack. Check your connection and try again.")}
          </p>
          <button className="btn btn-secondary" onClick={() => void search(0)}>{t('Try again')}</button>
        </div>
      )}
      {load === 'ready' && items.length === 0 && (
        <div className="empty-state">
          <div className="icon" aria-hidden="true">⇄</div>
          <strong>{filtered ? t('No referral matches your search') : t('There are no referrals yet')}</strong>
        </div>
      )}
      {load === 'ready' && items.length > 0 && (
        <>
          <p className="result-count" role="status">{t('{count} referrals', { count: String(total) })}</p>
          <ul className="notices">
            {items.map((referral, index) => (
              <li key={referral.id} style={{ animationDelay: `${Math.min(index, 8) * 40}ms` }}>
                <button
                  type="button"
                  className={`notification${referral.id === selectedId ? ' selected' : ''}`}
                  aria-current={referral.id === selectedId}
                  onClick={() => onSelect(referral.id)}
                >
                  <span className="notification-title">
                    {role === 'PATIENT' || role === 'RECEIVING_COORDINATOR'
                      ? `${facilityName(referral.originFacilityId)} → ${facilityName(referral.destinationFacilityId)}`
                      : `${referral.patientId} → ${facilityName(referral.destinationFacilityId)}`}
                  </span>
                  {referral.summary && <span className="notification-preview">{referral.summary}</span>}
                  <span className="notification-meta">
                    <StatusBadge status={referral.status} />
                    <span className="notification-date">{formatDate(referral.updatedAt)}</span>
                  </span>
                </button>
              </li>
            ))}
          </ul>
          {items.length < total && (
            <div className="load-more">
              <button className="btn btn-secondary full" disabled={loadingMore} onClick={() => void search(page + 1)}>
                {loadingMore ? t('Loading...') : t('Load more')}
              </button>
            </div>
          )}
        </>
      )}
    </section>
  )
}
