// Inventory is locked for now. This page says what is coming, with no made-up stock numbers.
import { LockIcon } from '../../components/Icons'
import { Section } from '../../components/ui'
import { Wedges } from '../../components/Wedges'

const PLANNED = [
  ['Stock on hand', 'How many of each product you have right now, across your shelf and what is on its way.'],
  ['Reorder alerts', 'A warning before a best-seller runs out, based on how fast it sells.'],
  ['Purchases', 'What you ordered from suppliers, what arrived, and what it cost, so product costs update themselves.'],
]

export default function Inventory() {
  return (
    <>
      <div className="card locked-card">
        <Wedges />
        <h2><LockIcon /> Inventory is coming soon</h2>
        <p className="muted">Stock, reorder and purchases are not switched on yet. Nothing on this page is real data.</p>
      </div>
      <Section title="What it will do" info="These are plans, not features you can use today.">
        <div className="three-col">
          {PLANNED.map(([title, text]) => (
            <div key={title} className="card">
              <h3>{title}</h3>
              <p className="muted">{text}</p>
            </div>
          ))}
        </div>
      </Section>
    </>
  )
}
