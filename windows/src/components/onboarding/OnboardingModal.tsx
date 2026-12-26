import { useCallback, useEffect, useRef, useState } from "react";
import { invoke } from "@tauri-apps/api/core";
import { useMotionAllowed } from "../motion/useMotionAllowed";
import { DotGridField } from "../player/empty-screen/DotGridField";
import { EtherBrandMark } from "../player/empty-screen/EtherBrandMark";
import { StaticBrandSvg } from "../player/empty-screen/StaticBrandSvg";
import type { EmptyScreenPalette } from "../player/empty-screen/emptyScreenTypes";
import type { OnboardingState } from "../../types/hub";

const START_SCREEN_PALETTE: EmptyScreenPalette = {
  accent: { r: 127, g: 199, b: 255 },
  accentHighlight: { r: 183, g: 224, b: 255 },
  brandBase: { r: 248, g: 250, b: 252 },
};

const EXIT_TRANSITION_MS = 280;

interface OnboardingModalProps {
  initialState?: OnboardingState | null;
  onComplete: (state: OnboardingState) => void;
}

function isStartSurfaceInteractive(
  target: EventTarget | null,
  eventType: "move" | "down",
): boolean {
  if (!(target instanceof Element)) {
    return false;
  }
  if (target.closest(".titlebar")) {
    return false;
  }
  if (eventType === "down" && target.closest("button, a, input, [role='button']")) {
    return false;
  }
  return Boolean(target.closest(".kp-start"));
}

/**
 * Single-screen frameless Krypton Player Start screen matching the approved
 * splash aesthetic (ice-blue mini-logo Dot Grid + Liquid Ether wordmark + Start pill).
 */
export function OnboardingModal({ initialState, onComplete }: OnboardingModalProps) {
  const motionAllowed = useMotionAllowed();
  const containerRef = useRef<HTMLDivElement | null>(null);
  const startingRef = useRef(false);
  const mountedRef = useRef(true);
  const exitTimerRef = useRef<number | null>(null);

  const [shaderReady, setShaderReady] = useState(false);
  const [exiting, setExiting] = useState(false);
  const [size, setSize] = useState<{ w: number; h: number }>(() => ({
    w: typeof window !== "undefined" ? Math.max(1, Math.round(window.innerWidth)) : 1280,
    h: typeof window !== "undefined" ? Math.max(1, Math.round(window.innerHeight)) : 750,
  }));

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
      if (exitTimerRef.current !== null) {
        window.clearTimeout(exitTimerRef.current);
        exitTimerRef.current = null;
      }
    };
  }, []);

  useEffect(() => {
    const el = containerRef.current;
    if (!el) return;

    const measure = () => {
      const rect = el.getBoundingClientRect();
      setSize((prev) => {
        const w = Math.max(1, Math.round(rect.width));
        const h = Math.max(1, Math.round(rect.height));
        return prev.w === w && prev.h === h ? prev : { w, h };
      });
    };
    measure();

    const resizeObserver = new ResizeObserver(measure);
    resizeObserver.observe(el);
    return () => {
      resizeObserver.disconnect();
    };
  }, []);

  const handleShaderReady = useCallback(() => {
    setShaderReady(true);
  }, []);

  const handleStart = useCallback(async () => {
    if (startingRef.current) return;
    startingRef.current = true;
    setExiting(true);

    const folders = initialState?.library_video_folders ?? [];
    const scanDefaults = initialState?.library_scan_defaults ?? true;
    const defaultFolders = initialState?.default_folders ?? [];

    const fallbackState: OnboardingState = {
      onboarding_completed: true,
      library_video_folders: folders,
      library_scan_defaults: scanDefaults,
      default_folders: defaultFolders,
    };

    const completePromise = invoke<OnboardingState>("complete_onboarding", {
      folders,
      scanDefaults,
    }).catch((err) => {
      console.error("Failed to complete onboarding:", err);
      return fallbackState;
    });

    const delayMs = motionAllowed ? EXIT_TRANSITION_MS : 0;
    const delayPromise = new Promise<void>((resolve) => {
      if (delayMs === 0) {
        resolve();
        return;
      }
      exitTimerRef.current = window.setTimeout(() => {
        exitTimerRef.current = null;
        resolve();
      }, delayMs);
    });

    const [nextState] = await Promise.all([completePromise, delayPromise]);
    if (mountedRef.current) {
      onComplete(nextState);
    }
  }, [initialState, motionAllowed, onComplete]);

  return (
    <div
      ref={containerRef}
      className={`kp-start${exiting ? " kp-start--exiting" : ""}`}
      role="dialog"
      aria-modal="true"
      aria-label="Krypton Player"
      onClick={(e) => e.stopPropagation()}
      onAuxClick={(e) => e.stopPropagation()}
      onContextMenu={(e) => e.stopPropagation()}
      onWheel={(e) => e.stopPropagation()}
    >
      <DotGridField
        width={size.w}
        height={size.h}
        palette={START_SCREEN_PALETTE}
        motionAllowed={motionAllowed && !exiting}
        containerRef={containerRef}
        isInteractiveTarget={isStartSurfaceInteractive}
      />

      {!shaderReady && (
        <div
          className="empty-screen__brand empty-screen__brand--static"
          aria-hidden="true"
        >
          <StaticBrandSvg />
        </div>
      )}

      <div
        className={`empty-screen__brand empty-screen__brand--live kp-start__brand${
          shaderReady ? " kp-start__brand--ready" : ""
        }`}
      >
        <EtherBrandMark
          palette={START_SCREEN_PALETTE}
          motionAllowed={motionAllowed}
          paused={exiting}
          onReady={handleShaderReady}
        />
      </div>

      <div className="kp-start__actions">
        <button
          type="button"
          className="empty-screen__btn empty-screen__btn--primary kp-start__btn"
          disabled={exiting}
          onClick={() => void handleStart()}
        >
          Start
        </button>
      </div>
    </div>
  );
}
