import Drawer from './Drawer'
import { SparkIcon } from './Icons'

const SAMPLE_QUESTIONS = [
  'Which listings lose money after ads?',
  'Why did my margin change since last month?',
  'Which product should I stop advertising?',
  'What should I reorder first?',
]

/** Right-side panel for the assistant. It is not switched on yet, so it says so and sends nothing. */
export default function AskPanel({ onClose }) {
  return (
    <Drawer title="Ask Tamqor" subtitle="Dubsar, your ledger scribe" onClose={onClose}>
      <div className="alert warn" role="note">
        <b>Coming soon.</b> Asking questions is not switched on yet. Nothing you type here is sent anywhere, and no answers are made up.
      </div>
      <label>
        Your question
        <textarea disabled rows={4} placeholder="Ask about your sales, profit or returns…" />
      </label>
      <button className="primary" disabled>
        <SparkIcon /> Ask
      </button>
      <h3>Questions Dubsar will be able to answer</h3>
      <ul className="plain-list muted">
        {SAMPLE_QUESTIONS.map((q) => (
          <li key={q}>{q}</li>
        ))}
      </ul>
    </Drawer>
  )
}
