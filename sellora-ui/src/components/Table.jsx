import { useMemo, useState } from 'react'
import { signClass } from '../format'
import { GLOSSARY } from '../glossary'
import InfoTip from './InfoTip'
import { EmptyState } from './Wedges'

/** Small sortable table. columns: [{ key, label, align, render(row) }] */
export default function Table({ columns, rows, defaultSort, rowKey, empty = 'No rows' }) {
  const [sort, setSort] = useState(defaultSort || null)

  const sorted = useMemo(() => {
    if (!sort) return rows
    const { key, dir } = sort
    return [...rows].sort((a, b) => {
      const x = a[key]
      const y = b[key]
      if (x == null && y == null) return 0
      if (x == null) return 1
      if (y == null) return -1
      const c = typeof x === 'number' && typeof y === 'number' ? x - y : String(x).localeCompare(String(y))
      return dir === 'asc' ? c : -c
    })
  }, [rows, sort])

  const toggle = (key) =>
    setSort((s) => (s && s.key === key ? { key, dir: s.dir === 'asc' ? 'desc' : 'asc' } : { key, dir: 'desc' }))

  return (
    <div className="table-wrap card flush">
      <table>
        <thead>
          <tr>
            {columns.map((c) => (
              <th key={c.key} className={c.align === 'left' ? 'left' : ''} onClick={() => toggle(c.key)}>
                {c.label}
                <InfoTip text={c.info ?? GLOSSARY[c.key]} label={c.label} />
                {sort && sort.key === c.key ? (sort.dir === 'asc' ? ' ▲' : ' ▼') : ''}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {sorted.length === 0 && (
            <tr>
              <td colSpan={columns.length} className="empty">
                <EmptyState title={empty} />
              </td>
            </tr>
          )}
          {sorted.map((r, i) => (
            <tr key={rowKey ? rowKey(r) : i}>
              {columns.map((c) => (
                <td key={c.key} className={`${c.align === 'left' ? 'left' : ''} ${signClass(c.render ? c.render(r) : r[c.key])}`.trim()}>
                  {c.render ? c.render(r) : r[c.key]}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
