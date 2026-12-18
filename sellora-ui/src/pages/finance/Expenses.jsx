// Expenses: fixed monthly costs (rent, salaries) and costs per unit sold (packing). Both go into the profit.
import { useCallback, useEffect, useMemo, useState } from 'react'
import { addExpense, copyExpenses, deleteExpense, getExpenses, updateExpense } from '../../api'
import { PlusIcon } from '../../components/Icons'
import { useToast } from '../../components/toastContext'
import { Banner, Kpi, Section, Skeleton } from '../../components/ui'
import { money, money2, monthLabel } from '../../format'
import { refreshReports } from '../../state/reports'
import { usePageData } from '../../state/usePageData'

const KINDS = {
  FIXED_MONTHLY: { title: 'Fixed every month', info: 'Costs you pay once a month whatever you sell, such as rent, salaries and software. They are shared across the units you sell.', hint: 'Rent, Salaries, Software…' },
  PER_UNIT: { title: 'Per unit sold', info: 'Costs you pay for each item you sell, such as packing material or a delivery fee you carry. Each is multiplied by the units sold.', hint: 'Packing, Tape, Label…' },
}
const SUGGESTIONS = { FIXED_MONTHLY: ['Rent', 'Salaries', 'Software', 'Electricity', 'Internet', 'Accountant'], PER_UNIT: ['Packing', 'Tape', 'Labels', 'Poly bag'] }

const blank = (kind) => ({ kind, category: '', amount: '', note: '' })

/** One add-or-edit line. */
function ExpenseForm({ draft, setDraft, onSave, onCancel, busy, saveLabel }) {
  const valid = draft.category.trim() !== '' && Number(draft.amount) > 0
  return (
    <form className="expense-form" method="post" onSubmit={(e) => { e.preventDefault(); if (valid && !busy) onSave() }}>
      <label>
        <span>What for</span>
        <input list={`sug-${draft.kind}`} value={draft.category} placeholder={KINDS[draft.kind].hint} onChange={(e) => setDraft({ ...draft, category: e.target.value })} required />
        <datalist id={`sug-${draft.kind}`}>{SUGGESTIONS[draft.kind].map((s) => <option key={s} value={s} />)}</datalist>
      </label>
      <label>
        <span>{draft.kind === 'PER_UNIT' ? 'Amount per unit (₹)' : 'Amount per month (₹)'}</span>
        <input type="number" min="0.01" step="any" value={draft.amount} onChange={(e) => setDraft({ ...draft, amount: e.target.value })} required />
      </label>
      <label className="grow">
        <span>Note (optional)</span>
        <input value={draft.note} onChange={(e) => setDraft({ ...draft, note: e.target.value })} />
      </label>
      <div className="expense-actions">
        <button type="button" onClick={onCancel} disabled={busy}>Cancel</button>
        <button type="submit" className="primary" disabled={!valid || busy}>{busy ? 'Saving…' : saveLabel}</button>
      </div>
    </form>
  )
}

function ExpenseTable({ kind, rows, month, onChanged }) {
  const toast = useToast()
  const [adding, setAdding] = useState(false)
  const [editing, setEditing] = useState(null) // expense id
  const [draft, setDraft] = useState(blank(kind))
  const [busy, setBusy] = useState(false)
  const [armed, setArmed] = useState(null) // id waiting for a second click to delete
  const total = rows.reduce((t, e) => t + Number(e.amount), 0)

  async function run(fn, done) {
    setBusy(true)
    try {
      await fn()
      toast.ok(done)
      setAdding(false)
      setEditing(null)
      onChanged()
    } catch (e) {
      toast.error(e.message)
    } finally {
      setBusy(false)
    }
  }
  const save = () => {
    const body = { kind, category: draft.category.trim(), amount: Number(draft.amount), note: draft.note.trim() }
    return editing
      ? run(() => updateExpense(editing, body), `Updated ${body.category}.`)
      : run(() => addExpense({ month, ...body }), `Added ${body.category}.`)
  }
  const edit = (e) => { setAdding(false); setEditing(e.id); setDraft({ kind, category: e.category, amount: String(e.amount), note: e.note || '' }) }
  const remove = (e) => {
    if (armed !== e.id) return setArmed(e.id)
    setArmed(null)
    return run(() => deleteExpense(e.id), `Deleted ${e.category}.`)
  }

  const meta = KINDS[kind]
  return (
    <Section
      title={meta.title}
      info={meta.info}
      actions={<button className="primary" onClick={() => { setEditing(null); setDraft(blank(kind)); setAdding(true) }}><PlusIcon /> Add</button>}
    >
      <div className="card flush">
        <div className="table-wrap">
          <table>
            <thead><tr><th className="left">What for</th><th>{kind === 'PER_UNIT' ? 'Per unit' : 'Per month'}</th><th className="left">Note</th><th aria-label="Actions" /></tr></thead>
            <tbody>
              {rows.map((e) => (
                editing === e.id
                  ? <tr key={e.id}><td colSpan={4}><ExpenseForm draft={draft} setDraft={setDraft} onSave={save} onCancel={() => setEditing(null)} busy={busy} saveLabel="Save" /></td></tr>
                  : (
                    <tr key={e.id}>
                      <td className="left"><b>{e.category}</b></td>
                      <td>{kind === 'PER_UNIT' ? money2(e.amount) : money(e.amount)}</td>
                      <td className="left muted">{e.note}</td>
                      <td className="row-actions">
                        <button onClick={() => edit(e)}>Edit</button>
                        <button className={armed === e.id ? 'danger' : 'ghost'} onClick={() => remove(e)} onBlur={() => setArmed(null)}>{armed === e.id ? 'Click again to delete' : 'Delete'}</button>
                      </td>
                    </tr>
                  )
              ))}
              {adding && <tr><td colSpan={4}><ExpenseForm draft={draft} setDraft={setDraft} onSave={save} onCancel={() => setAdding(false)} busy={busy} saveLabel="Add" /></td></tr>}
              {!rows.length && !adding && <tr><td colSpan={4} className="left muted">Nothing added for {monthLabel(month)} yet.</td></tr>}
            </tbody>
            {rows.length > 0 && (
              <tfoot><tr className="total-row"><td className="left">Total</td><td>{kind === 'PER_UNIT' ? money2(total) : money(total)}</td><td colSpan={2} /></tr></tfoot>
            )}
          </table>
        </div>
      </div>
    </Section>
  )
}

