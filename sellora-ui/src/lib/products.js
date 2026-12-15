/** One row per product: the cost row with the latest effective date, sorted by SKU. costs is what GET /api/pnl/costs returns. */
export function latestPerItem(costs) {
  const byItem = new Map()
  for (const c of costs) {
    const cur = byItem.get(c.itemSku)
    if (!cur || String(c.effectiveFrom) > String(cur.effectiveFrom)) byItem.set(c.itemSku, c)
  }
  return [...byItem.values()].sort((a, b) => a.itemSku.localeCompare(b.itemSku))
}
