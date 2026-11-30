import { addDays, format, isToday, isTomorrow, isYesterday, isThisYear, startOfDay } from 'date-fns'

// The backend sends two kinds of dates:
// - Points in time (created, edited, history, notes) as ISO strings in UTC ("...Z").
//   new Date() converts them to the browser's time zone.
// - Due dates as wall-clock time without a zone ("2026-11-02T09:30:00"). They are shown as they are.
//   Older backends sent them as an array [year, month(1-12), day, hour, minute, second, nanos].
export function fromApi(value) {
  if (!value) return null
  if (Array.isArray(value)) {
    const [year, month, day, hour = 0, minute = 0, second = 0] = value
    return new Date(year, month - 1, day, hour, minute, second)
  }
  return new Date(value)
}

// LocalDateTime expects local time without a zone suffix.
// Date.toJSON() would send UTC ("...Z") and shift the date.
export function toApi(date) {
  if (!date) return null
  return format(date, "yyyy-MM-dd'T'HH:mm:00")
}

export function formatDue(date) {
  if (!date) return null
  const time = format(date, 'HH:mm')
  if (isToday(date)) return `Today, ${time}`
  if (isTomorrow(date)) return `Tomorrow, ${time}`
  if (isYesterday(date)) return `Yesterday, ${time}`
  return format(date, isThisYear(date) ? 'MMM d, HH:mm' : 'MMM d yyyy, HH:mm')
}

export function formatShort(date) {
  if (!date) return null
  return format(date, isThisYear(date) ? 'MMM d' : 'MMM d yyyy')
}

// Overdue or due some time today: what the "What's due" badge counts.
export function dueByEndOfToday(date) {
  return date < addDays(startOfDay(new Date()), 1)
}
