// Marketing: what ads cost, and which listings lose money because of them.
import { useMemo, useState } from 'react'
import { HBars, SplitBar } from '../../charts/charts'
import { IncompleteBanner } from '../../components/Banners'
import { Channel } from '../../components/Badges'
import DataTable from '../../components/DataTable'
import PageGate from '../../components/PageGate'
import { Banner, Kpi, Section } from '../../components/ui'
import { money, num, pct } from '../../format'
import { adsAboveContribution, adsPctOfSales, change, contribution } from '../../lib/metrics'
import { link, useQueryParam } from '../../site/route'
import { usePageData } from '../../state/usePageData'

const ratio = (a, b) => (b > 0 ? a / b : null)
const roas = (sales, ads) => (ads > 0 ? sales / ads : null)
const times = (v) => (v == null ? '–' : `${v.toFixed(1)}×`)

export function AdsOverview() {
  const d = usePageData()
  const r = d.report
  const s = r?.summary
  const p = d.prev?.summary

  const withAds = useMemo(() => (r?.listings || []).filter((l) => l.ads > 0), [r])
  const bad = useMemo(() => withAds.filter(adsAboveContribution), [withAds])
  const byChannel = useMemo(
    () => Object.entries(d.full?.byChannel || {}).filter(([c]) => d.channel === 'ALL' || c === d.channel).map(([channel, v]) => ({ channel, ...v })),
    [d],
  )
  const spenders = useMemo(() => [...withAds].sort((a, b) => b.ads - a.ads).slice(0, 8), [withAds])

  const cols = [
    { key: 'channel', label: 'Channel', align: 'left', render: (c) => <Channel channel={c.channel} /> },
    { key: 'ads', label: 'Ads', render: (c) => money(c.ads) },
    { key: 'salesAmount', label: 'Sales', render: (c) => money(c.salesAmount) },
    { key: 'pct', label: 'Ads % of sales', info: 'Ads divided by sales.', render: (c) => pct(adsPctOfSales(c) == null ? null : adsPctOfSales(c)), sortValue: (c) => adsPctOfSales(c) },
    { key: 'roas', label: 'Sales per ₹1 of ads', info: 'Sales divided by ads. 10× means ₹10 sold for every ₹1 of ads.', render: (c) => times(roas(c.salesAmount, c.ads)), sortValue: (c) => roas(c.salesAmount, c.ads) },
    { key: 'bad', label: 'Listings losing to ads', render: (c) => num(withAds.filter((l) => l.channel === c.channel && adsAboveContribution(l)).length), sortValue: (c) => withAds.filter((l) => l.channel === c.channel && adsAboveContribution(l)).length },
  ]

  return (
    <PageGate data={d}>
      {r && s && (
        <>
          <IncompleteBanner report={r} />
          <div className="kpis">
            <Kpi label="Ads spend" info="What you spent on marketplace ads, without the GST on the ads." value={money(s.ads)} change={p ? change(s.ads, p.ads, { goodWhen: 'down' }) : null} />
            <Kpi label="Ads as % of sales" info="Ads divided by sales. Lower is better." value={pct(adsPctOfSales(s))} change={p ? change(adsPctOfSales(s), adsPctOfSales(p), { mode: 'pts', goodWhen: 'down' }) : null} />
            <Kpi label="Sales per ₹1 of ads" info="Sales divided by ads. 10× means ₹10 sold for every ₹1 of ads." value={times(roas(s.salesAmount, s.ads))} change={p ? change(roas(s.salesAmount, s.ads), roas(p.salesAmount, p.ads)) : null} />
            <Kpi label="Listings with ads" info="Listings that had any ad spend this month." value={num(withAds.length)} />
            <Kpi label="Listings losing to ads" info="Listings where the ads cost more than the listing earns before ads. Open the check to see them." value={num(bad.length)} tone={bad.length ? 'neg' : ''} to={link('/app/marketing/check')} />
          </div>

          {bad.length > 0 && (
            <Banner kind="warn" action={<a className="btn" href={`#${link('/app/marketing/check')}`}>Open the check</a>}>
              <b>{bad.length} listings spend more on ads than they earn.</b> Together that is {money(bad.reduce((t, l) => t + (l.ads - contribution(l)), 0))} of ads above what those listings make.
            </Banner>
          )}

          <div className="two-col">
            <Section title="Ads by channel" info="Where the ad money went.">
              <div className="card">
                <SplitBar parts={byChannel.map((c) => ({ label: c.channel === 'FLIPKART' ? 'Flipkart' : 'Meesho', value: c.ads }))} />
              </div>
            </Section>
            <Section title="Biggest ad spends" info="The listings that took the most ad money this month.">
              <div className="card">
                <HBars empty="No ads were run this month." rows={spenders.map((l) => ({ key: `${l.channel}|${l.channelSku}`, label: l.channelSku, sub: l.channel === 'FLIPKART' ? 'Flipkart' : 'Meesho', value: l.ads, href: link('/app/marketing/check', { q: l.channelSku }) }))} />
              </div>
            </Section>
          </div>

          <Section title="By channel" info="Ad spend and its return for each marketplace.">
            <DataTable columns={cols} rows={byChannel} rowKey={(c) => c.channel} search={false} exportName={`ads-by-channel-${d.month}`} empty="No channel has data" />
          </Section>
        </>
      )}
    </PageGate>
  )
}

