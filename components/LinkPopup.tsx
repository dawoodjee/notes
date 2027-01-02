import * as Clipboard from 'expo-clipboard';
import { useEffect, useState } from 'react';
import {
  Keyboard, Linking, Modal, Platform, Pressable, ScrollView, StyleSheet, Text, TextInput,
  useWindowDimensions, View,
} from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import type { EnrichedTextInputProps } from 'react-native-enriched-html';
import { useTheme } from '@/contexts/ThemeContext';
import { address } from '@/lib/notes/address';
import { editorCopy as copy } from '@/lib/settings/editorCopy';
import { saveEditor, styles, useEditorLocal } from '@/lib/settings/editorLocal';

export type WebLinks = NonNullable<EnrichedTextInputProps['webLinks']>;
type Options = NonNullable<EnrichedTextInputProps['iosLinks']>;
type Link = Parameters<Options['show']>[0];

function open(raw: string) {
  const url = address(raw);
  if (url) void Linking.openURL(url).catch(() => {});
}

function restyle(link: Link, style: string) {
  link.apply({ style });
  saveEditor({ style });
}

export function useLinkPopup(): { webLinks?: WebLinks; iosLinks?: Options; popup: React.ReactNode } {
  const [link, set] = useState<Link>();
  const { style } = useEditorLocal();
  if (Platform.OS !== 'ios') return { popup: null };
  const iosLinks: Options = { style, show(next) {
    set(undefined);
    if (next.action === 'dismiss') return;
    if (next.action === 'open') return open(next.url);
    if (next.action === 'previous' || next.action === 'next') {
      const order = Object.keys(styles);
      const index = Math.max(0, order.indexOf(next.style));
      const delta = next.action === 'next' ? 1 : -1;
      if (next.editable) restyle(next, order[(index + order.length + delta) % order.length]);
      return;
    }
    set(next);
  } };
  return { iosLinks, popup: link && <Popup key={link.from + link.action} link={link} dismiss={() => set(undefined)} /> };
}

function Popup({ link, dismiss }: { link: Link; dismiss: () => void }) {
  const { colors } = useTheme();
  const { width, height } = useWindowDimensions();
  const inset = useSafeAreaInsets();
  const [keyboard, setKeyboard] = useState(Keyboard.metrics()?.height ?? 0);
  const [size, setSize] = useState(0);
  const [mode, setMode] = useState<string>(link.action);
  const [url, setUrl] = useState(link.url || (address(link.words) ? link.words : ''));
  const [words, setWords] = useState(link.words);
  const safe = address(link.url);
  const site = safe && (new URL(safe).hostname.replace(/^www\./, '') || safe.replace(/^(mailto|tel):/i, ''));
  const edit = mode === 'edit';
  const close = () => { dismiss(); if (edit && link.editable) link.focus(); };
  useEffect(() => {
    const show = Keyboard.addListener('keyboardWillChangeFrame', e => setKeyboard(e.endCoordinates.height));
    const hide = Keyboard.addListener('keyboardWillHide', () => setKeyboard(0));
    return () => { show.remove(); hide.remove(); };
  }, []);
  const bottom = height - Math.max(keyboard, inset.bottom) - 8;
  const top = inset.top + 8;
  const available = Math.max(44, bottom - top);
  const w = Math.min(edit ? 330 : 245, width - inset.left - inset.right - 16);
  const h = Math.min(size, available);
  const x = Math.max(inset.left + 8, Math.min(link.rect.left, width - inset.right - w - 8));
  const below = link.rect.bottom + 8;
  const y = below + h <= bottom ? below : Math.max(top, Math.min(bottom - h, link.rect.top - h - 8));
  const button = (label: string, press: () => void, disabled = false, selected = false) =>
    <Pressable key={label} accessibilityRole="button" accessibilityState={{ disabled, selected }}
      disabled={disabled} onPress={press} style={({ pressed }) => ({
        backgroundColor: pressed ? colors.border : 'transparent', minHeight: 44, paddingHorizontal: 16,
        paddingVertical: 10, justifyContent: 'center', opacity: disabled ? 0.45 : 1,
      })}>
      <Text numberOfLines={2} style={{ fontSize: 16, color: selected ? colors.tint : colors.popoverForeground,
        textAlign: 'auto' }}>{label}</Text>
    </Pressable>;
  const submit = () => {
    const href = address(url);
    if (!href) return;
    link.apply({ words: words === link.words && words ? words : words.trim() || url.trim(), url: href,
      ...(link.url ? {} : { style: link.style }) });
    close();
  };
  const field = (label: string, value: string, change: (next: string) => void, first = false) =>
    <View style={{ paddingHorizontal: 14, paddingTop: 12 }}>
      <Text style={{ color: colors.popoverForeground }}>{label}</Text>
      <TextInput accessibilityLabel={label} value={value} onChangeText={change} autoFocus={first}
        autoCapitalize="none" autoCorrect={false} keyboardType={first ? 'url' : 'default'}
        onSubmitEditing={submit} onKeyPress={e => { if (e.nativeEvent.key === 'Escape') close(); }}
        style={{ color: colors.foreground, backgroundColor: colors.background, writingDirection: 'auto',
          borderWidth: StyleSheet.hairlineWidth, borderColor: colors.border, marginTop: 5, fontSize: 16,
          padding: 10, borderRadius: 9 }} />
    </View>;
  return <Modal transparent animationType="none" onRequestClose={close} supportedOrientations={['portrait', 'portrait-upside-down', 'landscape']}>
    <Pressable accessible={false} style={StyleSheet.absoluteFill} onPress={close} />
    <View accessibilityViewIsModal onAccessibilityEscape={close} onLayout={e => setSize(e.nativeEvent.layout.height)}
      style={{ position: 'absolute', left: x, top: y, width: w, maxHeight: available, opacity: size ? 1 : 0,
        shadowColor: '#000', shadowOpacity: 0.14, shadowRadius: 16, shadowOffset: { width: 0, height: 5 },
        backgroundColor: colors.popover, borderRadius: 16 }}>
      <ScrollView keyboardShouldPersistTaps="always" style={{ borderRadius: 16, borderWidth: StyleSheet.hairlineWidth, borderColor: colors.border }}>
        {edit ? <>
          {field(copy.address, url, setUrl, true)}
          {field(copy.words, words, setWords)}
          <View style={{ flexDirection: 'row', justifyContent: 'space-between', flexWrap: 'wrap' }}>
            {button(copy.cancel, close)}
            {button(copy.save, submit, !address(url), true)}
          </View>
        </> : mode === 'style' ? Object.entries(styles).map(([key, label]) =>
          button(label, () => { restyle(link, key); close(); }, false, link.style === key)) : <>
          {button(mode === 'menu' ? copy.open : site || copy.open, () => { open(link.url); close(); }, !safe)}
          {button(copy.copy, () => { void Clipboard.setStringAsync(link.url).catch(() => {}); close(); })}
          {link.editable && <>
            <View style={{ height: StyleSheet.hairlineWidth, backgroundColor: colors.border }} />
            {button(copy.edit, () => setMode('edit'))}
            {button(mode === 'menu' ? copy.linkStyle : styles[link.style as keyof typeof styles] || copy.linkStyle,
              () => setMode('style'))}
            {button(copy.remove, () => { link.apply(null); close(); })}
          </>}
        </>}
      </ScrollView>
    </View>
  </Modal>;
}
