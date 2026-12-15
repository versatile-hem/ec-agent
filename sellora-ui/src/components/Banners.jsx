import { link } from '../site/route'
import { productsMissingCost } from '../lib/metrics'
import { Banner } from './ui'

/** Warns when the profit cannot be trusted yet: unmapped listings or products with no cost price. */
export function IncompleteBanner({ report }) {
  const s = report?.summary
  if (!s || s.complete !== false) return null
  const missing = productsMissingCost(report).length
  return (
    <Banner kind="warn">
      <b>Profit incomplete.</b>{' '}
      {s.listingsUnmapped > 0 && (
        <>
          <a href={`#${link('/app/catalogue/mapping', { unmapped: '1' })}`}>{s.listingsUnmapped} listings are not mapped</a>
          {missing > 0 ? ', and ' : '. '}
        </>
      )}
      {missing > 0 && (
        <>
          <a href={`#${link('/app/catalogue/products')}`}>{missing} products have no cost price</a>.{' '}
        </>
      )}
      Until they are fixed, their product cost is counted as ₹0, so profit looks higher than it is.
    </Banner>
  )
}
