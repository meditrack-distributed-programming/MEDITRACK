import { useLanguage } from '../i18n'

/** Active or inactive as a coloured label; the text is always there, the colour only helps. */
export function FacilityStatus({ active }: { active: boolean }) {
  const { t } = useLanguage()
  return <span className={`status status-${active ? 'active' : 'inactive'}`}>{t(active ? 'ACTIVE' : 'INACTIVE')}</span>
}
