import {
  AnimatedVisibility,
  Box,
  Column,
  EnterTransition,
  ExitTransition,
  Row,
  SegmentedButton,
  SingleChoiceSegmentedButtonRow,
  Spacer,
} from '@expo/ui/jetpack-compose';
import {
  background,
  clip,
  fillMaxWidth,
  height,
  padding,
  Shapes,
  size,
  weight,
  width as widthMod,
} from '@expo/ui/jetpack-compose/modifiers';
import { useState } from 'react';
import { useWindowDimensions } from 'react-native';

import ChronosAlarms, {
  MAX_TIMERS,
  MorphButton,
  TimerFace,
  type TimerLayout,
  type TimerState,
} from '../../../../modules/chronos-alarms';
import { fonts } from '../../../theme/tokens';
import { Txt, useTheme } from '../../../ui';
import { useAlarms } from '../../alarms';
import { digitsToMs, MAX_DIGITS, presetDigits } from '../lib/time';
import { nextStyle, timerLook, type TimerLook } from '../lib/timerStyles';
import { Digits } from './Digits';

const PRESETS = [1, 2, 5, 10];
const KEYS = ['1', '2', '3', '4', '5', '6', '7', '8', '9', '00', '0', 'back'] as const;
/** Side margin for the pad and the timer cards; ScreenBody's content runs edge to edge. */
const SIDE = 24;
const GAP = 12;

/** The number goes with the color: style 1 is always the blue "Timer 2". */
const nameOf = (style: number) => `Timer ${style + 1}`;

/** The face already shows the time and length, so the list line says what it's doing. */
const statusOf = (t: TimerState) => (t.status === 'ringing' ? "Time's up" : t.status === 'paused' ? 'Paused' : 'Running');

/**
 * Timer tab. With no timers, the number pad. One timer gets the large morphing face; two or more
 * show as cards in a grid or a list. Each timer is numbered and drawn in its own color and shape.
 * "Add timer" returns to the pad while the others keep running.
 */
export function TimerPage({ timers }: { timers: TimerState[] }) {
  const [adding, setAdding] = useState(false);
  const style = nextStyle(timers.map((t) => t.style));
  const onAdd = style === null ? undefined : () => setAdding(true);

  if (timers.length === 0 || (adding && style !== null)) {
    return (
      <TimerEntry
        style={style ?? 0}
        // Naming the timer only matters once there is another to tell it from.
        showName={timers.length > 0}
        onStarted={() => setAdding(false)}
        onCancel={timers.length > 0 ? () => setAdding(false) : undefined}
      />
    );
  }
  if (timers.length === 1) return <SingleTimer timer={timers[0]} onAdd={onAdd} />;
  return <TimerCollection timers={timers} onAdd={onAdd} />;
}

/** The timer's shape in its accent color. */
function Badge({ look, size: s }: { look: TimerLook; size: number }) {
  return <Box modifiers={[size(s, s), clip(look.shape), background(look.accent)]} />;
}

/** "● Timer 2", tying a number to its color and shape. */
function TimerName({ style, look, color, variant = 'titleSmall' }: {
  style: number;
  look: TimerLook;
  color: string;
  variant?: 'titleSmall' | 'titleMedium';
}) {
  return (
    <Row verticalAlignment="center" horizontalArrangement={{ spacedBy: 8 }}>
      <Badge look={look} size={variant === 'titleMedium' ? 18 : 14} />
      <Txt variant={variant} color={color} maxLines={1}>
        {nameOf(style)}
      </Txt>
    </Row>
  );
}

