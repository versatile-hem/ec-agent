import { monthNames } from '../format'

const THIS_YEAR = new Date().getFullYear()
const YEARS = Array.from({ length: 5 }, (_, i) => THIS_YEAR - 3 + i)

/** Month and year selectors. value and onChange use 'YYYY-MM'. Works the same in every browser. */
export default function MonthPicker({ value, onChange, label = 'Month' }) {
  const [y, m] = value.split('-')
  const years = YEARS.includes(Number(y)) ? YEARS : [...YEARS, Number(y)].sort()
  return (
    <div className="month-picker" role="group" aria-label={label}>
      <select aria-label={`${label}: month`} value={m} onChange={(e) => onChange(`${y}-${e.target.value}`)}>
        {monthNames.map((name, i) => (
          <option key={name} value={String(i + 1).padStart(2, '0')}>
            {name}
          </option>
        ))}
      </select>
      <select aria-label={`${label}: year`} value={y} onChange={(e) => onChange(`${e.target.value}-${m}`)}>
        {years.map((yr) => (
          <option key={yr} value={yr}>
            {yr}
          </option>
        ))}
      </select>
    </div>
  )
}
