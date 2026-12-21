import { setSampleMode, useSampleMode } from '../sample/sampleMode'
import { Banner } from './ui'

/** Shown above every page while sample figures are on, so nobody mistakes them for real numbers. */
export default function SampleBanner() {
  const on = useSampleMode()
  if (!on) return null
  return (
    <div className="plan-banner">
      <Banner kind="warn" action={<button type="button" className="small" onClick={() => setSampleMode(false)}>Back to my data</button>}>
        <b>Sample data.</b> These figures are made up so you can look around. Sales, Marketing, Operations, Finance P&amp;L and the Command Center show them; Products, SKU mapping, Expenses and Upload always show your own.
      </Banner>
    </div>
  )
}
