import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { ApiError } from '../api'
import { useLanguage } from '../i18n'
import type { Session } from '../session'
import { listFacilityCatalog } from './api'
import { FacilityStatus } from './FacilityStatus'
import type { Facility } from './types'

type Load = 'loading' | 'ready' | 'error' | 'offline'
type Answer = '' | 'yes' | 'no'

// Without accents and in lowercase, so "clinica" finds "Clínica"
const plain = (value: string) => value.normalize('NFD').replace(/\p{Diacritic}/gu, '').toLowerCase()

/**
 * The catalog of facilities with its search and filters. The service only filters by state, and the
 * catalog is small, so one request brings the facilities of that state and the search, the network
 * and the traumatology filter work on them in the screen. The options of the network filter come
 * from the same data.
 */
export function FacilityList({ session, selectedId, refreshKey = 0, onSelect, onNew, onExpired }: {
  session: Session
  selectedId: string | null
  /** Changes when a facility was created or changed, so the list is read again */
  refreshKey?: number
  onSelect: (facility: Facility) => void
  /** Only given to the administrator: shows the button to add a facility */
  onNew?: () => void
  onExpired: () => void
}) {
  const { t } = useLanguage()
  const [text, setText] = useState('')
  const [networkId, setNetworkId] = useState('')
  const [traumatology, setTraumatology] = useState<Answer>('')
  // Inactive facilities are read only when the person asks for them
  const [active, setActive] = useState(true)
  const [items, setItems] = useState<Facility[]>([])
  const [load, setLoad] = useState<Load>('loading')
  // Each reading gets a number; an answer that arrives after a newer reading is thrown away
  const latest = useRef(0)

  const read = useCallback(async () => {
    const mine = ++latest.current
    setLoad('loading')
    try {
      const result = await listFacilityCatalog(session.token, { active })
      if (mine !== latest.current) return
      setItems(result)
      setLoad('ready')
    } catch (error) {
      if (mine !== latest.current) return
      const code = error instanceof ApiError ? error.status : 0
      if (code === 401) onExpired()
      setLoad(code === 0 ? 'offline' : 'error')
    }
  }, [session.token, active, onExpired])

  useEffect(() => {
    // Reads when the screen opens, when the state filter changes and after a change of the catalog
    // oxlint-disable-next-line react-hooks/set-state-in-effect
    void read()
  }, [read, refreshKey])

  const networks = useMemo(() => [...new Set(items.map((facility) => facility.networkId))].sort(), [items])
  // A network that the new list does not have any more is no longer a filter
  const network = networks.includes(networkId) ? networkId : ''
  const query = plain(text.trim())
  const shown = items.filter((facility) =>
    (!network || facility.networkId === network)
    && (!traumatology || facility.traumatologyEnabled === (traumatology === 'yes'))
    && (!query || plain(facility.name).includes(query) || plain(facility.id).includes(query)))
  const filtered = Boolean(query || network || traumatology || !active)

  return (
    <section className="inbox-list" aria-labelledby="facilities-title">
      <div className="inbox-heading">
        <h1 id="facilities-title">{t('Facilities')}</h1>
        {onNew && <button type="button" className="btn btn-primary btn-small" onClick={onNew}>{t('New facility')}</button>}
      </div>

      <form className="search-bar" role="search" onSubmit={(event) => event.preventDefault()}>
        <div className="field">
          <label htmlFor="facility-search">{t('Search facilities')}</label>
          <input
            id="facility-search"
            type="search"
            maxLength={100}
            value={text}
            placeholder={t('Name or id')}
            onChange={(event) => setText(event.target.value)}
          />
        </div>
        <div className="filter-row">
          <div className="field">
            <label htmlFor="facility-network">{t('Network')}</label>
            <select id="facility-network" value={network} onChange={(event) => setNetworkId(event.target.value)}>
              <option value="">{t('All networks')}</option>
              {networks.map((value) => <option key={value} value={value}>{value}</option>)}
            </select>
          </div>
          <div className="field">
            <label htmlFor="facility-traumatology">{t('Traumatology')}</label>
            <select id="facility-traumatology" value={traumatology} onChange={(event) => setTraumatology(event.target.value as Answer)}>
              <option value="">{t('Any')}</option>
              <option value="yes">{t('Yes')}</option>
              <option value="no">{t('No')}</option>
            </select>
          </div>
          <div className="field">
            <label htmlFor="facility-state">{t('Status')}</label>
            <select id="facility-state" value={active ? 'active' : 'inactive'} onChange={(event) => setActive(event.target.value === 'active')}>
              <option value="active">{t('ACTIVE')}</option>
              <option value="inactive">{t('INACTIVE')}</option>
            </select>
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
              ? t('We could not load the facilities.')
              : t("We can't reach MediTrack. Check your connection and try again.")}
          </p>
          <button className="btn btn-secondary" onClick={() => void read()}>{t('Try again')}</button>
        </div>
      )}
      {load === 'ready' && shown.length === 0 && (
        <div className="empty-state">
          <div className="icon" aria-hidden="true">⌂</div>
          <strong>{filtered ? t('No facility matches your search') : t('There are no facilities yet')}</strong>
        </div>
      )}
      {load === 'ready' && shown.length > 0 && (
        <>
          <p className="result-count" role="status">
            {shown.length === 1 ? t('1 facility') : t('{count} facilities', { count: String(shown.length) })}
          </p>
          <ul className="notices">
            {shown.map((facility, index) => (
              <li key={facility.id} style={{ animationDelay: `${Math.min(index, 8) * 40}ms` }}>
                <button
                  type="button"
                  className={`notification${facility.id === selectedId ? ' selected' : ''}`}
                  aria-current={facility.id === selectedId}
                  onClick={() => onSelect(facility)}
                >
                  <span className="notification-title">{facility.name}</span>
                  <span className="notification-preview">{facility.id} · {facility.networkId}</span>
                  <span className="notification-meta">
                    <FacilityStatus active={facility.active} />
                    <span className="notification-date">
                      {t(facility.careLevel)} · {facility.traumatologyEnabled ? t('Traumatology') : t('No traumatology')}
                    </span>
                  </span>
                </button>
              </li>
            ))}
          </ul>
        </>
      )}
    </section>
  )
}
