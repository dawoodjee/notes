import React, { useState } from 'react';

import { Icon } from '@/components/ui/icon';
import { Menu, MenuItem, MenuItemLabel } from '@/components/ui/menu';
import { useEscape, useOverlay } from '@/lib/layout/useOverlay';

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

  return (
    <Menu
      offset={8}
      {...props}
      isOpen={open}
      onOpen={() => setSelfOpen(true)}
      onClose={close}
      className="rounded-2xl p-0 overflow-hidden min-w-[220px]"
    />
  );
}

/** Row padding and gap, for the rare row that draws its own contents. */
export const MENU_ROW = 'px-4 py-3 flex-row items-center gap-3';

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
}: {
  key: string;
  label: string;
  icon: React.ComponentType<any>;
  onPress?: () => void;
  tone?: 'plain' | 'destructive' | 'disabled';
  /** Only for an icon whose colour says something: red for "not syncing". */
  iconClassName?: string;
  trailing?: React.ReactNode;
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
      <Icon
        as={icon}
        className={`w-[18px] h-[18px] ${iconClassName ?? iconTone} ${tone === 'disabled' ? 'opacity-50' : ''}`}
      />
      <MenuItemLabel className={`text-base ${text} ${trailing ? 'flex-1' : ''}`}>{label}</MenuItemLabel>
      {trailing}
    </MenuItem>
  );
}
