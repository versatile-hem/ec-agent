// Flipkart auto-labels setup: four short steps. Each step saves as it goes, so it can be left and resumed.
import { useState } from 'react'
import { getLabelAgents, getLabelSettings } from '../../api'
import StepBoxes from '../../components/autolabel/StepBoxes'
import StepConnect from '../../components/autolabel/StepConnect'
import StepMode from '../../components/autolabel/StepMode'
import StepPrinter from '../../components/autolabel/StepPrinter'
import { firstOpenStep, setupSteps } from '../../autolabel/labelStatus'
import useLoad from '../../autolabel/useLoad'
import { link } from '../../site/route'

export default function LabelSetup({ profile }) {
  const settings = useLoad(getLabelSettings)
  const agents = useLoad(getLabelAgents)
  const [picked, setPicked] = useState(0)

  const ready = settings.data && agents.data
  // open at the first unfinished step until the seller picks one
  const step = picked || (ready ? firstOpenStep(settings.data, agents.data) : 0)
  const setStep = setPicked

  if (settings.error) return <div className="alert error" role="alert">{settings.error}</div>
  if (!ready) return <p className="muted">Loading…</p>

  const steps = setupSteps(settings.data, agents.data)
  // any save pins the step the seller is on, so the page never jumps ahead on its own
  const reload = async () => {
    setPicked((p) => p || step)
    await Promise.all([settings.reload(), agents.reload()])
  }
  const common = { settings: settings.data, reload, profile }

  return (
    <div className="al-setup">
      <p className="muted small"><a href={`#${link('/app/operations/automations')}`}>Automations</a> › Flipkart auto-labels</p>
      <ol className="al-steps" aria-label="Setup steps">
        {steps.map((s) => (
          <li key={s.id} className={`${step === s.id ? 'current' : ''} ${s.done ? 'done' : ''}`}>
            <button type="button" onClick={() => setStep(s.id)} aria-current={step === s.id ? 'step' : undefined}>
              <span className="al-n">{s.done ? '✓' : s.id}</span> {s.label}
            </button>
          </li>
        ))}
      </ol>
      {step === 1 && <StepConnect {...common} onNext={() => setStep(2)} />}
      {step === 2 && <StepBoxes {...common} onNext={() => setStep(3)} onBack={() => setStep(1)} />}
      {step === 3 && <StepPrinter {...common} onNext={() => setStep(4)} onBack={() => setStep(2)} />}
      {step === 4 && <StepMode {...common} agents={agents.data} onBack={() => setStep(3)} />}
    </div>
  )
}
