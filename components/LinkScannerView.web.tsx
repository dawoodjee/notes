import React from 'react';
import { View } from 'react-native';

import { StepList, StepText } from '@/components/auth/Step';
import { AuthButton } from '@/components/auth/AuthButton';

/**
 * Web can't scan: linking a new device is done from the iPhone, iPad or
 * Android app. A separate .web file rather than a Platform check, so
 * expo-camera never enters the web bundle (a native module there throws at
 * import -- see the memory note on native components and the web bundle).
 * A browser can still be the NEW device: it shows its code like any other.
 */
export function LinkScannerView({ onDone }: { onDone: () => void }) {
  return (
    <View className="px-5 pt-6">
      <StepText className="mb-4">This needs a camera. Use your phone or iPad:</StepText>
      <StepList
        steps={[
          'In Notes, open Sync & Devices.',
          'Tap “Link a device”.',
          'Scan the code on your new device.',
        ]}
      />
      <AuthButton label="OK" onPress={onDone} />
    </View>
  );
}
