import React from 'react';
import { Text as RNText, View } from 'react-native';

import { TOP_BAR_HEIGHT } from '@/lib/layout/chromeMetrics';
import { windowBar } from '@/lib/layout/WindowPane';
import { useTypeScale } from '@/lib/theme/useTypeScale';

/**
 * A pane's name with its count beside it, small and muted. Baseline keeps the
 * two sizes level. Also the phone's large title (Adam, 2026-12-23).
 */
export function PaneTitle({
  title,
  count,
  countLabel,
}: {
  title: string;
  count?: number;
  /** What a screen reader says for it: "12 Notes". */
  countLabel?: string;
}) {
  const type = useTypeScale();
  return (
    <View style={{ flex: 1, minWidth: 0, flexDirection: 'row', alignItems: 'baseline', gap: 8 }}>
      <RNText
        className="font-bold text-foreground"
        style={{ fontSize: type.paneTitle, flexShrink: 1 }}
        numberOfLines={1}
        ellipsizeMode="tail"
      >
        {title}
      </RNText>
      {count !== undefined ? (
        <RNText
          className="text-muted-foreground"
          style={{ fontSize: type.paneCount, flexShrink: 0 }}
          numberOfLines={1}
          accessibilityLabel={countLabel}
        >
          {count}
        </RNText>
      ) : null}
    </View>
  );
}

/**
 * The top bar of a SIDE pane on iPad and web: a control, the pane's name and
 * count, then its actions.
 *
 * The height is the editor bar's, and everything is centred in it. That is the
 * whole trick behind every icon across the window sitting on one line, so don't
 * add padding here to "nudge" something. Phones keep a large title instead.
 */
export function PaneHeader({
  title,
  count,
  countLabel,
  leading,
  children,
  topInset,
}: {
  title: string;
  count?: number;
  /** What a screen reader says for it: "12 Notes". */
  countLabel?: string;
  leading?: React.ReactNode;
  /** Actions, at the right. */
  children?: React.ReactNode;
  topInset: number;
}) {
  return (
    <View
      {...windowBar}
      style={{
        height: TOP_BAR_HEIGHT + topInset,
        paddingTop: topInset,
        paddingHorizontal: 16,
        flexDirection: 'row',
        alignItems: 'center',
        gap: 12,
      }}
    >
      {leading}
      {/* One line, so the name shares the icons' centre line. Stacked, the count
          pushed it 7px above them. */}
      <PaneTitle title={title} count={count} countLabel={countLabel} />
      {children}
    </View>
  );
}