export function AdsCheck() {
  const d = usePageData()
  const r = d.report
  const q = useQueryParam('q')
  const [onlyBad, setOnlyBad] = useState(false)

  const rows = useMemo(
    () => (r?.listings || []).filter((l) => l.ads > 0).map((l) => ({ ...l, contrib: contribution(l), over: l.ads - contribution(l), bad: adsAboveContribution(l) })),
    [r],
  )
  const shown = onlyBad ? rows.filter((l) => l.bad) : rows
  const badCount = rows.filter((l) => l.bad).length

  const cols = [
    { key: 'channel', label: 'Channel', align: 'left', render: (l) => <Channel channel={l.channel} /> },
    { key: 'channelSku', label: 'Listing', align: 'left', render: (l) => <span className="two-line"><b>{l.channelSku}</b><small className="muted trunc">{l.title}</small></span> },
    { key: 'ads', label: 'Ads', render: (l) => money(l.ads) },
    { key: 'contrib', label: 'Earned before ads', info: 'Settlement, minus the GST, product cost, return loss and per-unit costs. This is what the listing makes before you pay for ads.', render: (l) => money(l.contrib) },
    { key: 'over', label: 'Ads above earnings', info: 'Ads minus what the listing earned before ads. Above zero means the ads cost more than the listing makes.', render: (l) => (l.over > 0 ? <b className="neg">{money(l.over)}</b> : <span className="muted">–</span>), sortValue: (l) => l.over, csv: (l) => l.over },
    { key: 'profit', label: 'Profit', render: (l) => <b>{money(l.profit)}</b> },
    { key: 'pct', label: 'Ads % of sales', render: (l) => pct(ratio(l.ads, l.salesAmount) == null ? null : ratio(l.ads, l.salesAmount) * 100), sortValue: (l) => ratio(l.ads, l.salesAmount) },
    { key: 'roas', label: 'Sales per ₹1', render: (l) => times(roas(l.salesAmount, l.ads)), sortValue: (l) => roas(l.salesAmount, l.ads) },
    { key: 'flag', label: 'Verdict', align: 'left', render: (l) => (l.bad ? <span className="chip neg">Ads losing money</span> : <span className="chip">Ads pay for themselves</span>), sortValue: (l) => (l.bad ? 1 : 0), csv: (l) => (l.bad ? 'Ads above contribution' : 'OK') },
  ]

  return (
    <PageGate data={d}>
      {r && (
        <>
          <IncompleteBanner report={r} />
          <Banner kind={badCount ? 'warn' : 'ok'}>
            {badCount
              ? <><b>{badCount} of {rows.length} listings with ads spend more on ads than they earn.</b> Pause or cut the budget on these, or raise the price, and your profit rises by the amount in the red column.</>
              : <>None of the {rows.length} listings with ads spend more than they earn.</>}
          </Banner>
          <Section title="Listings with ads" info="Every listing that had ad spend this month, with what it earns before ads.">
            <DataTable
              key={`${d.month}${d.channel}${q}`}
              columns={cols}
              rows={shown}
              rowKey={(l) => `${l.channel}|${l.channelSku}`}
              defaultSort={{ key: 'over', dir: 'desc' }}
              initialSearch={q}
              searchText={(l) => `${l.channel} ${l.channelSku} ${l.title}`}
              exportName={`ads-check-${d.month}`}
              empty="No listing had ad spend this month"
              maxHeight={640}
              toolbar={<label className="check"><input type="checkbox" checked={onlyBad} onChange={(e) => setOnlyBad(e.target.checked)} /> <span>Only the ones losing money</span></label>}
            />
          </Section>
        </>
      )}
    </PageGate>
  )
}
