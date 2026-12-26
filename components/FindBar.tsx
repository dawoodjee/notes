import React, { useEffect, useRef } from 'react';
import { Platform, Pressable, Text as RNText, TextInput, View } from 'react-native';
import Animated, { useAnimatedStyle } from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { useKeyboardHeight } from '@/lib/layout/useKeyboardHeight';
import { Check, ChevronLeft, ChevronRight, Pencil, Search, X } from 'lucide-react-native';

import { markUsed } from '@/lib/counts/store';
import { IconButton, IconButtonGroup, SURFACE } from './IconButton';
import { useTheme } from '@/contexts/ThemeContext';

/**
 * Find, and Find & Replace, inside one note.
 *
 * ── THE BOTTOM-OF-THE-SCREEN PROBLEM, DECIDED ─────────────────────────────
 *
 * On a phone three things want the bottom of the screen: the keyboard, the
 * formatting bar and this. The stage plan said that had to be decided rather
 * than discovered, so: **the formatting bar hides while find is open.** You are
 * searching, not formatting, and they are never both wanted at once. That is
 * also what iOS does with its own find bar, and it means neither has to shrink
 * to make room for the other.
 *
 * This bar then takes the formatting bar's place, riding the keyboard the same
 * way — `useKeyboardHeight`, same as FormatBar, so the two are
 * interchangeable rather than merely similar.
 *
 * ── TWO LAYOUTS, AND WHY THEY ARE ONE COMPONENT ───────────────────────────
 *
 * Unlike the top bars, the phone and desktop find bars are the SAME controls in
 * the same order — find field, prev/next, replace field, replace, done. Only
 * the arrangement differs: `find-and-replace-in-note-desktop.png` puts them in
 * two full-width rows docked under the top bar, and
 * `mobile-find-and-replace-in-note.png` stacks the same two rows above the
 * keyboard with the done control as an accent circle at the left of the
 * second. Adam moved Done up to end the find row (2026-12-22), level with the
 * field, so the second row only appears for replace. Sharing is
 * right here for the reason splitting was right there: the parts are the same.
 */

/** How tall the inline (iPad and web) bar is, so the note can start below it. */
export function inlineFindBarHeight(replaceOpen: boolean): number {
  return 8 + SURFACE + (replaceOpen ? 8 + SURFACE : 0) + 8 + 1;
}

export interface FindBarProps {
  visible: boolean;
  query: string;
  onQueryChange: (next: string) => void;
  replacement: string;
  onReplacementChange: (next: string) => void;
  /** Whether the replace row is showing. */
  replaceOpen: boolean;
  onToggleReplace: () => void;
  matchCount: number;
  /** Zero-based, or -1 for none. */
  currentMatch: number;
  onStep: (direction: 1 | -1) => void;
  /** Return key in the Find field: reveal the current match. */
  onSubmit: () => void;
  onReplaceOne: () => void;
  onReplaceAll: () => void;
  onClose: () => void;
  /** 'docked' rides the keyboard on a phone; 'inline' sits under the top bar. */
  layout: 'docked' | 'inline';
  /** Inline only: how far down the top bar pushes this. */
  top?: number;
  /** Bumped by Cmd/Ctrl+F: put the cursor in the Find field, open or not. */
  focusSignal?: number;
}

