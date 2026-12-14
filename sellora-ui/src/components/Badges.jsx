/** Neutral channel pill. No marketplace colours or logos. */
export function Channel({ channel }) {
  const names = { FLIPKART: 'Flipkart', MEESHO: 'Meesho', AMAZON: 'Amazon' }
  return <span className="chip">{names[channel] || channel}</span>
}
