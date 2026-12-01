import { useCallback, useEffect, useRef } from 'react';

import ChronosAlarms, { type DefaultClockEntry } from '../../../../modules/chronos-alarms';
import { useAlarms } from '../../alarms/hooks/useAlarms';
import { icons } from '../../../ui';

/** What each clock action means to the user, keyed by its android.intent.action name. */
export const CLOCK_ACTIONS: Record<string, { title: string; example: string; icon: number }> = {
  'android.intent.action.SET_ALARM': { title: 'Set alarms', example: '“Hey Google, wake me up at 7”', icon: icons.alarm },
  'android.intent.action.SET_TIMER': { title: 'Set timers', example: '“Set a 10-minute timer”', icon: icons.hourglass },
  'android.intent.action.SHOW_ALARMS': { title: 'Open the clock', example: 'Tapping the clock in quick settings', icon: icons.schedule },
  'android.intent.action.DISMISS_ALARM': { title: 'Turn off alarms', example: '“Turn off my 7 AM alarm”', icon: icons.stop },
  'android.intent.action.SNOOZE_ALARM': { title: 'Snooze alarms', example: '“Snooze”', icon: icons.snooze },
  'android.intent.action.DISMISS_TIMER': { title: 'Stop timers', example: '“Stop the timer”', icon: icons.timer },
};

export type DefaultClockFlow = {
  entries: DefaultClockEntry[];
  /** Actions Chronos already opens. */
  done: number;
  isDefault: boolean;
  /** Another app holds these; the user has to clear that app's defaults first. */
  blocked: DefaultClockEntry[];
  /** Opens the chooser for the first action nobody holds, then the next after each "Always". */
  start: () => void;
  /** Opens the chooser for one action. */
  choose: (action: string) => void;
};

/**
 * Android has no single "default clock app" setting: every clock action remembers its own
 * "Always" choice. This walks the user through them. After each chooser closes the app comes
 * back to the foreground, the state refreshes, and if Chronos took that action the next
 * chooser opens; any other answer ("Just once", another app, back) ends the walk.
 */
export function useDefaultClock(): DefaultClockFlow {
  const { defaultClock: entries } = useAlarms();
  const pending = useRef<string | null>(null);

  const choose = useCallback((action: string) => {
    pending.current = ChronosAlarms.requestDefaultClock(action) ? action : null;
  }, []);

  useEffect(() => {
    const action = pending.current;
    if (!action) return;
    const entry = entries.find((e) => e.action === action);
    // Still "ask": the chooser is open or was dismissed. Wait for a real answer.
    if (!entry || entry.holder === 'ask') return;
    pending.current = null;
    if (entry.holder !== 'chronos') return;
    const next = entries.find((e) => e.holder === 'ask');
    if (next) choose(next.action);
  }, [entries, choose]);

  const start = useCallback(() => {
    const next = entries.find((e) => e.holder === 'ask');
    if (next) choose(next.action);
  }, [entries, choose]);

  const done = entries.filter((e) => e.holder === 'chronos').length;
  return {
    entries,
    done,
    isDefault: entries.length > 0 && done === entries.length,
    blocked: entries.filter((e) => e.holder === 'other'),
    start,
    choose,
  };
}
