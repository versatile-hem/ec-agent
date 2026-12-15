import { link } from '../site/route'

/** Where a needs-action item should open, filtered to that listing. */
export function itemLink(item) {
  const q = { q: item.channelSku }
  if (item.kinds?.includes('unmapped')) return link('/app/catalogue/mapping', { ...q, unmapped: '1' })
  if (item.kinds?.includes('ads')) return link('/app/marketing/check', q)
  if (item.kinds?.includes('cost')) return link('/app/catalogue/products', q)
  return link('/app/finance/pnl', q)
}

/** Opens the Product 360 drawer over whatever page is showing. */
export const productLink = (path, sku) => link(path, { product: sku })
