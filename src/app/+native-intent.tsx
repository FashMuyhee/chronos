/**
 * Rewrites incoming links before Expo Router sees them. The launcher shortcuts, the timer and
 * stopwatch notifications, and voice requests (ClockIntentActivity) open chronos://alarms,
 * chronos://timer and chronos://stopwatch, which are pages of the home pager, not routes.
 */
export function redirectSystemPath({ path }: { path: string; initial: boolean }): string {
  try {
    const bare = path.replace(/^[a-z][a-z0-9+.-]*:\/\//i, '').replace(/^\/+/, '');
    // The stamp makes a repeat of the same link a new navigation, so Home reacts to it again.
    if (bare === 'alarms' || bare === 'timer' || bare === 'stopwatch') return `/?tab=${bare}&t=${Date.now()}`;
    return path;
  } catch {
    return path;
  }
}