function TimerEntry({
  style,
  showName,
  onStarted,
  onCancel,
}: {
  style: number;
  showName: boolean;
  onStarted: () => void;
  onCancel?: () => void;
}) {
  const theme = useTheme();
  const { colors } = theme;
  const look = timerLook(style, theme);
  const { width } = useWindowDimensions();
  const [digits, setDigits] = useState('');
  const ms = digitsToMs(digits);
  const keyWidth = Math.floor((width - SIDE * 2 - 2 * GAP) / 3);

  const type = (more: string) => setDigits((d) => (d + more).replace(/^0+/, '').slice(0, MAX_DIGITS));
  const padded = digits.padStart(MAX_DIGITS, '0');
  // Typed digits are bright; the zeros still waiting to be pushed left are muted.
  const typedFrom = MAX_DIGITS - digits.length;
  const group = (from: number, unit: string) => (
    <Row verticalAlignment="bottom">
      <Digits
        size={64}
        runs={[...padded.slice(from, from + 2)].map((d, i) => ({
          text: d,
          color: from + i >= typedFrom ? look.accent : colors.outlineVariant,
        }))}
      />
      <Txt family={fonts.text} color={colors.onSurfaceVariant} style={{ fontSize: 22 }} modifiers={[padding(2, 0, 10, 12)]}>
        {unit}
      </Txt>
    </Row>
  );

  const start = () => {
    ChronosAlarms.startTimer(ms);
    setDigits('');
    onStarted();
  };

  return (
    <Column horizontalAlignment="center" modifiers={[fillMaxWidth()]}>
      {showName ? (
        <>
          <TimerName style={style} look={look} color={colors.onSurfaceVariant} variant="titleMedium" />
          <Spacer modifiers={[height(4)]} />
        </>
      ) : null}
      <Row verticalAlignment="bottom">
        {group(0, 'h')}
        {group(2, 'm')}
        {group(4, 's')}
      </Row>
      <Spacer modifiers={[height(14)]} />
      <Row horizontalArrangement={{ spacedBy: 8 }}>
        {PRESETS.map((minutes) => (
          <MorphButton
            key={minutes}
            width={78}
            height={40}
            label={`${minutes} min`}
            fontSize={15}
            containerColor={colors.secondaryContainer}
            contentColor={colors.onSecondaryContainer}
            onPress={() => setDigits(presetDigits(minutes))}
          />
        ))}
      </Row>
      <Spacer modifiers={[height(20)]} />
      <Column verticalArrangement={{ spacedBy: GAP }}>
        {[0, 1, 2, 3].map((row) => (
          <Row key={row} horizontalArrangement={{ spacedBy: GAP }}>
            {KEYS.slice(row * 3, row * 3 + 3).map((key) =>
              key === 'back' ? (
                <MorphButton
                  key={key}
                  width={keyWidth}
                  height={68}
                  icon="backspace"
                  accessibilityLabel="Delete"
                  iconSize={28}
                  containerColor={colors.tertiaryContainer}
                  contentColor={colors.onTertiaryContainer}
                  onPress={() => setDigits((d) => d.slice(0, -1))}
                />
              ) : (
                <MorphButton
                  key={key}
                  width={keyWidth}
                  height={68}
                  label={key}
                  display
                  fontSize={30}
                  containerColor={colors.surfaceContainerHigh}
                  contentColor={colors.onSurface}
                  onPress={() => type(key)}
                />
              ),
            )}
          </Row>
        ))}
      </Column>
      <Spacer modifiers={[height(20)]} />
      <Row horizontalArrangement={{ spacedBy: GAP }} verticalAlignment="center">
        {onCancel ? (
          <MorphButton
            width={keyWidth}
            height={80}
            icon="close"
            label="Back"
            fontSize={18}
            containerColor={colors.surfaceContainerHigh}
            contentColor={colors.onSurfaceVariant}
            onPress={onCancel}
          />
        ) : null}
        <AnimatedVisibility
          visible={ms > 0}
          enterTransition={EnterTransition.scaleIn({ initialScale: 0.4 }).plus(EnterTransition.fadeIn())}
          exitTransition={ExitTransition.scaleOut({ targetScale: 0.4 }).plus(ExitTransition.fadeOut())}>
          <MorphButton
            width={keyWidth * 2 + GAP}
            height={80}
            icon="play"
            label="Start"
            iconSize={30}
            fontSize={22}
            containerColor={look.accent}
            contentColor={look.onAccent}
            onPress={start}
          />
        </AnimatedVisibility>
      </Row>
    </Column>
  );
}

function faceColors(look: TimerLook, track: string) {
  return {
    accentColor: look.accent,
    containerColor: look.container,
    onContainerColor: look.onContainer,
    trackColor: track,
    alertColor: look.alert,
    alertContainerColor: look.alertContainer,
    onAlertContainerColor: look.onAlertContainer,
  };
}

function AddTimerButton({ onAdd }: { onAdd?: () => void }) {
  const { colors } = useTheme();
  if (!onAdd) {
    return (
      <Txt variant="bodyMedium" color={colors.onSurfaceVariant}>
        {`Up to ${MAX_TIMERS} timers can run at once`}
      </Txt>
    );
  }
  return (
    <MorphButton
      width={188}
      height={56}
      icon="add"
      label="Add timer"
      fontSize={17}
      containerColor={colors.secondaryContainer}
      contentColor={colors.onSecondaryContainer}
      onPress={onAdd}
    />
  );
}

