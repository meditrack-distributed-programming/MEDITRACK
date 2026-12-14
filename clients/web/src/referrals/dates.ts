/**
 * The search takes moments in UTC; the person picks calendar days. A day starts at midnight of the
 * device, so "from the 5th" is the start of the 5th and "to the 7th" runs up to the start of the 8th.
 */
export function dayStart(day: string): string | undefined {
  const date = new Date(`${day}T00:00:00`)
  return Number.isNaN(date.getTime()) ? undefined : date.toISOString()
}

export function dayEnd(day: string): string | undefined {
  const date = new Date(`${day}T00:00:00`)
  if (Number.isNaN(date.getTime())) return undefined
  date.setDate(date.getDate() + 1)
  return date.toISOString()
}
