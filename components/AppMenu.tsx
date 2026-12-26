import React, { useState } from 'react';
import { Platform, View } from 'react-native';

import { Icon } from '@/components/ui/icon';
import { Menu, MenuItem, MenuItemLabel } from '@/components/ui/menu';
import { useBackButton, useEscape, useOverlay } from '@/lib/layout/useOverlay';

/**
 * True while the browser is reporting a scroll of the page itself. The library
 * closes a menu on any scroll around it, but our page never scrolls: Safari
 * sends these when it settles the view around the text cursor. One arriving
 * mid-press closed the menu and lost the press, without a word.
 */
function isStrayPageScroll(): boolean {
  if (Platform.OS !== 'web') return false;
  const event = window.event;
  return event?.type === 'scroll' && event.target === document;
}

/**
 * Every menu in the app: one rounded card, rows its full width, hairlines
 * between groups. `p-0` matters: padding would stop a row's press highlight
 * short of the card's edge.
 *
 * Pass `isOpen` and `onClose` for a menu raised by a long press or right-click;
 * leave them out for one that opens from its own button. Either way it closes
 * when something else opens.
 */
export function AppMenu({
  isOpen,
  onClose,
  ...props
}: Omit<React.ComponentProps<typeof Menu>, 'className' | 'onOpen'>) {
  const [selfOpen, setSelfOpen] = useState(false);
  const open = isOpen ?? selfOpen;
  const close = () => {
    setSelfOpen(false);
    onClose?.();
  };
  useOverlay(open, close);
  useEscape(open, close);
  useBackButton(open, close);

  return (
    <Menu
      offset={8}
      {...props}
      isOpen={open}
      onOpen={() => setSelfOpen(true)}
      onClose={() => {
        if (!isStrayPageScroll()) close();
      }}
      className="rounded-2xl p-0 overflow-hidden min-w-[220px]"
    />
  );
}

/**
 * What a menu raised by a right-click hangs from: a point where the click was.
 * `at` is measured from the window, so on web it is placed in the window too;
 * placed in its pane, the menu opened a folder column's width to the right.
 */
export function MenuAnchor({ at, ...triggerProps }: { at: { x: number; y: number } } & Record<string, unknown>) {
  const position = (Platform.OS === 'web' ? 'fixed' : 'absolute') as 'absolute';
  return (
    <View {...triggerProps} style={{ position, left: at.x, top: at.y, width: 1, height: 1 }} />
  );
}

/** Row padding and gap, for the rare row that draws its own contents. */
export const MENU_ROW = 'px-4 py-3 flex-row items-center gap-3';

/**
 * Holds a row's icon. In the phone's menu the first row starts with the 36pt
 * account badge, so there the icons sit centred in a column as wide as it, and
 * every row's words start on one line.
 */
export function MenuIcon({
  badgeColumn = false,
  children,
}: {
  badgeColumn?: boolean;
  children: React.ReactNode;
}) {
  return badgeColumn ? <View className="w-9 items-center">{children}</View> : <>{children}</>;
}

/**
 * One row. A function and not a component: the menu reads its direct children
 * to build its list, so it has to find a MenuItem there, not a wrapper.
 */
export function menuRow({
  key,
  label,
  icon,
  onPress,
  tone = 'plain',
  iconClassName,
  trailing,
  badgeColumn,
}: {
  key: string;
  label: string;
  icon: React.ComponentType<any>;
  onPress?: () => void;
  tone?: 'plain' | 'destructive' | 'disabled';
  /** Only for an icon whose colour says something: red for "not syncing". */
  iconClassName?: string;
  trailing?: React.ReactNode;
  /** Line the icon up under the account badge: see MenuIcon. */
  badgeColumn?: boolean;
}) {
  const iconTone = tone === 'destructive' ? 'text-destructive' : 'text-muted-foreground';
  const text =
    tone === 'destructive'
      ? 'text-destructive'
      : tone === 'disabled'
        ? 'text-muted-foreground'
        : 'text-foreground';
  return (
    <MenuItem
      key={key}
      textValue={label}
      onPress={tone === 'disabled' ? undefined : onPress}
      className={MENU_ROW}
    >
      <MenuIcon badgeColumn={badgeColumn}>
        <Icon
          as={icon}
          className={`w-[18px] h-[18px] ${iconClassName ?? iconTone} ${tone === 'disabled' ? 'opacity-50' : ''}`}
        />
      </MenuIcon>
      <MenuItemLabel className={`text-base ${text} ${trailing ? 'flex-1' : ''}`}>{label}</MenuItemLabel>
      {trailing}
    </MenuItem>
  );
}
