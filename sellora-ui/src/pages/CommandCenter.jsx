import { useMemo } from 'react'
import { HBars, LineChart } from '../charts/charts'
import { IncompleteBanner } from '../components/Banners'
import { Channel } from '../components/Badges'
import PageGate from '../components/PageGate'
import { Kpi, Section, StatusDot } from '../components/ui'
import { LockIcon } from '../components/Icons'
import { loadThresholds } from '../config/thresholds'
import { moneyCompact, monthShort, num, pct, money2 } from '../format'
import { itemLink, productLink } from '../lib/links'
import {
  adsAboveContribution, adsPctOfSales, change, customerReturnRate, feesPct, needsActionItems, netMargin, netRevenue, productsMissingCost,
  returnRate, rtoRate, statusFor, taxCreditsTotal, topBottom, topSkuShare, worstStatus,
  financialYear, periodTotals, rangeMonths, trendSeriesPoints,
} from '../lib/metrics'
import { link, setQuery, useQueryParam } from '../site/route'
import { useTrend } from '../state/reports'
import { usePageData } from '../state/usePageData'

/** A department card: title (a link), a status dot and a few numbers, each a link to the page behind it. */
function Dept({ title, to, status, children, locked }) {
  return (
    <article className={`dept card ${locked ? 'locked' : ''}`}>
      <header>
        <a href={`#${link(to)}`}><h3>{title}</h3></a>
        {locked ? <LockIcon /> : <StatusDot status={status} />}
      </header>
      <div className="metrics">{children}</div>
    </article>
  )
}
const Metric = ({ label, value, to, sub }) => (
  <a className="metric" href={`#${link(to)}`}>
    <span className="muted">{label}</span>
    <b>{value}</b>
    {sub && <small className="muted">{sub}</small>}
  </a>
)

const RANGE_LABELS = { '6m': '6 months', fy: 'Financial year', '12m': '12 months' }
const TREND_SERIES = [
  { key: 'sales', label: 'Sales', color: 'var(--chart-1)' },
  { key: 'profit', label: 'Profit', color: 'var(--pos)' },
  { key: 'ads', label: 'Ad spend', color: 'var(--chart-2)', dashed: true },
]

