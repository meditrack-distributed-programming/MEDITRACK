import { useId, useState, type InputHTMLAttributes, type ReactNode, type SelectHTMLAttributes, type TextareaHTMLAttributes } from 'react'
import logo from './assets/logo.svg'
import mark from './assets/mark.svg'
import { useLanguage } from './i18n'

export function Brand({ compact = false }: { compact?: boolean }) {
  return compact
    ? <img className="brand-mark" src={mark} alt="MediTrack" />
    : <img className="brand-logo" src={logo} alt="MediTrack" />
}

/** Initials of the person, shown in a circle when there is no photo. */
export function Avatar({ name }: { name: string }) {
  const initials = name.split(/\s+/).filter(Boolean).slice(0, 2).map((word) => word[0]).join('')
  return <span className="avatar" aria-hidden="true">{initials.toUpperCase()}</span>
}

export function LanguageSwitch() {
  const { language, setLanguage, t } = useLanguage()
  return (
    <div className="language" role="group" aria-label={t('Language')}>
      {(['en', 'es'] as const).map((code) => (
        <button
          key={code}
          type="button"
          aria-pressed={language === code}
          className={language === code ? 'active' : ''}
          onClick={() => setLanguage(code)}
        >
          {code.toUpperCase()}
        </button>
      ))}
    </div>
  )
}

export function Alert({ kind, children }: { kind: 'error' | 'info' | 'success'; children: ReactNode }) {
  return (
    <div className={`alert alert-${kind}`} role={kind === 'error' ? 'alert' : 'status'}>
      <span aria-hidden="true">{kind === 'success' ? '✓' : 'ⓘ'}</span>
      <span>{children}</span>
    </div>
  )
}

interface FieldProps extends InputHTMLAttributes<HTMLInputElement> {
  label: string
  helper?: string
  error?: string
  revealable?: boolean
}

export function Field({ label, helper, error, revealable, type = 'text', ...input }: FieldProps) {
  const { t } = useLanguage()
  const id = useId()
  const [revealed, setRevealed] = useState(false)
  const describedBy = [helper && `${id}-helper`, error && `${id}-error`].filter(Boolean).join(' ')
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      <div className={revealable ? 'password-row' : undefined}>
        <input
          id={id}
          type={revealable && revealed ? 'text' : type}
          aria-invalid={Boolean(error)}
          aria-describedby={describedBy || undefined}
          {...input}
        />
        {revealable && (
          <button
            type="button"
            className="reveal"
            aria-label={t(revealed ? 'Hide password' : 'Show password')}
            onClick={() => setRevealed(!revealed)}
          >
            {t(revealed ? 'Hide' : 'Show')}
          </button>
        )}
      </div>
      {helper && <div id={`${id}-helper`} className="helper">{helper}</div>}
      {error && (
        <div id={`${id}-error`} className="error-text">
          <span aria-hidden="true">ⓘ</span> {error}
        </div>
      )}
    </div>
  )
}

interface ChoiceProps {
  label: string
  helper?: string
  error?: string
}

function describe(id: string, { helper, error }: ChoiceProps) {
  return [helper && `${id}-helper`, error && `${id}-error`].filter(Boolean).join(' ') || undefined
}

function Notes({ id, helper, error }: ChoiceProps & { id: string }) {
  return (
    <>
      {helper && <div id={`${id}-helper`} className="helper">{helper}</div>}
      {error && (
        <div id={`${id}-error`} className="error-text">
          <span aria-hidden="true">ⓘ</span> {error}
        </div>
      )}
    </>
  )
}

/** A drop-down list with a visible label, styled like Field. */
export function SelectField({ label, helper, error, children, ...select }: ChoiceProps & SelectHTMLAttributes<HTMLSelectElement>) {
  const id = useId()
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      <select id={id} aria-invalid={Boolean(error)} aria-describedby={describe(id, { label, helper, error })} {...select}>
        {children}
      </select>
      <Notes id={id} helper={helper} error={error} label={label} />
    </div>
  )
}

/** A multi-line text box with a visible label, styled like Field. */
export function TextAreaField({ label, helper, error, ...area }: ChoiceProps & TextareaHTMLAttributes<HTMLTextAreaElement>) {
  const id = useId()
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      <textarea id={id} aria-invalid={Boolean(error)} aria-describedby={describe(id, { label, helper, error })} {...area} />
      <Notes id={id} helper={helper} error={error} label={label} />
    </div>
  )
}
