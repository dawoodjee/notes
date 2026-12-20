import React from 'react';
import { Platform } from 'react-native';

export interface DesktopResizeHandleProps {
  isSidebarTucked: boolean;
  selectedNoteId: string | null;
  onStartResizing: () => void;
}

export default function DesktopResizeHandle({
  isSidebarTucked,
  selectedNoteId,
  onStartResizing,
}: DesktopResizeHandleProps) {
  if (Platform.OS !== 'web' || isSidebarTucked || !selectedNoteId) {
    return null;
  }

  // The pane's own border is the line. This is a 9px grab area centred on it
  // that takes no room, and shows a small grip while the pointer is there.
  return (
    <div
      onMouseDown={onStartResizing}
      className="hidden md:flex items-center justify-center relative cursor-col-resize z-10 shrink-0 group"
      style={{ width: 9, marginLeft: -5, marginRight: -4 }}
      title="Drag to resize panel"
    >
      <div
        className="bg-muted-foreground opacity-0 group-hover:opacity-100 group-active:opacity-100 transition-opacity"
        style={{ width: 5, height: 28, borderRadius: 3 }}
      />
    </div>
  );
}
