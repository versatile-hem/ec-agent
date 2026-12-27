import { useMemo } from 'react'
import { HBars, LineChart } from '../charts/charts'
import { IncompleteBanner } from '../components/Banners'
import PageGate from '../components/PageGate'
import SetupChecklist from '../components/SetupChecklist'
import { ActionGroups, BoardKpi, Headline, MoneyDelta, MonthTable } from '../components/board/Board'
import { ChangePill, Section, StatusDot } from '../components/ui'
import { LockIcon } from '../components/Icons'
import { loadThresholds } from '../config/thresholds'
import { moneyCompact, monthLabel, monthShort, num, pct, money2 } from '../format'
import { productLink } from '../lib/links'
import {
  adsAboveContribution, adsPctOfSales, boardHeadline, boardRows, boardTotal, change, groupActions, moneyChange, feesPct, needsActionItems, netMargin, netRevenue, productsMissingCost,
  returnRate, rtoRate, statusFor, taxCreditsTotal, topBottom, topSkuShare, worstStatus,
  rangeMonths, trendSeriesPoints,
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

const SALES_SERIES = [{ key: 'sales', label: 'Sales', color: 'var(--chart-1)' }]
const MARGIN_SERIES = [
  { key: 'profit', label: 'Net profit', color: 'var(--pos)' },
  { key: 'ads', label: 'Ad spend', color: 'var(--chart-2)', dashed: true },
]

export default function CommandCenter() {
  const d = usePageData()
  const th = useMemo(() => loadThresholds(), [])
  // the range lives in the address (?range=fy), like the month and channel
  const rangeParam = useQueryParam('range')
  const range = RANGE_LABELS[rangeParam] ? rangeParam : '6m'
  const chartMonths = useMemo(() => rangeMonths(range, d.month), [range, d.month])
  const sparkMonths = useMemo(() => rangeMonths('6m', d.month), [d.month])
  // one call covers the table, the charts and the little trend lines on the tiles
  const from = [chartMonths[0], sparkMonths[0]].sort()[0]
  const to = [chartMonths.at(-1), sparkMonths.at(-1)].sort().at(-1)
  const trend = useTrend(from, to)
  const trendPts = useMemo(() => trendSeriesPoints(trend.rows, chartMonths, d.channel), [trend.rows, chartMonths, d.channel])
  const board = useMemo(() => boardRows(trend.rows, chartMonths, d.channel), [trend.rows, chartMonths, d.channel])
  const total = useMemo(() => boardTotal(board), [board])
  const spark = useMemo(() => {
    const pts = trendSeriesPoints(trend.rows, sparkMonths, d.channel)
    const rows = boardRows(trend.rows, sparkMonths, d.channel)
    return {
      sales: pts.map((p) => p.values.sales),
      profit: pts.map((p) => p.values.profit),
      ads: pts.map((p) => p.values.ads),
      margin: rows.map((r) => (r.has ? r.margin : null)),
      units: rows.map((r) => (r.has ? r.units : null)),
    }
  }, [trend.rows, sparkMonths, d.channel])

  const r = d.report
  const s = r?.summary
  const ps = d.prev?.summary
  const view = useMemo(() => {
    if (!r) return null
    const items = needsActionItems(r)
    const credits = taxCreditsTotal(r.listings, r.summary)
    const byCh = r.byChannel || {}
    const groups = groupActions(items)
    const top = topSkuShare(r)
    return {
      items,
      groups,
      adsBad: (r.listings || []).filter(adsAboveContribution).length,
      missingCost: productsMissingCost(r).length,
      top,
      credits,
      tb: topBottom(r.products, 5),
      channels: d.channel === 'ALL' ? Object.entries(byCh) : [[d.channel, byCh[d.channel] || s]],
      headline: boardHeadline({ s, ps, top, products: r.products, groups, complete: s?.complete }),
    }
  }, [r, d.channel, s, ps])

  return (
    <>
    <SetupChecklist hasData={d.has} />
    <PageGate data={d}>
      {r && s && view && (
        <>
          <IncompleteBanner report={r} />
          <Headline monthLabel={monthLabel(d.month)} lines={view.headline} />

          <div className="kpis board-kpis">
            <BoardKpi label="Net revenue" to="/app/sales/overview" value={moneyCompact(netRevenue(s))} delta={ps ? <MoneyDelta c={moneyChange(netRevenue(s), netRevenue(ps))} /> : null} spark={spark.sales} color="var(--chart-1)" info="What customers paid, without the GST inside the price. The line is sales for the last six months." />
            <BoardKpi label="Net profit" to="/app/finance/pnl" value={moneyCompact(s.profit)} tone={s.profit < 0 ? 'neg' : 'pos'} delta={ps ? <MoneyDelta c={moneyChange(s.profit, ps.profit)} /> : null} spark={spark.profit} color={s.profit < 0 ? 'var(--neg)' : 'var(--pos)'} info="What is really left after marketplace fees, GST, ads, product cost and expenses. When last month was tiny or a loss, the change is shown in rupees, not a percentage." />
            <BoardKpi label="Net margin" to="/app/finance/pnl" value={pct(netMargin(s))} tone={netMargin(s) < 0 ? 'neg' : ''} delta={ps ? <ChangePill change={change(netMargin(s), netMargin(ps), { mode: 'pts' })} /> : null} spark={spark.margin} color="var(--chart-3)" info="Profit as a share of net revenue. 10% means ₹10 left from every ₹100 sold." />
            <BoardKpi label="Ad spend" to="/app/marketing/ads" value={moneyCompact(s.ads)} delta={ps ? <MoneyDelta c={moneyChange(s.ads, ps.ads, { goodWhen: 'down' })} /> : null} sub={ps ? null : `${pct(adsPctOfSales(s))} of sales`} spark={spark.ads} color="var(--chart-2)" info={`What you paid for ads: ${pct(adsPctOfSales(s))} of sales this month.`} />
            <BoardKpi label="Units sold" to="/app/sales/product" value={num(s.netUnits)} delta={ps ? <MoneyDelta c={moneyChange(s.netUnits, ps.netUnits)} /> : null} spark={spark.units} color="var(--chart-1)" info="Items you really sold: sent out, minus the ones that came back." />
          </div>

          <Section
            title="Month by month"
            info="Every month with a report, and how each moved on the month before. Click a month to show it across the whole app. A month without a report says so, and is never counted as zero."
            actions={
              <div className="seg" role="group" aria-label="Months shown">
                {Object.entries(RANGE_LABELS).map(([key, label]) => (
                  <button key={key} type="button" aria-pressed={range === key} onClick={() => setQuery({ range: key === '6m' ? null : key })}>{label}</button>
                ))}
              </div>
            }
          >
            {trend.error ? (
              <div className="alert error" role="alert">Could not load the months: {trend.error}</div>
            ) : trend.loading ? (
              <div className="skeleton-block" style={{ height: 220 }} />
            ) : (
              <MonthTable rows={board} total={total} picked={d.month} onPick={d.setMonth} rangeLabel={RANGE_LABELS[range]} expected={chartMonths.length} />
            )}
          </Section>

          {!trend.loading && !trend.error && (
            <div className="two-col">
              <Section title="Sales" info="What customers paid each month, GST included. A month without a report is left blank.">
                <div className="card"><LineChart name="Sales" series={SALES_SERIES} points={trendPts.map((p) => ({ label: monthShort(p.month), values: { sales: p.values.sales } }))} /></div>
              </Section>
              <Section title="Profit and ad spend" info="Net profit against what you spent on ads, month by month. When the profit line dips under zero, the month made a loss.">
                <div className="card"><LineChart name="Profit and ad spend" series={MARGIN_SERIES} points={trendPts.map((p) => ({ label: monthShort(p.month), values: { profit: p.values.profit, ads: p.values.ads } }))} /></div>
              </Section>
            </div>
          )}

          <div className="two-col">
            <Section title="Needs action" info="The few problems behind the long list, with what each one costs. Fix opens the page where you can sort it out.">
              <ActionGroups groups={view.groups} />
            </Section>
            <Section title="Departments" info="One line per part of the business. Click a number to open it.">
              <div className="depts compact">
                <Dept title="Sales" to="/app/sales/overview" status={statusFor(view.top?.share, th.topSku)}>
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
              <p className="muted small soon"><LockIcon /> Coming soon: cash position and inventory.</p>
            </Section>
          </div>

          <div className="two-col">
            <Section title="Top 5 products" info={s.complete === false ? 'Most profit so far. Listings that are not mapped have no product cost yet, so these figures can still move.' : 'Products with the most profit this month. Click one to open it.'}>
              <HBars rows={view.tb.best.map((p) => ({ key: p.itemSku, label: p.itemSku, sub: `${num(p.unitsSold)} units`, value: p.profit, href: productLink('/app', p.itemSku) }))} />
            </Section>
            <Section title="Bottom 5 products" info="Products with the least profit, or the biggest loss, this month.">
              <HBars empty="Fewer than six products sold, so there is no separate bottom list." rows={view.tb.worst.map((p) => ({ key: p.itemSku, label: p.itemSku, sub: `${num(p.unitsSold)} units`, value: p.profit, href: productLink('/app', p.itemSku) }))} />
            </Section>
          </div>
        </>
      )}
    </PageGate>
    </>
  )
}
