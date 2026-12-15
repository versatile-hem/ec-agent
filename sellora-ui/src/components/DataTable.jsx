import { useMemo, useState } from 'react'
import { signClass } from '../format'
import { GLOSSARY } from '../glossary'
import { DownloadIcon, SearchIcon } from './Icons'
import InfoTip from './InfoTip'
import { EmptyState } from './Wedges'

const csvCell = (v) => {
  if (v == null) return ''
  const s = String(v)
  return /[",\n\r]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s
}

/**
 * Table with a sticky header, click-to-sort headers, a search box and a CSV export of what is showing.
 * columns: [{ key, label, align: 'left', render(row), sortValue(row), csv(row), info, tone(row) }]
 * Numbers line up on the right; a formatted amount that starts with "-" shows red.
 */
export default function DataTable({
  columns, rows, rowKey, defaultSort, empty = 'Nothing here yet', emptyText, search = true, initialSearch = '', searchText,
  exportName, toolbar, onRowClick, maxHeight, totals,
}) {
  const [query, setQuery] = useState(initialSearch)
  const [sort, setSort] = useState(defaultSort || null)

  const value = (c, r) => (c.sortValue ? c.sortValue(r) : r[c.key])

  const shown = useMemo(() => {
    const needle = query.trim().toLowerCase()
    let list = rows
    if (needle) {
      list = rows.filter((r) => {
        const hay = searchText ? searchText(r) : columns.map((c) => value(c, r)).filter((v) => typeof v === 'string' || typeof v === 'number').join(' ')
        return String(hay).toLowerCase().includes(needle)
      })
    }
    if (sort) {
      const col = columns.find((c) => c.key === sort.key)
      if (col) {
        list = [...list].sort((a, b) => {
          const x = value(col, a)
          const y = value(col, b)
          if (x == null && y == null) return 0
          if (x == null) return 1
          if (y == null) return -1
          const c = typeof x === 'number' && typeof y === 'number' ? x - y : String(x).localeCompare(String(y))
          return sort.dir === 'asc' ? c : -c
        })
      }
    }
    return list
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [rows, columns, query, sort, searchText])

  const toggle = (key, align) => setSort((s) => (s && s.key === key ? { key, dir: s.dir === 'asc' ? 'desc' : 'asc' } : { key, dir: align === 'left' ? 'asc' : 'desc' }))

  function exportCsv() {
    const head = columns.map((c) => csvCell(c.label)).join(',')
    const body = shown.map((r) => columns.map((c) => csvCell(c.csv ? c.csv(r) : value(c, r))).join(','))
    const blob = new Blob(['﻿' + [head, ...body].join('\r\n')], { type: 'text/csv;charset=utf-8' })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `${exportName || 'tamqor-table'}.csv`
    a.click()
    URL.revokeObjectURL(url)
  }

  const foot = totals ? totals(shown) : null

  return (
    <div className="data-table">
      {(search || exportName || toolbar) && (
        <div className="table-tools">
          {search && (
            <label className="searchbox">
              <SearchIcon />
              <input type="search" value={query} placeholder="Search this table" aria-label="Search this table" onChange={(e) => setQuery(e.target.value)} />
            </label>
          )}
          {toolbar}
          <span className="muted small tools-count">
            {shown.length === rows.length ? `${rows.length} rows` : `${shown.length} of ${rows.length} rows`}
          </span>
          {exportName && (
            <button onClick={exportCsv} disabled={shown.length === 0} title="Download what is showing as a CSV file">
              <DownloadIcon /> Export CSV
            </button>
          )}
        </div>
      )}
      <div className="table-wrap card flush" style={maxHeight ? { maxHeight } : undefined}>
        <table>
          <thead>
            <tr>
              {columns.map((c) => (
                <th key={c.key} className={c.align === 'left' ? 'left' : ''} aria-sort={sort?.key === c.key ? (sort.dir === 'asc' ? 'ascending' : 'descending') : 'none'} onClick={() => toggle(c.key, c.align)}>
                  {c.label}
                  <InfoTip text={c.info ?? GLOSSARY[c.key]} label={c.label} />
                  {sort && sort.key === c.key ? (sort.dir === 'asc' ? ' ▲' : ' ▼') : ''}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {shown.length === 0 && (
              <tr>
                <td colSpan={columns.length} className="empty">
                  <EmptyState title={query ? 'No rows match your search' : empty} text={query ? undefined : emptyText} />
                </td>
              </tr>
            )}
            {shown.map((r, i) => (
              <tr key={rowKey ? rowKey(r) : i} className={onRowClick ? 'clickable' : ''} onClick={onRowClick ? () => onRowClick(r) : undefined}>
                {columns.map((c) => {
                  const out = c.render ? c.render(r) : r[c.key]
                  const t = c.tone ? c.tone(r) : signClass(out)
                  return (
                    <td key={c.key} className={`${c.align === 'left' ? 'left' : ''} ${t}`.trim()}>
                      {out}
                    </td>
                  )
                })}
              </tr>
            ))}
          </tbody>
          {foot && shown.length > 0 && (
            <tfoot>
              <tr>
                {columns.map((c) => (
                  <td key={c.key} className={`${c.align === 'left' ? 'left' : ''} ${signClass(foot[c.key])}`.trim()}>
                    {foot[c.key] ?? ''}
                  </td>
                ))}
              </tr>
            </tfoot>
          )}
        </table>
      </div>
    </div>
  )
}
