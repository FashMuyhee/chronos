import { NativeModule, requireNativeModule } from 'expo';

export type AlarmKind = 'once' | 'repeat' | 'date';
export type Challenge = 'off' | 'type' | 'say' | 'secret';

/** Bit flags for repeating alarms. Monday is bit 0, Sunday is bit 6. */
export const Days = {
  mon: 1 << 0,
  tue: 1 << 1,
  wed: 1 << 2,
  thu: 1 << 3,
  fri: 1 << 4,
  sat: 1 << 5,
  sun: 1 << 6,
  weekdays: 0b0011111,
  weekends: 0b1100000,
  everyDay: 0b1111111,
} as const;

export type Alarm = {
  id: string;
  hour: number;
  minute: number;
  label: string;
  kind: AlarmKind;
  /** Bitmask, see {@link Days}. Used when `kind` is `repeat`. */
  days: number;
  /** `yyyy-MM-dd`. Used when `kind` is `date`. */
  date: string | null;
  enabled: boolean;
  /** Null follows the default sound from settings, then the phone's alarm sound. */
  soundUri: string | null;
  soundTitle: string | null;
  vibrate: boolean;
  /** Null follows settings. */
  snoozeMinutes: number | null;
  /** Null follows settings. */
  challenge: Challenge | null;
  /** Null picks one of the saved phrases each day. */
  phrase: string | null;
  /** Epoch milliseconds of the next ring, or null when off or in the past. */
  nextTriggerAt: number | null;
};

export type AlarmInput = Partial<Omit<Alarm, 'nextTriggerAt'>> & Pick<Alarm, 'hour' | 'minute'>;

export type Palette = 'chronos' | 'device';
export type ThemeMode = 'system' | 'light' | 'dark';

export type AlarmSettings = {
  snoozeMinutes: number;
  maxSnoozes: number;
  challenge: Challenge;
  phrases: string[];
  giveUpIntervalMinutes: number;
  giveUpRings: number;
  giveUpRingSeconds: number;
  rampSeconds: number;
  palette: Palette;
  theme: ThemeMode;
  defaultSoundUri: string | null;
  defaultSoundTitle: string | null;
  setupDone: boolean;
  /** How the Timer page lays out two or more timers. */
  timerLayout: TimerLayout;
};

export type TimerLayout = 'grid' | 'list';

export type NextAlarm = {
  alarmId: string;
  label: string;
  triggerAt: number;
  snoozed: boolean;
};

export type PermissionStatus = {
  notifications: boolean;
  fullScreen: boolean;
  exactAlarms: boolean;
  batteryUnrestricted: boolean;
  microphone: boolean;
};

/** Who opens one clock action: Chronos, the system chooser ("ask"), or another app. */
export type DefaultClockEntry = {
  action: string;
  holder: 'chronos' | 'ask' | 'other';
  appPackage: string | null;
  appName: string | null;
};

export type PickedSound =
  | { cancelled: true }
  | { cancelled: false; uri: string | null; title: string | null };

export type TimerStatus = 'idle' | 'running' | 'paused' | 'ringing';

/** How many timers can run at once: one per style. */
export const MAX_TIMERS = 6;

/**
 * One countdown timer, owned by native code. Times are epoch milliseconds (Date.now()'s clock).
 * Running or ringing: `endAt` is when it hits zero. Paused: `remainingMs` is frozen.
 * `totalMs` includes any "+1 min"; `lastMs` is the length started.
 * `style` (0 to MAX_TIMERS - 1) picks its color, shape and number (style 1 is "Timer 2") and
 * is unique among live timers.
 * Stopped or cancelled timers are removed, so a live timer is never `idle`.
 */
export type TimerState = {
  id: string;
  style: number;
  status: TimerStatus;
  totalMs: number;
  endAt: number;
  remainingMs: number;
  lastMs: number;
};

export type StopwatchStatus = 'idle' | 'running' | 'paused';

/** Elapsed = accumulatedMs + (now - startedAt) while running. `laps` are totals at each lap. */
export type StopwatchState = {
  status: StopwatchStatus;
  startedAt: number;
  accumulatedMs: number;
  laps: number[];
};

export type ClockState = {
  changed: 'timer' | 'stopwatch' | null;
  /** In the order they were started. */
  timers: TimerState[];
  stopwatch: StopwatchState;
};

type ChronosAlarmsEvents = {
  onAlarmsChanged: () => void;
  onClockChanged: (state: ClockState) => void;
};

declare class ChronosAlarmsModule extends NativeModule<ChronosAlarmsEvents> {
  getAlarms(): Alarm[];
  saveAlarm(alarm: AlarmInput): Alarm;
  setAlarmEnabled(id: string, enabled: boolean): Alarm | null;
  deleteAlarm(id: string): boolean;
  getNextAlarm(): NextAlarm | null;
  getSnoozed(): { alarmId: string; triggerAt: number }[];
  cancelSnooze(id: string): void;
  getSettings(): AlarmSettings;
  saveSettings(settings: Partial<AlarmSettings>): AlarmSettings;
  testAlarm(id: string, delaySeconds: number): boolean;
  getPermissionStatus(): PermissionStatus;
  requestNotifications(): Promise<boolean>;
  requestMicrophone(): Promise<boolean>;
  openFullScreenSettings(): void;
  openExactAlarmSettings(): void;
  openNotificationSettings(): void;
  requestBatteryUnrestricted(): void;
  /** One entry per clock action Chronos handles, most important first. */
  getDefaultClockStatus(): DefaultClockEntry[];
  /** Sends the action so Android shows its chooser; picking Chronos there does nothing else. */
  requestDefaultClock(action: string): boolean;
  /** App info for the app holding a default, where it can be cleared. */
  openClockAppInfo(pkg: string): boolean;
  getDefaultSoundTitle(): string;
  pickSound(currentUri: string | null): Promise<PickedSound>;

  getClock(): ClockState;
  /** Adds a timer beside any running. Null when all {@link MAX_TIMERS} are in use. */
  startTimer(durationMs: number): TimerState | null;
  pauseTimer(id: string): TimerState | null;
  resumeTimer(id: string): TimerState | null;
  addTimerMinute(id: string): TimerState | null;
  /** Cancels a running timer or stops a ringing one, removing it. */
  resetTimer(id: string): void;
  startStopwatch(): StopwatchState;
  pauseStopwatch(): StopwatchState;
  lapStopwatch(): StopwatchState;
  resetStopwatch(): StopwatchState;
}

export { StopwatchDial, type StopwatchDialProps } from './StopwatchDial';
export {
  GlassTabScaffold,
  LapList,
  MorphButton,
  TimerFace,
  type GlassTabScaffoldProps,
  type IconName,
  type LapListProps,
  type MorphButtonProps,
  type TimerFaceProps,
} from './ExpressiveViews';

export default requireNativeModule<ChronosAlarmsModule>('ChronosAlarms');
