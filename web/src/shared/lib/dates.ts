const formats = new Map<string, Intl.DateTimeFormat>();

/** Making a formatter is slow, and lists need the same few over and over. */
function format(name: string, timezone: string, options: Intl.DateTimeFormatOptions) {
  const key = `${name} ${timezone}`;
  let found = formats.get(key);
  if (!found) {
    found = new Intl.DateTimeFormat(name === "day-key" ? "en-CA" : undefined, {
      ...options,
      timeZone: timezone,
    });
    formats.set(key, found);
  }
  return found;
}

export function timeOf(iso: string, timezone: string): string {
  return format("time", timezone, { hour: "2-digit", minute: "2-digit" }).format(new Date(iso));
}

/** Without AM or PM, for where there is little room. */
export function shortTimeOf(iso: string, timezone: string): string {
  return format("time", timezone, { hour: "2-digit", minute: "2-digit" })
    .formatToParts(new Date(iso))
    .filter((it) => it.type !== "dayPeriod")
    .map((it) => it.value)
    .join("")
    .trim();
}

export function dateTimeOf(iso: string, timezone: string): string {
  return format("date-time", timezone, { dateStyle: "full", timeStyle: "short" }).format(
    new Date(iso),
  );
}

/** The time for today, and the date for longer ago. */
export function whenOf(iso: string, timezone: string, now = new Date()): string {
  return dayOf(iso, timezone) === dayOf(now.toISOString(), timezone)
    ? timeOf(iso, timezone)
    : format("date", timezone, { dateStyle: "medium" }).format(new Date(iso));
}

/** The calendar day in this time zone, as 2026-12-26. */
export function dayOf(iso: string, timezone: string): string {
  return format("day-key", timezone, {
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).format(new Date(iso));
}

export function dayLabel(day: string, timezone: string, now = new Date()): string {
  const yesterday = new Date(now.getTime() - 24 * 3_600_000);
  if (day === dayOf(now.toISOString(), timezone)) return "Today";
  if (day === dayOf(yesterday.toISOString(), timezone)) return "Yesterday";
  return format("day", "UTC", { dateStyle: "full" }).format(new Date(`${day}T12:00:00Z`));
}
