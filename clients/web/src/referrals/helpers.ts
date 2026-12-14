import { useLanguage } from '../i18n'
import type { Facility } from './types'

/** Date and time in the language of the person. */
export function useDateFormat() {
  const { language } = useLanguage()
  const format = new Intl.DateTimeFormat(language === 'es' ? 'es-EC' : 'en-US', { dateStyle: 'medium', timeStyle: 'short' })
  return (moment: string) => format.format(new Date(moment))
}

/**
 * The name of a facility for the screens. MS-03 only keeps ids, so the names come from MS-02; if the
 * catalog does not answer, or the facility is not in it, the id is shown instead.
 */
export function facilityNamer(facilities: Facility[]) {
  const names = new Map(facilities.map((facility) => [facility.id, facility.name]))
  return (id: string) => names.get(id) ?? id
}

/** Facilities a referral can be sent to: active, with traumatology, and not the origin itself. */
export function destinationsFor(facilities: Facility[], originFacilityId: string | null) {
  return facilities.filter((facility) => facility.active && facility.traumatologyEnabled && facility.id !== originFacilityId)
}
