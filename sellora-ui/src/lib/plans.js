// Plan prices and dates. Pure functions, so they can be unit-tested.
// The server decides who is entitled (GET /api/account/subscription); this file only words it and does the sums.

export const PRO_PRICE = 1999
export const GST_PERCENT = 18
export const TRIAL_DAYS = 15

/** What a customer pays in a month once GST is added: 1999 + 18% = 2358.82. */
export const priceWithGst = (price = PRO_PRICE, gst = GST_PERCENT) => Math.round(price * (1 + gst / 100) * 100) / 100

/** A date n months later. Jan 31 plus a month is Feb 28 (or 29), never March 3. */
export function addMonths(date, n) {
  const d = new Date(date)
  const day = d.getDate()
  d.setMonth(d.getMonth() + n)
  if (d.getDate() !== day) d.setDate(0)
  return d
}

/** Paid up to when, after adding months: from the end of the current period if it is still running, otherwise from today. */
export function nextPaidUntil(currentPaidUntil, now = new Date(), months = 1) {
  const from = currentPaidUntil && new Date(currentPaidUntil) > now ? new Date(currentPaidUntil) : new Date(now)
  return addMonths(from, months)
}

export const dayWord = (n) => `${n} day${n === 1 ? '' : 's'}`

export const fmtDate = (iso) =>
  iso ? new Date(iso).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' }) : '–'

/**
 * Plain words for the plan card and the banner.
 * tone: 'ok' (all fine), 'info' (trial running), 'warn' (ending soon) or 'bad' (ended).
 */
export function describePlan(sub) {
  if (!sub) return null
  const { plan, status, daysLeft } = sub
  if (plan === 'STAFF') return { name: 'Staff', tone: 'ok', headline: 'Staff account', detail: 'Not limited by a plan.', banner: null }
  if (plan === 'ENTERPRISE') {
    if (status === 'EXPIRED') return { name: 'Enterprise', tone: 'bad', headline: 'Enterprise plan ended', detail: `It ended on ${fmtDate(sub.paidUntil)}. Please get in touch to renew.`, banner: 'Your Enterprise plan has ended. You can still view and download your data. Get in touch to renew.' }
    return { name: 'Enterprise', tone: 'ok', headline: 'Enterprise plan', detail: sub.paidUntil ? `Covered until ${fmtDate(sub.paidUntil)}.` : 'Covered by your agreement with us.', banner: null }
  }
  if (plan === 'PRO') {
    if (status === 'EXPIRED') return { name: 'Pro', tone: 'bad', headline: 'Pro plan ended', detail: `It ended on ${fmtDate(sub.paidUntil)}. Your data is safe and you can still view and download it.`, banner: 'Your Pro plan has ended. You can still view and download your data. Renew to upload or change anything.' }
    const soon = daysLeft != null && daysLeft <= 5
    return {
      name: 'Pro', tone: soon ? 'warn' : 'ok', headline: 'Pro plan', detail: `Paid until ${fmtDate(sub.paidUntil)} (${dayWord(daysLeft)} left).`,
      banner: soon ? `Your Pro plan ends in ${dayWord(daysLeft)}. Renew to keep uploading and changing things.` : null,
    }
  }
  // free trial
  if (status === 'EXPIRED') return { name: 'Free trial', tone: 'bad', headline: 'Free trial ended', detail: `It ended on ${fmtDate(sub.trialEndsAt)}. Your data is safe and you can still view and download it.`, banner: 'Your free trial has ended. You can still view and download your data. Choose a plan to upload or change anything.' }
  const soon = daysLeft != null && daysLeft <= 5
  return {
    name: 'Free trial', tone: soon ? 'warn' : 'info', headline: 'Free trial', detail: `${dayWord(daysLeft)} left, until ${fmtDate(sub.trialEndsAt)}.`,
    banner: `Free trial: ${dayWord(daysLeft)} left.`,
  }
}
