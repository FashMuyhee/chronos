import { Box, Button, Column, Icon, Row, TextButton } from '@expo/ui/jetpack-compose';
import { background, clip, fillMaxWidth, height, padding, Shapes, size, weight } from '@expo/ui/jetpack-compose/modifiers';
import { router } from 'expo-router';

import ChronosAlarms from '../../modules/chronos-alarms';
import { CLOCK_ACTIONS, useDefaultClock } from '../features/settings';
import { icons, positionOf, RowItem, Screen, Txt, useTheme } from '../ui';

/**
 * Make Chronos the phone's clock app. Android keeps a separate "Always" choice for each clock
 * action, so this lists them and walks through the system chooser for each one.
 */
export default function DefaultClock() {
  const flow = useDefaultClock();
  const { colors } = useTheme();
  const remaining = flow.entries.filter((e) => e.holder === 'ask').length;

  return (
    <Screen title="Default clock app" navigation={{ icon: icons.arrowBack, label: 'Back', onPress: () => router.back() }}>
      <Txt variant="bodyLarge" color={colors.onSurfaceVariant} modifiers={[padding(28, 4, 28, 20)]}>
        {flow.isDefault
          ? 'Chronos is your clock app. Google Assistant, quick settings and other apps send alarms and timers here.'
          : 'Let Google Assistant, quick settings and other apps send alarms and timers to Chronos. For each one, pick Chronos, then Always.'}
      </Txt>

      {flow.entries.map((entry, i) => {
        const meta = CLOCK_ACTIONS[entry.action];
        if (!meta) return null;
        const subtitle =
          entry.holder === 'chronos'
            ? 'Chronos'
            : entry.holder === 'other'
              ? `Always opens ${entry.appName ?? 'another app'}`
              : meta.example;
        return (
          <RowItem
            key={entry.action}
            position={positionOf(i, flow.entries.length)}
            icon={meta.icon}
            title={meta.title}
            subtitle={subtitle}
            highlighted={entry.holder === 'other'}
            trailing={
              entry.holder === 'chronos' ? (
                <Box contentAlignment="center" modifiers={[size(36, 36), clip(Shapes.Circle), background(colors.primary)]}>
                  <Icon source={icons.check} size={20} tint={colors.onPrimary} contentDescription="Chronos" />
                </Box>
              ) : entry.holder === 'other' && entry.appPackage ? (
                <TextButton onClick={() => ChronosAlarms.openClockAppInfo(entry.appPackage!)}>
                  <Txt variant="labelLarge">Clear</Txt>
                </TextButton>
              ) : (
                <TextButton onClick={() => flow.choose(entry.action)}>
                  <Txt variant="labelLarge">Choose</Txt>
                </TextButton>
              )
            }
          />
        );
      })}

      {flow.blocked.length > 0 ? (
        <Row verticalAlignment="top" horizontalArrangement={{ spacedBy: 12 }} modifiers={[fillMaxWidth(), padding(28, 16, 28, 0)]}>
          <Icon source={icons.info} size={20} tint={colors.onSurfaceVariant} />
          <Txt variant="bodyMedium" color={colors.onSurfaceVariant} modifiers={[weight(1)]}>
            {`${flow.blocked[0].appName ?? 'Another app'} is set to always open some of these. Tap Clear, open “Open by default” or “Set as default”, and clear its defaults. Then come back and choose Chronos.`}
          </Txt>
        </Row>
      ) : null}

      <Row verticalAlignment="top" horizontalArrangement={{ spacedBy: 12 }} modifiers={[fillMaxWidth(), padding(28, 16, 28, 0)]}>
        <Icon source={icons.info} size={20} tint={colors.onSurfaceVariant} />
        <Txt variant="bodyMedium" color={colors.onSurfaceVariant} modifiers={[weight(1)]}>
          On some phones Google Assistant still uses the built-in Clock app. Asking “…on Chronos” always reaches Chronos.
        </Txt>
      </Row>

      {remaining > 0 ? (
        <Column modifiers={[fillMaxWidth(), padding(16, 32, 16, 0)]}>
          <Button modifiers={[fillMaxWidth(), height(56)]} onClick={flow.start}>
            <Txt variant="labelLarge" style={{ fontSize: 16 }}>
              {flow.done === 0 ? 'Make Chronos the default' : `Continue (${flow.done} of ${flow.entries.length} done)`}
            </Txt>
          </Button>
        </Column>
      ) : null}
    </Screen>
  );
}
