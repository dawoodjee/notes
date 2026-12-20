import React from 'react';
import { Text as RNText, View } from 'react-native';

import { TOP_BAR_HEIGHT } from '@/lib/layout/chromeMetrics';
import { useTypeScale } from '@/lib/theme/useTypeScale';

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
  subtitle,
  leading,
  children,
  topInset,
}: {
  title: string;
  subtitle?: string;
  leading?: React.ReactNode;
  /** Actions, at the right. */
  children?: React.ReactNode;
  topInset: number;
}) {
  const type = useTypeScale();
  return (
    <View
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
      <View style={{ flex: 1, minWidth: 0 }}>
        <RNText
          className="font-bold text-foreground"
          style={{ fontSize: type.paneTitle }}
          numberOfLines={1}
          ellipsizeMode="tail"
        >
          {title}
        </RNText>
        {subtitle ? (
          <RNText
            className="text-muted-foreground"
            style={{ fontSize: type.paneCount }}
            numberOfLines={1}
          >
            {subtitle}
          </RNText>
        ) : null}
      </View>
      {children}
    </View>
  );
}
