/**
 * Settings feature: one component per section of the Settings screen. Each section reads
 * and writes settings through useAlarms(), so the route only decides their order.
 */
export { DefaultClockSection } from './components/DefaultClockSection';
export { CLOCK_ACTIONS, useDefaultClock, type DefaultClockFlow } from './hooks/useDefaultClock';
export { AppearanceSection } from './components/AppearanceSection';
export { GiveUpSection } from './components/GiveUpSection';
export { PhrasesSection } from './components/PhrasesSection';
export { ReliabilitySection } from './components/ReliabilitySection';
export { SnoozeSection } from './components/SnoozeSection';
export { SoundSection } from './components/SoundSection';
export { WakeCheckSection } from './components/WakeCheckSection';
