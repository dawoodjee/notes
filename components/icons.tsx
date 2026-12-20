import { createLucideIcon } from 'lucide-react-native';

/**
 * The formatting icons, drawn as one set on lucide's 24-unit grid with its
 * round stroke: three lines, always at 6, 12 and 18, with the marker to their
 * left. lucide's own start their lines at 8, 10 or 11 depending on the icon, so
 * side by side they didn't line up (Adam, 2026-12-20: "rough and unrefined").
 */

/** Line weight of every icon in the app, set once in app/_layout.tsx. lucide's
 *  own is 2. Thinner sits closer to the letters beside it. */
export const ICON_STROKE = 1.75;

const lines: ['path', Record<string, string>][] = [
  ['path', { d: 'M10 6h11', key: 'l1' }],
  ['path', { d: 'M10 12h11', key: 'l2' }],
  ['path', { d: 'M10 18h11', key: 'l3' }],
];

export const BulletedList = createLucideIcon('BulletedList', [
  ['path', { d: 'M4.5 6h.01M4.5 12h.01M4.5 18h.01', strokeWidth: '2.75', key: 'dots' }],
  ...lines,
]);

export const DashedList = createLucideIcon('DashedList', [
  ['path', { d: 'M3.25 6h2.5M3.25 12h2.5M3.25 18h2.5', key: 'dashes' }],
  ...lines,
]);

export const NumberedList = createLucideIcon('NumberedList', [
  ['path', { d: 'M3.6 4.2h1.1v4.4M3.5 8.6h2.4', strokeWidth: '1.5', key: 'one' }],
  [
    'path',
    { d: 'M6 19.7H3.2c0-1 2.6-1.9 2.6-3.4a1.4 1.4 0 0 0-2.6-.9', strokeWidth: '1.5', key: 'two' },
  ],
  ...lines,
]);

export const Indent = createLucideIcon('Indent', [
  ['path', { d: 'M3.5 9.25 6.25 12 3.5 14.75', key: 'arrow' }],
  ...lines,
]);

export const Outdent = createLucideIcon('Outdent', [
  ['path', { d: 'M6.25 9.25 3.5 12l2.75 2.75', key: 'arrow' }],
  ...lines,
]);

/**
 * A checklist with round boxes, matching the circles in the note: one done, one
 * still to do. The done one is a dot of a stroke (a zero-length line with round
 * ends), because `fill` can't follow the icon's colour on native. Its width is
 * the empty circle's outer edge, so the two are the same size.
 */
export const CircleChecklist = createLucideIcon('CircleChecklist', [
  ['path', { d: 'M5.5 6.5h.01', strokeWidth: String(2 * 3.1 + ICON_STROKE), key: 'done' }],
  ['circle', { cx: '5.5', cy: '17.5', r: '3.1', key: 'todo' }],
  ['path', { d: 'M13 6.5h8', key: 'l1' }],
  ['path', { d: 'M13 17.5h8', key: 'l2' }],
]);
