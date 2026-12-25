import React from 'react';
import { AppSheet } from './AppSheet';
import { Boundary, PartFailed } from './Boundary';

/** A boundary for one sheet: if it can't be drawn, the notes behind it stay. */
export function SheetBoundary({
  part,
  title,
  isOpen,
  onClose,
  children,
}: {
  part: string;
  title: string;
  isOpen: boolean;
  onClose: () => void;
  children: React.ReactNode;
}) {
  return (
    <Boundary
      part={part}
      // Opening it again is a fresh try.
      resetKey={isOpen}
      fallback={(retry) => (
        <AppSheet isOpen={isOpen} onClose={onClose}>
          <PartFailed
            title={title}
            actions={[
              { label: 'Try again', onPress: retry },
              { label: 'Close', onPress: onClose },
            ]}
          />
        </AppSheet>
      )}
    >
      {children}
    </Boundary>
  );
}
