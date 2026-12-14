import { useLanguage } from '../i18n'
import type { ReferralStatus } from './types'

/** The status as a coloured label; the text is always there, the colour only helps. */
export function StatusBadge({ status }: { status: ReferralStatus }) {
  const { t } = useLanguage()
  return <span className={`status status-${status.toLowerCase()}`}>{t(status)}</span>
}