/** One timer: the large face, with no name since there is nothing to tell it from. */
function SingleTimer({ timer, onAdd }: { timer: TimerState; onAdd?: () => void }) {
  const theme = useTheme();
  const { colors } = theme;
  const look = timerLook(timer.style, theme);
  const { width } = useWindowDimensions();
  const running = timer.status === 'running';
  const ringing = timer.status === 'ringing';
  const face = Math.min(width - 56, 320);

  return (
    <Column horizontalAlignment="center" modifiers={[fillMaxWidth()]}>
      <Spacer modifiers={[height(8)]} />
      <TimerFace timerId={timer.id} size={face} {...faceColors(look, colors.surfaceContainerHighest)} />
      <Spacer modifiers={[height(36)]} />
      {ringing ? (
        <Row verticalAlignment="center" horizontalArrangement={{ spacedBy: GAP }}>
          <MorphButton
            width={112}
            height={80}
            label="+1 min"
            fontSize={18}
            containerColor={colors.surfaceContainerHigh}
            contentColor={colors.onSurface}
            onPress={() => ChronosAlarms.addTimerMinute(timer.id)}
          />
          <MorphButton
            width={176}
            height={80}
            icon="stop"
            label="Stop"
            iconSize={28}
            fontSize={22}
            containerColor={look.alert}
            contentColor={look.onAlert}
            onPress={() => ChronosAlarms.resetTimer(timer.id)}
          />
        </Row>
      ) : (
        <Row verticalAlignment="center" horizontalArrangement={{ spacedBy: GAP }}>
          <MorphButton
            width={72}
            height={72}
            icon="close"
            accessibilityLabel="Cancel timer"
            containerColor={colors.surfaceContainerHigh}
            contentColor={colors.onSurfaceVariant}
            onPress={() => ChronosAlarms.resetTimer(timer.id)}
          />
          <MorphButton
            width={144}
            height={88}
            // A squircle while running, a full pill while paused.
            roundness={running ? 0.3 : 0.5}
            icon={running ? 'pause' : 'play'}
            accessibilityLabel={running ? 'Pause' : 'Resume'}
            iconSize={36}
            containerColor={running ? look.container : look.accent}
            contentColor={running ? look.onContainer : look.onAccent}
            onPress={() => (running ? ChronosAlarms.pauseTimer(timer.id) : ChronosAlarms.resumeTimer(timer.id))}
          />
          <MorphButton
            width={96}
            height={72}
            label="+1 min"
            fontSize={17}
            containerColor={colors.secondaryContainer}
            contentColor={colors.onSecondaryContainer}
            onPress={() => ChronosAlarms.addTimerMinute(timer.id)}
          />
        </Row>
      )}
      <Spacer modifiers={[height(28)]} />
      <AddTimerButton onAdd={onAdd} />
    </Column>
  );
}

/** Two or more timers, as a grid of cards or a list, whichever was picked last. */
function TimerCollection({ timers, onAdd }: { timers: TimerState[]; onAdd?: () => void }) {
  const { settings, saveSettings } = useAlarms();
  const layout: TimerLayout = settings.timerLayout ?? 'grid';
  const { width } = useWindowDimensions();
  const full = width - SIDE * 2;
  const half = Math.floor((full - GAP) / 2);
  const rows: TimerState[][] = [];
  if (layout === 'grid') for (let i = 0; i < timers.length; i += 2) rows.push(timers.slice(i, i + 2));

  return (
    <Column
      horizontalAlignment="center"
      verticalArrangement={{ spacedBy: GAP }}
      modifiers={[fillMaxWidth(), padding(SIDE, 0, SIDE, 0)]}>
      <SingleChoiceSegmentedButtonRow modifiers={[fillMaxWidth()]}>
        {(
          [
            ['grid', 'Grid'],
            ['list', 'List'],
          ] as const
        ).map(([value, text]) => (
          <SegmentedButton key={value} selected={layout === value} onClick={() => saveSettings({ timerLayout: value })}>
            <SegmentedButton.Label>
              <Txt variant="labelLarge">{text}</Txt>
            </SegmentedButton.Label>
          </SegmentedButton>
        ))}
      </SingleChoiceSegmentedButtonRow>
      {layout === 'grid'
        ? rows.map((row) => (
            <Row key={row.map((t) => t.id).join()} horizontalArrangement={{ spacedBy: GAP }} modifiers={[fillMaxWidth()]}>
              {row.map((t) => (
                <GridCard key={t.id} timer={t} width={half} />
              ))}
            </Row>
          ))
        : timers.map((t) => <ListCard key={t.id} timer={t} width={full} />)}
      <Spacer modifiers={[height(8)]} />
      <AddTimerButton onAdd={onAdd} />
    </Column>
  );
}

