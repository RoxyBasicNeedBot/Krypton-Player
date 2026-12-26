import React from "react";
import * as m from "motion/react-m";
import type { PlayerTheme } from "../../../theme/liquidGlass/preferences";
import { useMotionAllowed } from "../../motion/useMotionAllowed";
import { resolveMorphTransition } from "../../common/morphIconPrimitives";
import { PLAY_PAUSE_MORPH_PATHS } from "./playPauseMorphPaths";

/** Symmetrically organic curve for smooth Play <-> Pause vector contour morphing. */
const LIQUID_MORPH_EASE: [number, number, number, number] = [0.4, 0, 0.2, 1];

export interface PlayPauseMorphIconProps {
  /** Current paused state (true = Play logo shown, false = Pause). */
  paused: boolean;
  /** Active UI theme (unified "liquid metal" choreography across all themes). */
  theme?: PlayerTheme;
  /** SVG icon size in pixels (default 32). */
  size?: number;
  /** Optional extra CSS class. */
  className?: string;
}

/**
 * Animated Play <-> Pause icon button based on the Krypton Player emblem.
 *
 * Uses a unified symmetric morphing choreography across all themes:
 * - Play -> Pause: left spear accent retracts into the core of the left pause bar
 *   while the center play ring and right wing unfold into clean rounded pause bars.
 * - Pause -> Play: both rounded pause bars return to the center ring and right wing,
 *   while the left spear accent blooms back out with a subtle delay.
 */
export const PlayPauseMorphIcon: React.FC<PlayPauseMorphIconProps> = React.memo(({
  paused,
  size = 32,
  className = "control-btn__app-play-icon",
}) => {
  const motionAllowed = useMotionAllowed();

  // Toward Pause, outer arc and top lobe retract slightly faster (0.24s)
  // to avoid edge jaggies; toward Play, slightly later (0.03s delay).
  const accentTransition = resolveMorphTransition(
    motionAllowed,
    paused
      ? { duration: 0.27, delay: 0.03, ease: LIQUID_MORPH_EASE }
      : { duration: 0.24, ease: LIQUID_MORPH_EASE },
  );
  const bodyTransition = resolveMorphTransition(motionAllowed, {
    duration: 0.3,
    ease: LIQUID_MORPH_EASE,
  });

  return (
    <svg
      xmlns="http://www.w3.org/2000/svg"
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="currentColor"
      stroke="none"
      shapeRendering="auto"
      className={className}
      aria-hidden="true"
      style={{ overflow: "visible", shapeRendering: "auto" }}
    >
      {/* Center play ring forms the left rounded pause bar */}
      <m.path
        initial={false}
        animate={{
          d: paused
            ? PLAY_PAUSE_MORPH_PATHS.outerWavePlay
            : PLAY_PAUSE_MORPH_PATHS.outerWavePause,
        }}
        transition={bodyTransition}
      />

      {/* Left spear accent tucks smoothly into the core of the left pause bar */}
      <m.path
        initial={false}
        animate={{
          d: paused
            ? PLAY_PAUSE_MORPH_PATHS.topLobePlay
            : PLAY_PAUSE_MORPH_PATHS.topLobePause,
        }}
        transition={accentTransition}
      />

      {/* Right wing chevron forms the right rounded pause bar */}
      <m.path
        initial={false}
        animate={{
          d: paused
            ? PLAY_PAUSE_MORPH_PATHS.innerWavePlay
            : PLAY_PAUSE_MORPH_PATHS.innerWavePause,
        }}
        transition={bodyTransition}
      />

      {/* Zero-area anchor matching APP_PLAY_ICON_PATHS[3] */}
      <m.path
        initial={false}
        fillRule="evenodd"
        clipRule="evenodd"
        animate={{
          d: paused
            ? PLAY_PAUSE_MORPH_PATHS.triPlay
            : PLAY_PAUSE_MORPH_PATHS.triPause,
        }}
        transition={bodyTransition}
      />
    </svg>
  );
});

PlayPauseMorphIcon.displayName = "PlayPauseMorphIcon";
