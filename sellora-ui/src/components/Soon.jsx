import { EmptyState } from './Wedges'

/** Placeholder for a page that is not built yet. */
export default function Soon({ what }) {
  return (
    <div className="card">
      <EmptyState title={`${what} is being built`} text="This page arrives in the next step." />
    </div>
  )
}
