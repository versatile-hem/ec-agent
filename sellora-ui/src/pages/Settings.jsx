// Settings: when each status dot on the Command Center turns amber or red. Saved in this browser only.
import { useState } from 'react'
import { useToast } from '../components/toastContext'
import { Section } from '../components/ui'
import { DEFAULT_THRESHOLDS, loadThresholds, resetThresholds, saveThresholds } from '../config/thresholds'
import { roleOf } from '../config/roles'

const asText = (v) => (Number.isFinite(v) ? String(v) : '')

export default function Settings({ profile }) {
  const toast = useToast()
  const [values, setValues] = useState(() => {
    const t = loadThresholds()
    return Object.fromEntries(Object.entries(t).map(([k, r]) => [k, { amber: asText(r.amber), red: asText(r.red) }]))
  })

  const set = (key, field, v) => setValues({ ...values, [key]: { ...values[key], [field]: v } })
  const parsed = (key) => ({ amber: Number(values[key].amber), red: values[key].red === '' ? Infinity : Number(values[key].red) })
  const problem = (key) => {
    const { amber, red } = parsed(key)
    if (!Number.isFinite(amber) || values[key].amber === '') return 'Enter a number for amber.'
    if (Number.isNaN(red)) return 'Red must be a number, or empty for never.'
    const worse = DEFAULT_THRESHOLDS[key].higherIsWorse
    if (worse && red < amber) return 'Red should be at or above amber.'
    if (!worse && red > amber) return 'Red should be at or below amber.'
    return ''
  }
  const invalid = Object.keys(values).some(problem)

  function save() {
    saveThresholds(Object.fromEntries(Object.keys(values).map((k) => [k, { ...DEFAULT_THRESHOLDS[k], ...parsed(k) }])))
    toast.ok('Saved. The Command Center uses these from now on.')
  }
  function reset() {
    resetThresholds()
    setValues(Object.fromEntries(Object.entries(DEFAULT_THRESHOLDS).map(([k, r]) => [k, { amber: asText(r.amber), red: asText(r.red) }])))
    toast.ok('Back to the standard limits.')
  }

  return (
    <>
      <Section title="Status limits" info="The coloured dots on the Command Center. Green is fine, amber needs a look, red needs action.">
        <div className="card">
          <p className="muted small">These are saved in this browser only. Another browser or device has its own.</p>
          <div className="table-wrap">
            <table>
              <thead><tr><th className="left">Figure</th><th>Amber from</th><th>Red from</th></tr></thead>
              <tbody>
                {Object.entries(DEFAULT_THRESHOLDS).map(([key, rule]) => (
                  <tr key={key}>
                    <td className="left"><b>{rule.label}</b><div className="muted small">{rule.higherIsWorse ? 'Higher is worse' : 'Lower is worse'}</div>{problem(key) && <div className="neg small" role="alert">{problem(key)}</div>}</td>
                    <td><input className="qty" type="number" step="any" aria-label={`${rule.label}, amber`} value={values[key].amber} onChange={(e) => set(key, 'amber', e.target.value)} /></td>
                    <td><input className="qty" type="number" step="any" placeholder="never" aria-label={`${rule.label}, red`} value={values[key].red} onChange={(e) => set(key, 'red', e.target.value)} /></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <div className="expense-actions">
            <button onClick={reset}>Back to standard limits</button>
            <button className="primary" onClick={save} disabled={invalid}>Save</button>
          </div>
        </div>
      </Section>
      <Section title="Your access" info="What this account may open.">
        <div className="card">
          <p>You are signed in as <b>{roleOf(profile)}</b>, who can open every page.</p>
          <p className="muted small">Accountant and packer access are planned. The menu already knows which pages each one would see.</p>
        </div>
      </Section>
    </>
  )
}
