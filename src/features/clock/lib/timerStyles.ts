import { Shapes } from '@expo/ui/jetpack-compose/modifiers';

import type { ChronosTheme } from '../../../theme/buildTheme';

/**
 * How each concurrent timer looks, by its native `style` index. Shape and color both change, so
 * timers stay apart without relying on color alone.
 *
 * Style 0 follows the app theme (the original single-timer look). Keep the colors of styles 1-5
 * and the shapes in sync with modules/chronos-alarms/android/.../ui/TimerStyles.kt.
 */
type Roles = { accent: string; onAccent: string; container: string; onContainer: string };

const STYLES: { name: string; shape: keyof typeof Shapes.Material; light?: Roles; dark?: Roles }[] = [
  { name: 'Burgundy', shape: 'Cookie12Sided' },
  {
    name: 'Blue',
    shape: 'Clover4Leaf',
    light: { accent: '#315DA8', onAccent: '#FFFFFF', container: '#D8E2FF', onContainer: '#001A41' },
    dark: { accent: '#ADC6FF', onAccent: '#002E69', container: '#144492', onContainer: '#D8E2FF' },
  },
  {
    name: 'Green',
    shape: 'SoftBurst',
    light: { accent: '#3B6939', onAccent: '#FFFFFF', container: '#BCF0B4', onContainer: '#002105' },
    dark: { accent: '#A1D39A', onAccent: '#0A390F', container: '#235024', onContainer: '#BCF0B4' },
  },
  {
    name: 'Purple',
    shape: 'Pentagon',
    light: { accent: '#6750A4', onAccent: '#FFFFFF', container: '#E9DDFF', onContainer: '#22005D' },
    dark: { accent: '#CFBCFF', onAccent: '#381E72', container: '#4F378A', onContainer: '#E9DDFF' },
  },
  {
    name: 'Teal',
    shape: 'PuffyDiamond',
    light: { accent: '#006A6A', onAccent: '#FFFFFF', container: '#9CF1F0', onContainer: '#002020' },
    dark: { accent: '#80D5D4', onAccent: '#003737', container: '#004F4F', onContainer: '#9CF1F0' },
  },
  {
    name: 'Orange',
    shape: 'Cookie6Sided',
    light: { accent: '#8B5000', onAccent: '#FFFFFF', container: '#FFDCBE', onContainer: '#2C1600' },
    dark: { accent: '#FFB871', onAccent: '#4A2800', container: '#6A3C00', onContainer: '#FFDCBE' },
  },
];

export type TimerLook = Roles & {
  name: string;
  shape: (typeof Shapes.Material)[keyof typeof Shapes.Material];
  /** Colors while ringing. Style 0 switches to the theme's tertiary roles; the others keep theirs. */
  alert: string;
  onAlert: string;
  alertContainer: string;
  onAlertContainer: string;
};

export function timerLook(style: number, { colors, dark }: ChronosTheme): TimerLook {
  const s = STYLES[Math.min(Math.max(style, 0), STYLES.length - 1)];
  const own = dark ? s.dark : s.light;
  const roles: Roles = own ?? {
    accent: colors.primary,
    onAccent: colors.onPrimary,
    container: colors.primaryContainer,
    onContainer: colors.onPrimaryContainer,
  };
  return {
    ...roles,
    name: s.name,
    shape: Shapes.Material[s.shape],
    alert: own ? roles.accent : colors.tertiary,
    onAlert: own ? roles.onAccent : colors.onTertiary,
    alertContainer: own ? roles.container : colors.tertiaryContainer,
    onAlertContainer: own ? roles.onContainer : colors.onTertiaryContainer,
  };
}

/** The style a new timer gets: the first one no live timer is using. */
export function nextStyle(used: number[]): number | null {
  for (let i = 0; i < STYLES.length; i++) if (!used.includes(i)) return i;
  return null;
}
