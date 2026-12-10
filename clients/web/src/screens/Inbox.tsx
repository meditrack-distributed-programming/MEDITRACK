import { useCallback, useEffect, useRef, useState } from 'react'
import { ApiError, listNotices, markNoticeAsRead, type Notice } from '../api'
import { Avatar, Brand, LanguageSwitch } from '../components'
import { useLanguage } from '../i18n'
import type { Session } from '../session'

type Load = 'loading' | 'ready' | 'error' | 'offline'

export function Inbox({ session, onSignOut, onExpired }: {
  session: Session
  onSignOut: () => void
  onExpired: () => void
}) {
  const { t, language } = useLanguage()
  const [notices, setNotices] = useState<Notice[]>([])
  const [cursor, setCursor] = useState<string | null>(null)
  const [load, setLoad] = useState<Load>('loading')
  const [loadingMore, setLoadingMore] = useState(false)
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const [menuOpen, setMenuOpen] = useState(false)
  const [confirmingSignOut, setConfirmingSignOut] = useState(false)
  const cancelSignOut = useRef<HTMLButtonElement>(null)

  const failed = useCallback((error: unknown) => {
    const status = error instanceof ApiError ? error.status : 0
    if (status === 401) onExpired()
    return status === 0 ? 'offline' : 'error'
  }, [onExpired])

  const loadFirstPage = useCallback(async () => {
    setLoad('loading')
    try {
      const page = await listNotices(session.token)
      setNotices(page.items)
      setCursor(page.next_cursor)
      setLoad('ready')
    } catch (error) {
      setLoad(failed(error))
    }
  }, [session.token, failed])

  useEffect(() => {
    // Loads the inbox when the screen opens; the state changes after the request answers
    // oxlint-disable-next-line react-hooks/set-state-in-effect
    void loadFirstPage()
  }, [loadFirstPage])

  // Escape closes the sign-out question first, then the menu, then the open notice
  useEffect(() => {
    const close = (event: KeyboardEvent) => {
      if (event.key !== 'Escape') return
      if (confirmingSignOut) setConfirmingSignOut(false)
      else if (menuOpen) setMenuOpen(false)
      else setSelectedId(null)
    }
    window.addEventListener('keydown', close)
    return () => window.removeEventListener('keydown', close)
  }, [menuOpen, confirmingSignOut])

  // The safe answer, Cancel, has the focus when the question opens
  useEffect(() => {
    if (confirmingSignOut) cancelSignOut.current?.focus()
  }, [confirmingSignOut])

  async function loadMore() {
    setLoadingMore(true)
    try {
      const page = await listNotices(session.token, cursor)
      setNotices((current) => [...current, ...page.items])
      setCursor(page.next_cursor)
    } catch (error) {
      setLoad(failed(error))
    } finally {
      setLoadingMore(false)
    }
  }

  async function open(notice: Notice) {
    setSelectedId(notice.id)
    if (notice.read_at) return
    try {
      const updated = await markNoticeAsRead(session.token, notice.id)
      setNotices((current) => current.map((item) => (item.id === updated.id ? updated : item)))
    } catch (error) {
      // The notice stays unread; the person can still read it
      if (error instanceof ApiError && error.status === 401) onExpired()
    }
  }

  const format = new Intl.DateTimeFormat(language === 'es' ? 'es-EC' : 'en-US', {
    dateStyle: 'medium',
    timeStyle: 'short',
  })
  const selected = notices.find((notice) => notice.id === selectedId)
  const unread = notices.filter((notice) => !notice.read_at).length
  const displayName = session.name ?? session.username
  const role = session.roles[0]

  return (
    <div className="shell">
      <div className={`sidebar-overlay${menuOpen ? ' show' : ''}`} onClick={() => setMenuOpen(false)} />
      <aside id="sidebar" className={`sidebar${menuOpen ? ' open' : ''}`} aria-label={t('Main navigation')}>
        <div className="sidebar-top">
          <Brand />
          <button type="button" className="icon-button only-mobile" aria-label={t('Close menu')} onClick={() => setMenuOpen(false)}>
            ✕
          </button>
        </div>
        <nav className="sidebar-nav">
          <button type="button" className="nav-link active" aria-current="page" onClick={() => setMenuOpen(false)}>
            <span aria-hidden="true">✉</span>
            <span className="nav-text">{t('Inbox')}</span>
            {unread > 0 && <span className="count" aria-label={t('{count} unread', { count: String(unread) })}>{unread}</span>}
          </button>
        </nav>
        <div className="sidebar-bottom">
          <div className="profile">
            <Avatar name={displayName} />
            <div className="profile-text">
              <strong>{displayName}</strong>
              <span>@{session.username}</span>
            </div>
          </div>
          {role && <span className="role">{t(role)}</span>}
          <LanguageSwitch />
          <button type="button" className="btn btn-secondary full" onClick={() => setConfirmingSignOut(true)}>{t('Sign out')}</button>
        </div>
      </aside>

      <div className="workspace">
        <header className="mobile-bar">
          <button
            type="button"
            className="icon-button"
            aria-label={t('Menu')}
            aria-expanded={menuOpen}
            aria-controls="sidebar"
            onClick={() => setMenuOpen(true)}
          >
            ☰
          </button>
          <Brand compact />
          <Avatar name={displayName} />
        </header>

        <main className={`inbox-layout${selected ? ' has-selection' : ''}`}>
          <section className="inbox-list" aria-labelledby="inbox-title">
            <div className="inbox-heading">
              <h1 id="inbox-title">{t('Inbox')}</h1>
              {load === 'ready' && (
                <span className="inbox-summary">
                  {unread > 0 ? t('{count} unread', { count: String(unread) }) : t('All read')}
                </span>
              )}
            </div>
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
                    ? t('We could not load your notifications.')
                    : t("We can't reach MediTrack. Check your connection and try again.")}
                </p>
                <button className="btn btn-secondary" onClick={() => void loadFirstPage()}>{t('Try again')}</button>
              </div>
            )}
            {load === 'ready' && notices.length === 0 && (
              <div className="empty-state">
                <div className="icon" aria-hidden="true">✉</div>
                <strong>{t('You have no notifications yet')}</strong>
              </div>
            )}
            {load === 'ready' && notices.length > 0 && (
              <>
                <ul className="notices">
                  {notices.map((notice, index) => (
                    <li key={notice.id} style={{ animationDelay: `${Math.min(index, 8) * 40}ms` }}>
                      <button
                        type="button"
                        className={`notification${notice.read_at ? '' : ' unread'}${notice.id === selectedId ? ' selected' : ''}`}
                        aria-current={notice.id === selectedId}
                        onClick={() => void open(notice)}
                      >
                        <span className="notification-title">
                          {!notice.read_at && <span className="dot" aria-hidden="true" />}
                          {!notice.read_at && <span className="visually-hidden">{t('Unread')}: </span>}
                          {notice.title}
                        </span>
                        <span className="notification-preview">{notice.message}</span>
                        <span className="notification-date">{format.format(new Date(notice.created_at))}</span>
                      </button>
                    </li>
                  ))}
                </ul>
                {cursor && (
                  <div className="load-more">
                    <button className="btn btn-secondary full" disabled={loadingMore} onClick={() => void loadMore()}>
                      {loadingMore ? t('Loading...') : t('Load more')}
                    </button>
                  </div>
                )}
              </>
            )}
          </section>

          <section className="inbox-detail" aria-live="polite">
            {selected ? (
              <article className="detail-card" key={selected.id}>
                <div className="detail-actions">
                  <button type="button" className="link mobile-back" onClick={() => setSelectedId(null)}>
                    ← {t('Back')}
                  </button>
                  <button type="button" className="icon-button desktop-close" aria-label={t('Close')} onClick={() => setSelectedId(null)}>
                    ✕
                  </button>
                </div>
                <span className="detail-type">{t('Notifications')}</span>
                <h2>{selected.title}</h2>
                <div className="detail-date">{format.format(new Date(selected.created_at))}</div>
                <div className="detail-message">{selected.message}</div>
              </article>
            ) : (
              <div className="empty-state detail-placeholder">
                <div className="icon" aria-hidden="true">✉</div>
                <strong>{t('Select a notification')}</strong>
                <p>{t('Choose an item from your inbox to read its full message.')}</p>
              </div>
            )}
          </section>
        </main>
      </div>

      {confirmingSignOut && (
        <div className="dialog-backdrop" onClick={() => setConfirmingSignOut(false)}>
          <div
            className="dialog"
            role="alertdialog"
            aria-modal="true"
            aria-labelledby="sign-out-title"
            aria-describedby="sign-out-text"
            onClick={(event) => event.stopPropagation()}
          >
            <h2 id="sign-out-title">{t('Sign out?')}</h2>
            <p id="sign-out-text">{t('You will need to sign in again.')}</p>
            <div className="dialog-actions">
              <button type="button" ref={cancelSignOut} className="btn btn-secondary" onClick={() => setConfirmingSignOut(false)}>
                {t('Cancel')}
              </button>
              <button type="button" className="btn btn-primary" onClick={onSignOut}>{t('Sign out')}</button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