export default function CommandCenter() {
  const d = usePageData()
  const th = useMemo(() => loadThresholds(), [])
  // the chart's range lives in the address (?range=fy), like the month and channel
  const rangeParam = useQueryParam('range')
  const range = RANGE_LABELS[rangeParam] ? rangeParam : '6m'
  const fy = financialYear(d.month)
  const chartMonths = useMemo(() => rangeMonths(range, d.month), [range, d.month])
  // one call covers the chart and the year-to-date cards
  const from = [chartMonths[0], fy.start].sort()[0]
  const to = [chartMonths.at(-1), fy.end].sort().at(-1)
  const trend = useTrend(from, to)
  const yearSoFar = useMemo(() => periodTotals(trend.rows, fy.start, d.month, d.channel), [trend.rows, fy.start, d.month, d.channel])
  const trendPts = useMemo(() => trendSeriesPoints(trend.rows, chartMonths, d.channel), [trend.rows, chartMonths, d.channel])

  const r = d.report
  const s = r?.summary
  const ps = d.prev?.summary
  const view = useMemo(() => {
    if (!r) return null
    const items = needsActionItems(r)
    const credits = taxCreditsTotal(r.listings)
    const byCh = r.byChannel || {}
    return {
      items,
      adsBad: (r.listings || []).filter(adsAboveContribution).length,
      missingCost: productsMissingCost(r).length,
      top: topSkuShare(r),
      credits,
      tb: topBottom(r.products, 5),
      channels: d.channel === 'ALL' ? Object.entries(byCh) : [[d.channel, byCh[d.channel] || s]],
    }
  }, [r, d.channel, s])

  return (
    <PageGate data={d}>
      {r && s && view && (
        <>
          <IncompleteBanner report={r} />

          <div className="kpis">
            <Kpi label="Net revenue" to="/app/sales/overview" value={moneyCompact(netRevenue(s))} change={ps ? change(netRevenue(s), netRevenue(ps)) : null} info="What customers paid, without the GST inside the price." />
            <Kpi label="Net profit" to="/app/finance/pnl" value={moneyCompact(s.profit)} tone={s.profit < 0 ? 'neg' : 'pos'} change={ps ? change(s.profit, ps.profit) : null} info="What is really left after marketplace fees, GST, ads, product cost and expenses." />
            <Kpi label="Net margin" to="/app/finance/pnl" value={pct(netMargin(s))} change={ps ? change(netMargin(s), netMargin(ps), { mode: 'pts' }) : null} info="Profit as a share of net revenue. 10% means ₹10 left from every ₹100 sold." />
            <Kpi label="Units sold" to="/app/sales/product" value={num(s.netUnits)} change={ps ? change(s.netUnits, ps.netUnits) : null} info="Items you really sold: sent out, minus the ones that came back." />
            <div className="kpi placeholder" title="Not set up yet">
              <div className="kpi-label">Cash position</div>
              <div className="kpi-value muted">Set up settlements</div>
              <div className="kpi-sub muted small">What the marketplaces owe you and what has arrived. Coming soon.</div>
            </div>
          </div>

          <Section
            title={`${fy.label} so far`}
            info="Added up from April to the month you picked, using only the months that have an uploaded report. Months without a report are not counted, so upload them to complete the year."
          >
            {trend.error ? null : trend.loading ? (
              <div className="skeleton-block" style={{ height: 96 }} />
            ) : yearSoFar.months === 0 ? (
              <p className="muted small">No uploaded reports between {monthShort(fy.start)} and {monthShort(d.month)} yet.</p>
            ) : (
              <div className="kpis">
                <Kpi label="Sales" to="/app/sales/overview" value={moneyCompact(yearSoFar.salesAmount)} sub={`${yearSoFar.months} of ${yearSoFar.expected} months have reports`} info="What customers paid since April, GST included." />
                <Kpi label="Net profit" to="/app/finance/pnl" value={moneyCompact(yearSoFar.profit)} tone={yearSoFar.profit < 0 ? 'neg' : 'pos'} sub={`${yearSoFar.months} of ${yearSoFar.expected} months have reports`} info="What is left after fees, GST, ads, product cost and expenses, added up month by month." />
                <Kpi label="Ad spend" to="/app/marketing/ads" value={moneyCompact(yearSoFar.ads)} sub={pct(adsPctOfSales(yearSoFar)) + ' of sales'} info="What you paid for ads since April." />
                <Kpi label="Net margin" to="/app/finance/pnl" value={pct(netMargin(yearSoFar))} sub="profit as a share of net revenue" info="Profit as a share of net revenue for the whole period. 10% means ₹10 left from every ₹100 sold." />
                <Kpi label="Units sold" to="/app/sales/product" value={num(yearSoFar.netUnits)} sub="after returns" info="Items you really sold since April: sent out, minus the ones that came back." />
              </div>
            )}
          </Section>

          <Section title="Departments" info="Each card shows how one part of the business is doing. Click a card or any number to open it.">
            <div className="depts">
              <Dept title="Sales" to="/app/sales/overview" status={statusFor(view.top?.share, th.topSku)}>
                <Metric label="Units sold" value={num(s.netUnits)} to="/app/sales/overview" />
                {view.channels.map(([c, v]) => (
                  <Metric key={c} label={`${c === 'FLIPKART' ? 'Flipkart' : 'Meesho'} revenue`} value={moneyCompact(netRevenue(v))} to="/app/sales/channel" />
                ))}
                <Metric label="Top product share" value={view.top ? pct(view.top.share) : '–'} sub={view.top?.sku} to="/app/sales/product" />
              </Dept>
              <Dept title="Marketing" to="/app/marketing/ads" status={worstStatus([statusFor(adsPctOfSales(s), th.adsPct), view.adsBad > 0 ? 'amber' : s.ads > 0 ? 'green' : 'na'])}>
                <Metric label="Ads as % of sales" value={pct(adsPctOfSales(s))} to="/app/marketing/ads" />
                <Metric label="Listings where ads cost more than they earn" value={num(view.adsBad)} to="/app/marketing/check" />
              </Dept>
              <Dept title="Operations" to="/app/operations/returns" status={statusFor(returnRate(s), th.returnRate)}>
                <Metric label="Return rate" value={pct(returnRate(s))} to="/app/operations/returns" />
                <Metric label="RTO (failed deliveries)" value={pct(rtoRate(r.listings))} to="/app/operations/returns" />
                <Metric label="Customer returns" value={pct(customerReturnRate(r.listings))} to="/app/operations/returns" />
              </Dept>
              <Dept title="Inventory" to="/app/inventory" locked>
                <Metric label="Stock, reorder, purchases" value="Set up" to="/app/inventory" sub="Coming soon" />
              </Dept>
              <Dept title="Finance" to="/app/finance/pnl" status={worstStatus([statusFor(netMargin(s), th.margin), s.complete === false ? 'amber' : 'green'])}>
                <Metric label="Marketplace fees & deductions" value={pct(feesPct(s, view.credits))} to="/app/finance/pnl" />
                <Metric label="Fixed cost per unit sold" value={s.fixedExpensePerNetUnit != null ? money2(s.fixedExpensePerNetUnit) : '–'} to="/app/finance/expenses" />
              </Dept>
              <Dept title="Catalogue" to="/app/catalogue/mapping" status={s.listingsUnmapped > 0 || view.missingCost > 0 ? 'amber' : 'green'}>
                <Metric label="Unmapped listings" value={num(s.listingsUnmapped)} to="/app/catalogue/mapping" />
                <Metric label="Products missing a cost price" value={num(view.missingCost)} to="/app/catalogue/products" />
              </Dept>
            </div>
          </Section>

          <div className="two-col">
            <Section title="Needs action" info="Listings that lose money, spend more on ads than they earn, or are not mapped. Biggest rupee impact first.">
              {view.items.length === 0 ? (
                <p className="muted">Nothing needs action this month.</p>
              ) : (
                <ul className="action-list">
                  {view.items.slice(0, 5).map((it) => (
                    <li key={it.key}>
                      <a href={`#${itemLink(it)}`}>
                        <span className="al-main"><Channel channel={it.channel} /> <b>{it.channelSku}</b><small className="muted">{it.reasons[0]}</small></span>
                        <span className="al-impact">{moneyCompact(it.impact)}</span>
                      </a>
                    </li>
                  ))}
                </ul>
              )}
              {view.items.length > 5 && <p className="muted small">{view.items.length - 5} more in the bell at the top right.</p>}
            </Section>

            <Section
              title="Sales, profit and ads"
              info="Month by month. Sales is what customers paid, GST included. Hover a month for the exact figures, and click a name to hide or show its line. A month without an uploaded report is left blank."
              actions={
                <div className="seg" role="group" aria-label="Months shown">
                  {Object.entries(RANGE_LABELS).map(([key, label]) => (
                    <button key={key} type="button" aria-pressed={range === key} onClick={() => setQuery({ range: key === '6m' ? null : key })}>{label}</button>
                  ))}
                </div>
              }
            >
              <div className="card">
                {trend.error
                  ? <div className="alert error" role="alert">Could not load the trend: {trend.error}</div>
                  : trend.loading
                    ? <div className="skeleton-block" style={{ height: 280 }} />
                    : (
                      <LineChart
                        name="Sales, profit and ad spend"
                        series={TREND_SERIES}
                        points={trendPts.map((p) => ({ label: monthShort(p.month), values: p.values }))}
                      />
                    )}
              </div>
            </Section>
          </div>

          <div className="two-col">
            <Section title="Top 5 products" info="Products with the most profit this month. Click one to open it.">
              <HBars rows={view.tb.best.map((p) => ({ key: p.itemSku, label: p.itemSku, sub: `${num(p.unitsSold)} units`, value: p.profit, href: productLink('/app', p.itemSku) }))} />
            </Section>
            <Section title="Bottom 5 products" info="Products with the least profit, or the biggest loss, this month.">
              <HBars empty="Fewer than six products sold, so there is no separate bottom list." rows={view.tb.worst.map((p) => ({ key: p.itemSku, label: p.itemSku, sub: `${num(p.unitsSold)} units`, value: p.profit, href: productLink('/app', p.itemSku) }))} />
            </Section>
          </div>
        </>
      )}
    </PageGate>
  )
}
