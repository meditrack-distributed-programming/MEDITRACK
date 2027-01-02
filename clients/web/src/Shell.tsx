import { useEffect, useRef, useState, type ReactNode } from 'react'
import { canSeeAuditTrail, isOnlyAuditor } from './audit/permissions'
import { Avatar, Brand, LanguageSwitch } from './components'
import { canSeeFacilities } from './facilities/permissions'
import { useLanguage } from './i18n'
import { hasOwnProfile } from './patients/permissions'
import { referralRole } from './referrals/permissions'
import type { Session } from './session'
import { canSeePendingList } from './tracking/permissions'

export type View = 'referrals' | 'pending' | 'facilities' | 'inbox' | 'profile' | 'audit'

/**
 * The frame of every signed-in screen: side menu (a drawer on phones), the person, the language and
 * the question before signing out. The menu lists only what the roles of the person may use.
 */
export function Shell({ session, view, onNavigate, inboxUnread = 0, onSignOut, children }: {
  session: Session
  view: View
  onNavigate: (view: View) => void
  inboxUnread?: number
  onSignOut: () => void
  children: ReactNode
}) {
  const { t } = useLanguage()
  const [menuOpen, setMenuOpen] = useState(false)
  const [confirmingSignOut, setConfirmingSignOut] = useState(false)
  const cancelSignOut = useRef<HTMLButtonElement>(null)
  const displayName = session.name ?? session.username
  const role = session.roles[0]

  // Escape closes the sign-out question first, then the menu. It marks the key as handled so the
  // screen inside does not also close what it shows.
  useEffect(() => {
    const close = (event: KeyboardEvent) => {
      if (event.key !== 'Escape') return
      if (confirmingSignOut) setConfirmingSignOut(false)
      else if (menuOpen) setMenuOpen(false)
      else return
      event.preventDefault()
    }
    window.addEventListener('keydown', close, true)
    return () => window.removeEventListener('keydown', close, true)
  }, [menuOpen, confirmingSignOut])

  // The safe answer, Cancel, has the focus when the question opens
  useEffect(() => {
    if (confirmingSignOut) cancelSignOut.current?.focus()
  }, [confirmingSignOut])

  const entries: Array<{ view: View; icon: string; label: string }> = []
  if (referralRole(session.roles)) entries.push({ view: 'referrals', icon: '⇄', label: 'Referrals' })
  if (canSeePendingList(session.roles)) entries.push({ view: 'pending', icon: '⏱', label: 'Pending and overdue' })
  if (canSeeFacilities(session.roles)) entries.push({ view: 'facilities', icon: '⌂', label: 'Facilities' })
  // MS-06 keeps no notices for an auditor, so their menu has no inbox
  if (!isOnlyAuditor(session.roles)) entries.push({ view: 'inbox', icon: '✉', label: 'Inbox' })
  if (hasOwnProfile(session)) entries.push({ view: 'profile', icon: '☺', label: 'My profile' })
  if (canSeeAuditTrail(session.roles)) entries.push({ view: 'audit', icon: '☰', label: 'Audit trail' })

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
          {entries.map((entry) => (
            <button
              key={entry.view}
              type="button"
              className={`nav-link${entry.view === view ? ' active' : ''}`}
              aria-current={entry.view === view ? 'page' : undefined}
              onClick={() => {
                setMenuOpen(false)
                onNavigate(entry.view)
              }}
            >
              <span aria-hidden="true">{entry.icon}</span>
              <span className="nav-text">{t(entry.label)}</span>
              {entry.view === 'inbox' && inboxUnread > 0 && (
                <span className="count" aria-label={t('{count} unread', { count: String(inboxUnread) })}>{inboxUnread}</span>
              )}
            </button>
          ))}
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
        {children}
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
