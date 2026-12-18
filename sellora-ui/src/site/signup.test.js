import { describe, expect, it } from 'vitest'
import { startLabel, startTarget } from './signup'

describe('sign-up wording follows the server mode', () => {
  it('open sign-up: trial wording, goes to Register', () => {
    expect(startTarget(false)).toBe('/register')
    expect(startLabel(false)).toBe('Start free trial')
    expect(startLabel(false, 'Get started')).toBe('Get started')
  })
  it('invite-only: says Request access, goes to Contact, never promises a trial button', () => {
    expect(startTarget(true)).toBe('/contact')
    expect(startLabel(true)).toBe('Request access')
    expect(startLabel(true, 'Get started')).toBe('Request access')
  })
})
