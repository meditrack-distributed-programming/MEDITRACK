import { useLanguage } from '../i18n'
import { FacilityStatus } from './FacilityStatus'
import type { Facility } from './types'

/** One facility of the catalog. The administrator actions arrive with the forms of the next task. */
export function FacilityDetail({ facility, onClose }: { facility: Facility; onClose: () => void }) {
  const { t } = useLanguage()
  return (
    <article className="detail-card" key={facility.id}>
      <div className="detail-actions">
        <button type="button" className="link mobile-back" onClick={onClose}>← {t('Back')}</button>
        <button type="button" className="icon-button desktop-close" aria-label={t('Close')} onClick={onClose}>✕</button>
      </div>
      <span className="detail-type">{t('Facility')}</span>
      <h2>{facility.name}</h2>
      <div className="detail-date">
        <FacilityStatus active={facility.active} /> · {facility.id}
      </div>
      <dl className="facts">
        <div><dt>{t('Network')}</dt><dd>{facility.networkId}</dd></div>
        <div><dt>{t('Care level')}</dt><dd>{t(facility.careLevel)}</dd></div>
        <div><dt>{t('Traumatology')}</dt><dd>{facility.traumatologyEnabled ? t('Yes') : t('No')}</dd></div>
      </dl>
    </article>
  )
}
