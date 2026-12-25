import React from 'react';
import { Pressable, Text as RNText, View } from 'react-native';
import { logIssue } from '@/lib/errors/issueLog';

/**
 * Catches an error thrown while the part inside it is being drawn, and draws
 * something else there. Without one, React takes the whole app off the screen.
 *
 * `try/catch` can't do this: React draws a component later, not inside your
 * `try`. And only a class can, which is why this is the app's one class.
 *
 * It doesn't catch taps, timers or saves. Those use guard() (issueLog.ts).
 */
export class Boundary extends React.Component<
  {
    /** Names the part in the issue log, e.g. "note list". */
    part: string;
    /** When this changes, forget the error and draw again: another note. */
    resetKey?: unknown;
    fallback: (retry: () => void) => React.ReactNode;
    children: React.ReactNode;
  },
  { failed: boolean }
> {
  state = { failed: false };

  static getDerivedStateFromError() {
    return { failed: true };
  }

  componentDidCatch(error: unknown) {
    logIssue(`app:draw-${this.props.part.replace(/\s+/g, '-')}`, `Couldn't show the ${this.props.part}`, error);
  }

  componentDidUpdate(before: { resetKey?: unknown }) {
    if (this.state.failed && before.resetKey !== this.props.resetKey) this.retry();
  }

  retry = () => this.setState({ failed: false });

  render() {
    return this.state.failed ? this.props.fallback(this.retry) : this.props.children;
  }
}

/** What stands in for a part that failed: what happened, and a way on. */
export function PartFailed({
  title,
  detail,
  actions,
}: {
  title: string;
  detail?: string;
  actions: { label: string; onPress: () => void }[];
}) {
  return (
    <View className="flex-1 items-center justify-center px-8 py-12 gap-2" accessibilityRole="alert">
      <RNText className="text-base font-medium text-foreground text-center">{title}</RNText>
      {detail ? (
        <RNText className="text-sm text-muted-foreground text-center leading-5">{detail}</RNText>
      ) : null}
      <View className="flex-row flex-wrap justify-center gap-2 mt-3">
        {actions.map(({ label, onPress }) => (
          <Pressable
            key={label}
            onPress={onPress}
            accessibilityRole="button"
            className="px-5 py-3 rounded-full bg-foreground/10 active:opacity-60"
          >
            <RNText className="text-sm font-medium text-foreground">{label}</RNText>
          </Pressable>
        ))}
      </View>
    </View>
  );
}

/** In place of a list that couldn't be read. Never an empty list: that looks
 *  like the notes are gone. */
export function NotesNotRead({ onReadAgain }: { onReadAgain: () => void }) {
  return (
    <PartFailed
      title="Your notes couldn’t be read"
      detail="They are still on this device."
      actions={[{ label: 'Try again', onPress: onReadAgain }]}
    />
  );
}
