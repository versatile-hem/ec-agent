// GST reports: the monthly report is emailed by the server, so there is nothing to show here yet.
import { Section } from '../../components/ui'

export default function Gst() {
  return (
    <Section title="Monthly GST report" info="The server prepares last month's GST report and emails it on its own.">
      <div className="card">
        <p>The monthly GST email is configured on the server.</p>
        <p className="muted">It is sent on the 11th of each month, for the month before. There is no GST data to browse on this page yet, and nothing here is made up.</p>
      </div>
    </Section>
  )
}
