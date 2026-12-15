import { Banner } from '../ui'
import { describePlan } from '../../lib/plans'
import { link } from '../../site/route'
import { useSubscription } from '../../state/subscription'

/** A slim line above every page: how long the trial has left, or that the plan ended and what still works. */
export default function PlanBanner() {
  const { sub } = useSubscription()
  const d = describePlan(sub)
  if (!d || !d.banner) return null
  const kind = d.tone === 'bad' ? 'error' : d.tone === 'warn' ? 'warn' : 'info'
  return (
    <div className="plan-banner">
      <Banner kind={kind} action={<a className="btn small" href={`#${link('/app/billing')}`}>{d.tone === 'bad' ? 'Choose a plan' : 'See plans'}</a>}>
        {d.banner}
      </Banner>
    </div>
  )
}
