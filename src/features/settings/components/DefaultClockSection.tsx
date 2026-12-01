import { Icon } from '@expo/ui/jetpack-compose';
import { router } from 'expo-router';

import { icons, RowItem, SectionTitle, useTheme } from '../../../ui';
import { useDefaultClock } from '../hooks/useDefaultClock';

/** Whether Chronos is the phone's clock app, linking to the walk-through. */
export function DefaultClockSection() {
  const { isDefault, done, entries } = useDefaultClock();
  const { colors } = useTheme();
  return (
    <>
      <SectionTitle>Default clock app</SectionTitle>
      <RowItem
        position="single"
        icon={icons.alarm}
        title={isDefault ? 'Chronos is your clock app' : 'Make Chronos your clock app'}
        subtitle={
          isDefault
            ? 'Assistant and other apps set alarms and timers here'
            : done > 0
              ? `${done} of ${entries.length} set. Tap to finish.`
              : 'So “Hey Google, set an alarm” uses Chronos'
        }
        highlighted={!isDefault}
        onPress={() => router.push('/default-clock')}
        trailing={<Icon source={icons.chevronRight} tint={colors.onSurfaceVariant} />}
      />
    </>
  );
}
