import { useMonths } from '../state/reports'
import DataTable from '../components/DataTable'
import { Channel } from '../components/Badges'
import PageGate from '../components/PageGate'
import Upload from '../components/pnl/Upload'
import { Section } from '../components/ui'
import { monthLabel, num } from '../format'
import { link } from '../site/route'
import { refreshReports } from '../state/reports'
import { usePageData } from '../state/usePageData'

const TYPE_NAMES = { SALES: 'P&L report', ADS: 'Ads report', CATALOG_PROFIT: 'Catalog profit report' }

/** The three monthly uploads, plus what has already been uploaded for the selected month. */
export default function UploadPage() {
  const d = usePageData()
  const { months } = useMonths()
  return (
    <>
      <Upload month={d.month} onMonthChange={d.setMonth} onUploaded={refreshReports} />
      <PageGate data={d} needData={false}>
        <Section title={`Uploaded for ${monthLabel(d.month)}`} info="The files already stored for this month. Uploading the same type again replaces it.">
          <DataTable
            search={false}
            rows={d.full?.uploads || []}
            rowKey={(u) => `${u.channel}|${u.reportType}`}
            empty="Nothing uploaded for this month yet"
            columns={[
              { key: 'channel', label: 'Channel', align: 'left', render: (u) => <Channel channel={u.channel} /> },
              { key: 'reportType', label: 'Report', align: 'left', render: (u) => TYPE_NAMES[u.reportType] || u.reportType },
              { key: 'fileName', label: 'File', align: 'left' },
              { key: 'rows', label: 'Rows', render: (u) => num(u.rows) },
              { key: 'uploadedAt', label: 'Uploaded', align: 'left', render: (u) => (u.uploadedAt ? new Date(u.uploadedAt).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' }) : '–') },
            ]}
          />
        </Section>
      </PageGate>
      {months.length > 0 && (
        <p className="muted small">
          Months with reports:{' '}
          {months.map((m, i) => (
            <span key={m}>{i > 0 && ' · '}<a href={`#${link('/app/upload', { month: m })}`}>{monthLabel(m)}</a></span>
          ))}
        </p>
      )}
    </>
  )
}