/** Cancel, pause or resume, and +1 min; or +1 min and Stop while ringing. Fits [width]. */
function CardControls({ timer, look, width }: { timer: TimerState; look: TimerLook; width: number }) {
  const { colors } = useTheme();
  const running = timer.status === 'running';
  const name = nameOf(timer.style);
  const third = Math.floor((width - 16) / 3);

  if (timer.status === 'ringing') {
    return (
      <Row horizontalArrangement={{ spacedBy: 8 }}>
        <MorphButton
          width={Math.floor((width - 8) * 0.42)}
          height={48}
          label="+1 min"
          accessibilityLabel={`Add 1 minute to ${name}`}
          fontSize={14}
          containerColor={colors.surfaceContainerHigh}
          contentColor={colors.onSurface}
          onPress={() => ChronosAlarms.addTimerMinute(timer.id)}
        />
        <MorphButton
          width={Math.floor((width - 8) * 0.58)}
          height={48}
          icon="stop"
          label="Stop"
          accessibilityLabel={`Stop ${name}`}
          iconSize={20}
          fontSize={15}
          containerColor={look.alert}
          contentColor={look.onAlert}
          onPress={() => ChronosAlarms.resetTimer(timer.id)}
        />
      </Row>
    );
  }
  return (
    <Row horizontalArrangement={{ spacedBy: 8 }}>
      <MorphButton
        width={third}
        height={48}
        icon="close"
        iconSize={20}
        accessibilityLabel={`Cancel ${name}`}
        containerColor={colors.surfaceContainerHigh}
        contentColor={colors.onSurfaceVariant}
        onPress={() => ChronosAlarms.resetTimer(timer.id)}
      />
      <MorphButton
        width={third}
        height={48}
        roundness={running ? 0.3 : 0.5}
        icon={running ? 'pause' : 'play'}
        iconSize={22}
        accessibilityLabel={`${running ? 'Pause' : 'Resume'} ${name}`}
        containerColor={running ? look.container : look.accent}
        contentColor={running ? look.onContainer : look.onAccent}
        onPress={() => (running ? ChronosAlarms.pauseTimer(timer.id) : ChronosAlarms.resumeTimer(timer.id))}
      />
      <MorphButton
        width={third}
        height={48}
        label="+1"
        accessibilityLabel={`Add 1 minute to ${name}`}
        fontSize={15}
        containerColor={colors.secondaryContainer}
        contentColor={colors.onSecondaryContainer}
        onPress={() => ChronosAlarms.addTimerMinute(timer.id)}
      />
    </Row>
  );
}

/** Card chrome: a ringing card lights up in its own container color. */
function cardModifiers(width: number, ringing: boolean, look: TimerLook, rest: string) {
  return [widthMod(width), clip(Shapes.RoundedCorner(28)), background(ringing ? look.container : rest)];
}

function GridCard({ timer, width }: { timer: TimerState; width: number }) {
  const theme = useTheme();
  const { colors } = theme;
  const look = timerLook(timer.style, theme);
  const ringing = timer.status === 'ringing';
  const inner = width - 24;

  return (
    <Column
      horizontalAlignment="center"
      modifiers={[...cardModifiers(width, ringing, look, colors.surfaceContainerLow), padding(12, 14, 12, 12)]}>
      <TimerName style={timer.style} look={look} color={ringing ? look.onContainer : colors.onSurface} />
      <Spacer modifiers={[height(10)]} />
      <TimerFace timerId={timer.id} size={inner} {...faceColors(look, colors.surfaceContainerHighest)} />
      <Spacer modifiers={[height(12)]} />
      <CardControls timer={timer} look={look} width={inner} />
    </Column>
  );
}

const LIST_FACE = 112;

function ListCard({ timer, width }: { timer: TimerState; width: number }) {
  const theme = useTheme();
  const { colors } = theme;
  const look = timerLook(timer.style, theme);
  const ringing = timer.status === 'ringing';
  const side = width - 24 - LIST_FACE - 16;

  return (
    <Row
      verticalAlignment="center"
      horizontalArrangement={{ spacedBy: 16 }}
      modifiers={[...cardModifiers(width, ringing, look, colors.surfaceContainerLow), padding(12, 12, 12, 12)]}>
      <TimerFace timerId={timer.id} size={LIST_FACE} {...faceColors(look, colors.surfaceContainerHighest)} />
      <Column modifiers={[weight(1)]}>
        <TimerName
          style={timer.style}
          look={look}
          color={ringing ? look.onContainer : colors.onSurface}
          variant="titleMedium"
        />
        <Spacer modifiers={[height(2)]} />
        <Txt variant="bodyMedium" color={ringing ? look.onContainer : colors.onSurfaceVariant} maxLines={1}>
          {statusOf(timer)}
        </Txt>
        <Spacer modifiers={[height(10)]} />
        <CardControls timer={timer} look={look} width={side} />
      </Column>
    </Row>
  );
}