export function FindBar(props: FindBarProps) {
  const {
    visible,
    query,
    onQueryChange,
    replacement,
    onReplacementChange,
    replaceOpen,
    onToggleReplace,
    matchCount,
    currentMatch,
    onStep,
    onSubmit,
    onReplaceOne,
    onReplaceAll,
    onClose,
    layout,
    top = 0,
    focusSignal = 0,
  } = props;

  const { colors } = useTheme();
  const insets = useSafeAreaInsets();
  const keyboardHeight = useKeyboardHeight();
  const findRef = useRef<TextInput>(null);

  const dock = useAnimatedStyle(() => ({
    transform: [{ translateY: -keyboardHeight.value }],
    paddingBottom: (keyboardHeight.value > 0 ? 0 : insets.bottom) + 8,
  }));

  // Opening find, or Cmd+F while it is open, puts the cursor in the field.
  useEffect(() => {
    if (!visible) return;
    markUsed('find');
    const id = setTimeout(() => findRef.current?.focus(), 0);
    return () => clearTimeout(id);
  }, [visible, focusSignal]);

  if (!visible) return null;

  /**
   * "3 of 7" while stepping, a bare count when nothing is current.
   *
   * The bare count is not a nicety — after a Replace there IS no current match
   * (every offset after the edit moved, so the index is reset), and rendering
   * `currentMatch + 1` regardless printed **"0 of 3"**, which reads as a
   * counter that has broken rather than as a search waiting to be stepped.
   * Caught on the phone.
   *
   * An empty query shows nothing at all rather than "No results": you have not
   * searched for anything yet, and telling someone their empty search failed is
   * the kind of copy that makes an app feel like it is arguing with you.
   */
  const status =
    query === ''
      ? ''
      : matchCount === 0
        ? 'No results'
        : currentMatch < 0
          ? `${matchCount} ${matchCount === 1 ? 'match' : 'matches'}`
          : `${currentMatch + 1} of ${matchCount}`;

  /** The count and a clear button, drawn inside the Find field's capsule. */
  const findTrailing = (
    <>
      {status ? (
        <RNText
          className="text-xs text-muted-foreground"
          accessibilityLiveRegion="polite"
          numberOfLines={1}
        >
          {status}
        </RNText>
      ) : null}
      {query !== '' ? (
        <Pressable
          onPress={() => {
            onQueryChange('');
            findRef.current?.focus();
          }}
          hitSlop={8}
          accessibilityRole="button"
          accessibilityLabel="Clear search"
          className="rounded-full bg-muted-foreground/60 items-center justify-center active:opacity-70"
          style={{ width: 16, height: 16 }}
        >
          <X size={11} strokeWidth={3} color={colors.background} />
        </Pressable>
      ) : null}
    </>
  );

  const field = (
    value: string,
    onChange: (next: string) => void,
    placeholder: string,
    icon: React.ReactNode,
    options: {
      ref?: React.RefObject<TextInput | null>;
      onSubmitEditing?: () => void;
      onShiftEnter?: () => void;
      trailing?: React.ReactNode;
    } = {}
  ) => (
    <View
      className="bg-foreground/10 flex-1"
      style={{
        height: SURFACE,
        borderRadius: SURFACE / 2,
        flexDirection: 'row',
        alignItems: 'center',
        paddingHorizontal: 12,
        gap: 6,
      }}
    >
      {icon}
      <TextInput
        ref={options.ref}
        value={value}
        onChangeText={onChange}
        placeholder={placeholder}
        placeholderTextColor={colors.mutedForeground}
        className="text-sm text-foreground"
        autoCapitalize="none"
        autoCorrect={false}
        onSubmitEditing={options.onSubmitEditing}
        // Shift+Return steps backwards. Only a hardware keyboard can send it,
        // and on the web Shift+Return skips onSubmitEditing, so the two never
        // both fire.
        onKeyPress={
          options.onShiftEnter
            ? (event) => {
                const e = event as unknown as { key?: string; shiftKey?: boolean; preventDefault?: () => void; nativeEvent: { key: string; shiftKey?: boolean } };
                const shift = e.shiftKey ?? e.nativeEvent.shiftKey;
                if (e.nativeEvent.key === 'Enter' && shift) {
                  e.preventDefault?.();
                  options.onShiftEnter?.();
                }
              }
            : undefined
        }
        // The field keeps focus across a submit, so you can type, jump, adjust
        // the query and jump again without reaching for it each time.
        submitBehavior="submit"
        // React Native Web reads only the older prop, and otherwise blurs the
        // field after every Return.
        {...(Platform.OS === 'web' ? { blurOnSubmit: false } : null)}
        returnKeyType="search"
        // Web draws its own focus ring inside the capsule, which reads as a
        // second border. Confined to this one prop -- see DesktopTopBar.
        style={[{ flex: 1, minWidth: 0 }, Platform.OS === 'web' ? ({ outlineStyle: 'none' } as any) : null]}
      />
      {options.trailing}
    </View>
  );

  const findField = field(
    query,
    onQueryChange,
    'Find',
    <Search size={15} color={colors.mutedForeground} />,
    { ref: findRef, onSubmitEditing: onSubmit, onShiftEnter: () => onStep(-1), trailing: findTrailing }
  );

  // The inline bar's arrows; the phone draws its own, flat, inside its card.
  const steppers = (
    <IconButtonGroup>
      <IconButton
        icon={ChevronLeft}
        label="Previous match"
        disabled={matchCount === 0}
        disabledReason="Nothing to step through yet"
        onPress={() => onStep(-1)}
      />
      <IconButton
        icon={ChevronRight}
        label="Next match"
        disabled={matchCount === 0}
        disabledReason="Nothing to step through yet"
        onPress={() => onStep(1)}
      />
    </IconButtonGroup>
  );

  const textButton = (label: string, accessibilityLabel: string, onPress: () => void, filled: boolean) => (
    <Pressable
      onPress={onPress}
      disabled={filled && matchCount === 0}
      className={
        filled
          ? 'px-3 rounded-full bg-foreground/10 items-center justify-center active:opacity-60 disabled:opacity-50'
          : 'px-3 rounded-full items-center justify-center active:bg-foreground/10'
      }
      style={{ height: SURFACE }}
      accessibilityRole="button"
      accessibilityLabel={accessibilityLabel}
    >
      <RNText className={filled ? 'text-sm text-foreground' : 'text-sm font-medium text-foreground'}>{label}</RNText>
    </Pressable>
  );

  /** Apple's Mac find bar draws Replace as a labelled checkbox at the far end. */
  const replaceCheckbox = (
    <Pressable
      onPress={onToggleReplace}
      accessibilityRole="checkbox"
      accessibilityState={{ checked: replaceOpen }}
      accessibilityLabel="Replace"
      className="flex-row items-center rounded-full active:bg-foreground/10"
      style={{ height: SURFACE, gap: 6, paddingHorizontal: 6 }}
    >
      <View
        className={replaceOpen ? 'bg-primary border-primary' : 'border-muted-foreground/60'}
        style={{
          width: 16,
          height: 16,
          borderRadius: 4,
          borderWidth: 1.5,
          alignItems: 'center',
          justifyContent: 'center',
        }}
      >
        {replaceOpen ? <Check size={12} strokeWidth={3} color={colors.primaryForeground} /> : null}
      </View>
      <RNText className="text-sm text-foreground">Replace</RNText>
    </Pressable>
  );

  const replaceField = field(
    replacement,
    onReplacementChange,
    'Replace',
    <Pencil size={15} color={colors.mutedForeground} />
  );

  if (layout === 'inline') {
    return (
      <View
        className="bg-background border-b border-border"
        style={{
          position: 'absolute',
          top,
          left: 0,
          right: 0,
          paddingHorizontal: 12,
          paddingVertical: 8,
          zIndex: 15,
          gap: 8,
        }}
      >
        <View style={{ flexDirection: 'row', alignItems: 'center', gap: 8 }}>
          {findField}
          {steppers}
          {textButton('Done', 'Done searching', onClose, false)}
          {replaceCheckbox}
        </View>
        {replaceOpen ? (
          <View style={{ flexDirection: 'row', alignItems: 'center', gap: 8 }}>
            {replaceField}
            {textButton('Replace', 'Replace this match', onReplaceOne, true)}
            {textButton('All', 'Replace every match', onReplaceAll, true)}
          </View>
        ) : null}
      </View>
    );
  }

  // ── The phone: one solid card riding the keyboard, as the format bar is. ──
  // The note scrolls under it, so it needs its own opaque backing (the bare
  // capsules let the words show through). It grows a second row for replace.
  // Done ends the find row, level with the field; Previous and Next are flat
  // chevrons inside the card, not a capsule of their own, to leave the field
  // room for its count.
  const flat = (icon: typeof ChevronLeft, label: string, onPress: () => void, disabled = false, selected = false) => (
    <IconButton
      icon={icon}
      label={label}
      surface="none"
      selected={selected}
      disabled={disabled}
      disabledReason="Nothing to step through yet"
      onPress={onPress}
    />
  );
  const rows = (
    <View
      className="bg-popover border border-border"
      style={{ padding: 6, gap: 6, borderRadius: (SURFACE + 12) / 2 }}
    >
      <View style={{ flexDirection: 'row', alignItems: 'center', gap: 2 }}>
        {findField}
        {flat(ChevronLeft, 'Previous match', () => onStep(-1), matchCount === 0)}
        {flat(ChevronRight, 'Next match', () => onStep(1), matchCount === 0)}
        {/* The replace toggle: the same pencil the replace field carries, so
            the two read as one feature. */}
        {flat(Pencil, 'Replace', onToggleReplace, false, replaceOpen)}
        {/* The only accent thing here -- searching has one way out. */}
        <IconButton icon={Check} label="Done searching" variant="accent" onPress={onClose} />
      </View>
      {replaceOpen ? (
        <View style={{ flexDirection: 'row', alignItems: 'center', gap: 6 }}>
          {replaceField}
          {textButton('Replace', 'Replace this match', onReplaceOne, true)}
        </View>
      ) : null}
    </View>
  );

  return (
    <Animated.View
      pointerEvents="box-none"
      style={[
        { position: 'absolute', left: 0, right: 0, bottom: 0, paddingHorizontal: 12, zIndex: 15 },
        dock,
      ]}
    >
      {rows}
    </Animated.View>
  );
}
