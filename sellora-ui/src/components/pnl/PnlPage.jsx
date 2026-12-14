import { useState } from 'react'
import Report from './Report'
import Upload from './Upload'

/** Monthly profit and loss: upload the channel reports, then read the report. */
export default function PnlPage({ month, onMonthChange, refreshKey, onChanged }) {
  const [tab, setTab] = useState('upload')

  return (
    <>
      <div className="tabs">
        <button className={tab === 'upload' ? 'active' : ''} onClick={() => setTab('upload')}>
          Upload reports
        </button>
        <button className={tab === 'report' ? 'active' : ''} onClick={() => setTab('report')}>
          Report
        </button>
      </div>
      {tab === 'upload' ? <Upload month={month} onMonthChange={onMonthChange} onUploaded={onChanged} /> : <Report month={month} refreshKey={refreshKey} onChanged={onChanged} />}
    </>
  )
}
