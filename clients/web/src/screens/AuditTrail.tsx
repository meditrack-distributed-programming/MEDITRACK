import { useState, type FormEvent } from 'react'
import { ApiError } from '../api'
import { auditErrorMessage, isValidAuditId, searchAuditTrail, type AuditEntry, type AuditSearch } from '../audit/api'
import { useLanguage } from '../i18n'
import type { Session } from '../session'
import { Shell, type View } from '../Shell'

type Load =
  | { kind: 'idle' }
  | { kind: 'loading' }
  | { kind: 'ready'; search: AuditSearch; entries: AuditEntry[]; page: number; hasMore: boolean }
  | { kind: 'error'; message: string }

/**
 * "Audit trail": who did what to a referral and when, read from MS-09 in chronological order
 * (oldest first, like a story). Only for AUDITOR and ADMIN; it shows no clinical data because the
 * trail keeps none.
 */
export function AuditTrail({ session, onNavigate, onSignOut, onExpired }: {
  session: Session
  onNavigate: (view: View) => void
  onSignOut: () => void
  onExpired: () => void
}) {
  const { t, language } = useLanguage()
  const [by, setBy] = useState<AuditSearch['by']>('resource')
  const [value, setValue] = useState('')
  const [invalid, setInvalid] = useState(false)
  const [load, setLoad] = useState<Load>({ kind: 'idle' })

  const read = async (search: AuditSearch, page: number, before: AuditEntry[]) => {
    if (page === 0) setLoad({ kind: 'loading' })
    try {
      const found = await searchAuditTrail(session.token, search, page)
      setLoad({ kind: 'ready', search, entries: [...before, ...found.items], page, hasMore: found.hasMore })
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) onExpired()
      setLoad({ kind: 'error', message: auditErrorMessage(error) })
    }
  }

  const submit = (event: FormEvent) => {
    event.preventDefault()
    const search = { by, value: value.trim() }
    const ok = isValidAuditId(search.value)
    setInvalid(!ok)
    if (ok) void read(search, 0, [])
  }

  const time = (iso: string) =>
    new Intl.DateTimeFormat(language === 'es' ? 'es-EC' : 'en-US', { dateStyle: 'medium', timeStyle: 'medium' })
      .format(new Date(iso))

  return (
    <Shell session={session} view="audit" onNavigate={onNavigate} onSignOut={onSignOut}>
      <main className="profile-page">
        <div className="inbox-heading">
          <h1 id="audit-title">{t('Audit trail')}</h1>
        </div>
        <p className="profile-note">{t('Enter a referral id or a correlation id to see who did what and when.')}</p>
        <form className="audit-search" role="search" onSubmit={submit} noValidate>
          <div className="field">
            <label htmlFor="audit-by">{t('Search by')}</label>
            <select id="audit-by" value={by} onChange={(event) => setBy(event.target.value as AuditSearch['by'])}>
              <option value="resource">{t('Referral id')}</option>
              <option value="correlation">{t('Correlation id')}</option>
            </select>
          </div>
          <div className="field">
            <label htmlFor="audit-value">{t(by === 'resource' ? 'Referral id' : 'Correlation id')}</label>
            <input
              id="audit-value"
              value={value}
              maxLength={64}
              autoComplete="off"
              spellCheck={false}
              aria-invalid={invalid}
              aria-describedby={invalid ? 'audit-value-error' : undefined}
              onChange={(event) => setValue(event.target.value)}
            />
            {invalid && <span id="audit-value-error" className="error-text">{t('Use 1 to 64 letters, digits or hyphens')}</span>}
          </div>
          <button type="submit" className="btn btn-primary">{t('Search')}</button>
        </form>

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
        {load.kind === 'ready' && load.entries.length === 0 && (
          <div className="empty-state" role="status">
            <div className="icon" aria-hidden="true">⌕</div>
            <p>{t('No audit records for this search.')}</p>
          </div>
        )}
        {load.kind === 'ready' && load.entries.length > 0 && (
          <>
            <p className="result-count" role="status">
              {t('{count} records, oldest first', { count: String(load.entries.length) })}
            </p>
            <div className="audit-table-wrap">
              <table className="audit-table" aria-labelledby="audit-title">
                <thead>
                  <tr>
                    <th scope="col">{t('Time')}</th>
                    <th scope="col">{t('Action')}</th>
                    <th scope="col">{t('Actor')}</th>
                    <th scope="col">{t('Role')}</th>
                  </tr>
                </thead>
                <tbody>
                  {load.entries.map((entry) => (
                    <tr key={entry.eventId}>
                      <td><time dateTime={entry.occurredAt}>{time(entry.occurredAt)}</time></td>
                      <td>{t(entry.action)}</td>
                      <td><code>{entry.actorSubject}</code></td>
                      <td>{t(entry.actorRole)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            {load.hasMore && (
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => void read(load.search, load.page + 1, load.entries)}
              >
                {t('Load more')}
              </button>
            )}
          </>
        )}
      </main>
    </Shell>
  )
}
