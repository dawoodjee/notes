import { createLucideIcon } from 'lucide-react-native';

/**
 * Icons lucide doesn't have, drawn on its 24-unit grid with its 2-unit round
 * stroke, so they sit beside lucide's without looking like guests.
 */

/** A list whose markers are dashes. Same lines as lucide's `List`. */
export const DashedList = createLucideIcon('DashedList', [
  ['path', { d: 'M3 5h3', key: 'd1' }],
  ['path', { d: 'M3 12h3', key: 'd2' }],
  ['path', { d: 'M3 19h3', key: 'd3' }],
  ['path', { d: 'M10 5h11', key: 'l1' }],
  ['path', { d: 'M10 12h11', key: 'l2' }],
  ['path', { d: 'M10 19h11', key: 'l3' }],
]);

/**
 * A checklist with round boxes, matching the circles in the note: one done, one
 * still to do. The done one is a dot of a stroke (a zero-length line with round
 * ends), because `fill` can't follow the icon's colour on native.
 */
export const CircleChecklist = createLucideIcon('CircleChecklist', [
  ['path', { d: 'M5.5 6.5h.01', strokeWidth: '8', key: 'done' }],
  ['circle', { cx: '5.5', cy: '17.5', r: '3', key: 'todo' }],
  ['path', { d: 'M13 6.5h8', key: 'l1' }],
  ['path', { d: 'M13 17.5h8', key: 'l2' }],
]);
