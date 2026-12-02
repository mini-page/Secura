/**
 * Unitto-inspired Date Calculator, Time Zone Converter, and BMI Calculator.
 * Operates 100% offline using standard ECMAScript Date & Intl APIs.
 */

export function calculateDateDifference(startIso, endIso) {
  const start = new Date(`${startIso}T00:00:00`);
  const end = new Date(`${endIso}T00:00:00`);
  if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime())) {
    return null;
  }

  const inverted = end < start;
  const from = inverted ? end : start;
  const to = inverted ? start : end;

  let years = to.getFullYear() - from.getFullYear();
  let months = to.getMonth() - from.getMonth();
  let days = to.getDate() - from.getDate();

  if (days < 0) {
    months -= 1;
    const prevMonthEnd = new Date(to.getFullYear(), to.getMonth(), 0);
    days += prevMonthEnd.getDate();
  }
  if (months < 0) {
    years -= 1;
    months += 12;
  }

  const diffMs = to.getTime() - from.getTime();
  const totalDays = Math.round(diffMs / 86400000);
  const weeks = Math.floor(totalDays / 7);
  const remDays = totalDays % 7;

  return {
    inverted,
    years,
    months,
    days,
    totalDays,
    weeks,
    remDays,
    totalHours: totalDays * 24,
    totalMinutes: totalDays * 1440
  };
}

export function addDateDuration(startIso, { years = 0, months = 0, weeks = 0, days = 0, subtract = false }) {
  const base = new Date(`${startIso}T00:00:00`);
  if (Number.isNaN(base.getTime())) return null;
  const sign = subtract ? -1 : 1;
  const target = new Date(base.getTime());
  target.setFullYear(target.getFullYear() + sign * Number(years || 0));
  target.setMonth(target.getMonth() + sign * Number(months || 0));
  target.setDate(target.getDate() + sign * (Number(weeks || 0) * 7 + Number(days || 0)));

  const yyyy = target.getFullYear();
  const mm = String(target.getMonth() + 1).padStart(2, "0");
  const dd = String(target.getDate()).padStart(2, "0");
  const weekday = new Intl.DateTimeFormat("en-US", { weekday: "long" }).format(target);
  return {
    iso: `${yyyy}-${mm}-${dd}`,
    weekday,
    formatted: new Intl.DateTimeFormat("en-US", { dateStyle: "full" }).format(target)
  };
}

export const POPULAR_TIME_ZONES = [
  { id: "UTC", label: "UTC (Coordinated)" },
  { id: "Asia/Kolkata", label: "New Delhi / Mumbai (IST)" },
  { id: "America/New_York", label: "New York (EST/EDT)" },
  { id: "America/Los_Angeles", label: "San Francisco (PST/PDT)" },
  { id: "Europe/London", label: "London (GMT/BST)" },
  { id: "Europe/Berlin", label: "Berlin / Zurich (CET)" },
  { id: "Asia/Dubai", label: "Dubai (GST)" },
  { id: "Asia/Singapore", label: "Singapore (SGT)" },
  { id: "Asia/Tokyo", label: "Tokyo (JST)" },
  { id: "Australia/Sydney", label: "Sydney (AEST/AEDT)" }
];

export function formatInTimeZone(dateObj, timeZone) {
  try {
    const timeStr = new Intl.DateTimeFormat("en-US", {
      timeZone,
      hour: "2-digit",
      minute: "2-digit",
      hour12: true
    }).format(dateObj);
    const dateStr = new Intl.DateTimeFormat("en-US", {
      timeZone,
      weekday: "short",
      month: "short",
      day: "numeric"
    }).format(dateObj);
    const offsetStr = new Intl.DateTimeFormat("en-US", {
      timeZone,
      timeZoneName: "shortOffset"
    })
      .formatToParts(dateObj)
      .find((p) => p.type === "timeZoneName")?.value || "";
    return { timeStr, dateStr, offsetStr };
  } catch {
    return { timeStr: "--:--", dateStr: "Invalid Zone", offsetStr: "" };
  }
}

export function calculateBmi({ system = "metric", heightCm = 175, weightKg = 70, heightFt = 5, heightIn = 9, weightLb = 154 }) {
  let meters = 0;
  let kg = 0;
  if (system === "metric") {
    meters = Number(heightCm) / 100;
    kg = Number(weightKg);
  } else {
    const totalInches = Number(heightFt) * 12 + Number(heightIn);
    meters = totalInches * 0.0254;
    kg = Number(weightLb) * 0.45359237;
  }
  if (!Number.isFinite(meters) || !Number.isFinite(kg) || meters <= 0 || kg <= 0) {
    return null;
  }
  const bmi = kg / (meters * meters);
  const minHealthyKg = 18.5 * meters * meters;
  const maxHealthyKg = 24.9 * meters * meters;

  let category = "Normal Weight";
  let color = "#10B981";
  if (bmi < 18.5) {
    category = "Underweight";
    color = "#F59E0B";
  } else if (bmi >= 25 && bmi < 30) {
    category = "Overweight";
    color = "#F59E0B";
  } else if (bmi >= 30) {
    category = "Obese";
    color = "#EF4444";
  }

  return {
    bmi: Number(bmi.toFixed(1)),
    category,
    color,
    healthyRangeKg: `${minHealthyKg.toFixed(1)} – ${maxHealthyKg.toFixed(1)} kg`,
    healthyRangeLb: `${(minHealthyKg / 0.45359237).toFixed(0)} – ${(maxHealthyKg / 0.45359237).toFixed(0)} lb`
  };
}
