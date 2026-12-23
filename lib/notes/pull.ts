/**
 * The feel of pulling the list down for a saying (Android; iPhone's scroller
 * does this natively). It resists more the further you go, like iPhone's.
 */
const GIVE = 0.55;
/** The list can never be pulled further than this, however far the finger goes. */
const LIMIT = 400;

/** How far the list moves for a finger that has moved `drag`. */
export function pullDistance(drag: number): number {
  'worklet';
  if (drag <= 0) return 0;
  return LIMIT * (1 - 1 / ((drag * GIVE) / LIMIT + 1));
}

/** The reverse: the finger travel behind a list already `distance` down. */
export function dragFor(distance: number): number {
  'worklet';
  if (distance <= 0) return 0;
  const d = Math.min(distance, LIMIT - 1);
  return ((1 / (1 - d / LIMIT) - 1) * LIMIT) / GIVE;
}

/** Let go with most of the saying showing and it stays; otherwise it closes. */
export function staysOpen(distance: number, sayingHeight: number): boolean {
  'worklet';
  return sayingHeight > 0 && distance >= sayingHeight * 0.7;
}
