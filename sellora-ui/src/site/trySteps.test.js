import { describe, expect, it } from 'vitest'
import { extOf, FILE_SLOTS, fileOk, furthestStep, skuValid, unitCost } from './trySteps'

describe('unitCost', () => {
  it('leaves the GST out when it can be claimed back', () => {
    expect(unitCost({ price: 129, packing: 11, gstRate: 18, claimGst: true })).toBe(140)
  })
  it('counts the GST as a cost when it cannot be claimed', () => {
    expect(unitCost({ price: 129, packing: 11, gstRate: 18, claimGst: false })).toBe(163.22)
  })
  it('treats blanks and rubbish as zero', () => {
    expect(unitCost({ price: '', packing: 'abc', gstRate: '', claimGst: false })).toBe(0)
    expect(unitCost({ price: '1,299', packing: '', gstRate: 0, claimGst: true })).toBe(1299)
  })
})

describe('files and steps', () => {
  it('only accepts the right kind of file for each slot', () => {
    const [pnl, ads] = FILE_SLOTS
    expect(fileOk(pnl, 'Seller P&L.XLSX')).toBe(true)
    expect(fileOk(pnl, 'ads.csv')).toBe(false)
    expect(fileOk(ads, 'ads.csv')).toBe(true)
    expect(extOf('noextension')).toBe('')
  })
  it('a SKU needs a name and a price', () => {
    expect(skuValid({ name: 'Socket cover', price: '22' })).toBe(true)
    expect(skuValid({ name: '  ', price: '22' })).toBe(false)
    expect(skuValid({ name: 'Socket cover', price: '0' })).toBe(false)
  })
  it('moves on only when the earlier step is done', () => {
    const sku = { name: 'A', price: '10' }
    expect(furthestStep([], {})).toBe(1)
    expect(furthestStep([{ name: '', price: '' }], {})).toBe(1)
    expect(furthestStep([sku], {})).toBe(2)
    expect(furthestStep([sku], { meesho: { name: 'm.csv' } })).toBe(3)
  })
})