export default function Expenses() {
  const d = usePageData()
  const toast = useToast()
  const [rows, setRows] = useState(null)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  const load = useCallback(async () => {
    try {
      setRows(await getExpenses(d.month))
      setError('')
    } catch (e) {
      setError(e.message)
    }
  }, [d.month])
  useEffect(() => {
    // new month: show the loading state until its expenses arrive
    setRows(null) // eslint-disable-line react-hooks/set-state-in-effect
    load()
  }, [load])

  const changed = () => { load(); refreshReports() }
  const fixed = useMemo(() => (rows || []).filter((e) => e.kind === 'FIXED_MONTHLY'), [rows])
  const perUnit = useMemo(() => (rows || []).filter((e) => e.kind === 'PER_UNIT'), [rows])
  const s = d.full?.summary
  const fixedTotal = fixed.reduce((t, e) => t + Number(e.amount), 0)
  const perUnitTotal = perUnit.reduce((t, e) => t + Number(e.amount), 0)
  const netUnits = s?.netUnits || 0

  async function copyFromLast() {
    setBusy(true)
    try {
      const copied = await copyExpenses(d.prevMonth, d.month)
      toast.ok(`Copied ${copied.length} expenses from ${monthLabel(d.prevMonth)}.`)
      changed()
    } catch (e) {
      toast.error(e.message)
    } finally {
      setBusy(false)
    }
  }

  if (error) return <div className="alert error" role="alert">Could not load the expenses: {error}</div>
  if (!rows) return <Skeleton cards={3} rows={3} />

  return (
    <>
      {rows.length === 0 && (
        <Banner kind="warn" action={<button disabled={busy} onClick={copyFromLast}>Copy from {monthLabel(d.prevMonth)}</button>}>
          <b>No expenses for {monthLabel(d.month)}.</b> Profit does not include rent, salaries or packing until you add them. You can copy last month's and change what differs.
        </Banner>
      )}
      <div className="kpis">
        <Kpi label="Fixed costs this month" info="Everything in the fixed list below, added up." value={money(fixedTotal)} />
        <Kpi label="Fixed cost per unit sold" info="The fixed costs divided by the units you sold, so you can see how much of each sale they eat." value={s && netUnits > 0 ? money2(fixedTotal / netUnits) : '–'} sub={s && netUnits > 0 ? `over ${netUnits.toLocaleString('en-IN')} units` : 'Upload the month\'s reports to see this'} />
        <Kpi label="Per-unit costs" info="The per-unit list below, added up. This is the cost of one sale." value={money2(perUnitTotal)} />
        <Kpi label="All costs on one unit" info="Per-unit costs plus the fixed cost share of one unit." value={s && netUnits > 0 ? money2(perUnitTotal + fixedTotal / netUnits) : '–'} />
      </div>
      <ExpenseTable kind="FIXED_MONTHLY" rows={fixed} month={d.month} onChanged={changed} />
      <ExpenseTable kind="PER_UNIT" rows={perUnit} month={d.month} onChanged={changed} />
    </>
  )
}
