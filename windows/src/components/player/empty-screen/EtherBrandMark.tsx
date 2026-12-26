import { memo, useEffect, useRef, useState } from "react";
import { EtherBrandRenderer } from "./EtherBrandRenderer";
import type { EmptyScreenPalette } from "./emptyScreenTypes";
import {
  BRAND_WORDMARK_FONT_SIZE,
  BRAND_WORDMARK_TEXT,
  StaticBrandSvg,
} from "./StaticBrandSvg";

const STATIC_POSE_TIME_SECONDS = 2.2;
const REVEAL_DURATION_SECONDS = 0.85;
const AMBIENT_FRAME_INTERVAL_MS = 32; // ~30 FPS lazy idle drift
const INTERACTIVE_FRAME_INTERVAL_MS = 16; // ~60 FPS entrance reveal

function easeOutCubic(t: number): number {
  const clamped = Math.max(0, Math.min(1, t));
  const inv = 1 - clamped;
  return 1 - inv * inv * inv;
}

export interface EtherBrandMarkProps {
  readonly palette: EmptyScreenPalette;
  readonly motionAllowed: boolean;
  readonly paused?: boolean;
  readonly onReady?: () => void;
}

/**
 * Renders the Krypton Player splash wordmark using a low-power WebGL Liquid Ether
 * curl-fluid shader. Starts seamlessly matching the static vector SVG (`u_reveal = 0`)
 * and melts smoothly into flowing Liquid Ether over `REVEAL_DURATION_SECONDS`.
 */
export const EtherBrandMark = memo(function EtherBrandMark({
  palette,
  motionAllowed,
  paused = false,
  onReady,
}: EtherBrandMarkProps) {
  const [webglFallback, setWebglFallback] = useState(false);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const rendererRef = useRef<EtherBrandRenderer | null>(null);
  const paletteRef = useRef<EmptyScreenPalette>(palette);
  const motionAllowedRef = useRef<boolean>(motionAllowed);
  const pausedRef = useRef<boolean>(paused);
  const onReadyRef = useRef(onReady);
  const firstFramePaintedRef = useRef<boolean>(false);
  const cssWidthRef = useRef<number>(320);

  const rafIdRef = useRef<number | null>(null);
  const lastDrawTimestampRef = useRef<number>(0);
  const lastTickRef = useRef<number>(0);
  const accumulatedTimeRef = useRef<number>(STATIC_POSE_TIME_SECONDS);
  const revealElapsedRef = useRef<number>(motionAllowed ? 0 : REVEAL_DURATION_SECONDS);
  const pointerUvRef = useRef<{ x: number; y: number }>({ x: 0.5, y: 0.5 });
  const targetPointerUvRef = useRef<{ x: number; y: number }>({ x: 0.5, y: 0.5 });
  const pointerVelRef = useRef<{ x: number; y: number }>({ x: 0, y: 0 });
  const wakeEnergyRef = useRef<number>(0);
  const hasPointerRef = useRef<boolean>(false);
  const lastPointerSampleRef = useRef<{ x: number; y: number; time: number } | null>(null);
  const isWindowFocusedRef = useRef<boolean>(
    typeof document !== "undefined" ? document.hasFocus() : true,
  );

  paletteRef.current = palette;
  motionAllowedRef.current = motionAllowed;
  pausedRef.current = paused;
  onReadyRef.current = onReady;

  const renderSingleFrame = useRef<() => void>(() => {});
  const stopLoop = useRef<() => void>(() => {});
  const syncLoopState = useRef<() => void>(() => {});

  renderSingleFrame.current = () => {
    const renderer = rendererRef.current;
    if (!renderer || !renderer.isAvailable()) return;
    const reveal = motionAllowedRef.current
      ? easeOutCubic(revealElapsedRef.current / REVEAL_DURATION_SECONDS)
      : 1;
    renderer.renderFrame(
      cssWidthRef.current,
      accumulatedTimeRef.current,
      pointerUvRef.current.x,
      pointerUvRef.current.y,
      pointerVelRef.current.x,
      pointerVelRef.current.y,
      wakeEnergyRef.current,
      reveal,
      paletteRef.current.accent,
    );
    if (!firstFramePaintedRef.current) {
      firstFramePaintedRef.current = true;
      onReadyRef.current?.();
    }
  };

  stopLoop.current = () => {
    if (rafIdRef.current !== null) {
      cancelAnimationFrame(rafIdRef.current);
      rafIdRef.current = null;
    }
    lastTickRef.current = 0;
    lastDrawTimestampRef.current = 0;
  };

  syncLoopState.current = () => {
    const shouldAnimate =
      !pausedRef.current &&
      motionAllowedRef.current &&
      !document.hidden &&
      isWindowFocusedRef.current &&
      rendererRef.current?.isAvailable() === true;

    if (!shouldAnimate) {
      stopLoop.current();
      renderSingleFrame.current();
      return;
    }

    if (rafIdRef.current !== null) return;

    const tick = (now: number) => {
      rafIdRef.current = null;
      if (
        pausedRef.current ||
        !motionAllowedRef.current ||
        document.hidden ||
        !isWindowFocusedRef.current
      ) {
        lastTickRef.current = 0;
        lastDrawTimestampRef.current = 0;
        return;
      }

      const prevDraw = lastDrawTimestampRef.current;
      const isRevealing = revealElapsedRef.current < REVEAL_DURATION_SECONDS;
      const isPointerActive = wakeEnergyRef.current > 0.01;
      const targetInterval =
        isRevealing || isPointerActive
          ? INTERACTIVE_FRAME_INTERVAL_MS
          : AMBIENT_FRAME_INTERVAL_MS;

      if (prevDraw === 0 || now - prevDraw >= targetInterval - 2) {
        lastDrawTimestampRef.current = now;
        const prev = lastTickRef.current;
        lastTickRef.current = now;
        const dt = prev > 0 ? Math.min(0.08, (now - prev) * 0.001) : 1 / 60;
        accumulatedTimeRef.current += dt;
        if (isRevealing) {
          revealElapsedRef.current = Math.min(
            REVEAL_DURATION_SECONDS,
            revealElapsedRef.current + dt,
          );
        }
        if (hasPointerRef.current || wakeEnergyRef.current > 0) {
          const follow = 1 - Math.exp(-12 * dt);
          pointerUvRef.current.x +=
            (targetPointerUvRef.current.x - pointerUvRef.current.x) * follow;
          pointerUvRef.current.y +=
            (targetPointerUvRef.current.y - pointerUvRef.current.y) * follow;
          const velDecay = Math.exp(-5.5 * dt);
          pointerVelRef.current.x *= velDecay;
          pointerVelRef.current.y *= velDecay;
          wakeEnergyRef.current *= Math.exp(-2.1 * dt);
          if (
            wakeEnergyRef.current < 0.008 &&
            Math.hypot(pointerVelRef.current.x, pointerVelRef.current.y) < 0.008
          ) {
            wakeEnergyRef.current = 0;
            pointerVelRef.current.x = 0;
            pointerVelRef.current.y = 0;
          }
        }

        renderSingleFrame.current();
      }

      rafIdRef.current = requestAnimationFrame(tick);
    };

    rafIdRef.current = requestAnimationFrame(tick);
  };

  useEffect(() => {
    if (webglFallback) {
      onReadyRef.current?.();
      return;
    }
    const canvas = canvasRef.current;
    if (!canvas) return;

    const renderer = new EtherBrandRenderer(canvas);
    if (!renderer.isAvailable()) {
      renderer.dispose();
      setWebglFallback(true);
      onReadyRef.current?.();
      return;
    }
    rendererRef.current = renderer;

    const measureCanvas = () => {
      const rect = canvas.getBoundingClientRect();
      if (rect.width > 0) {
        cssWidthRef.current = rect.width;
        renderSingleFrame.current();
      }
    };
    measureCanvas();

    const resizeObserver = new ResizeObserver(measureCanvas);
    resizeObserver.observe(canvas);

    let disposed = false;
    if (typeof document !== "undefined" && document.fonts) {
      const fontSpec = `400 ${BRAND_WORDMARK_FONT_SIZE}px 'Permanent Marker'`;
      void Promise.allSettled([
        document.fonts.load(fontSpec, BRAND_WORDMARK_TEXT),
        document.fonts.ready,
      ]).then(() => {
        if (disposed || rendererRef.current !== renderer) return;
        renderer.invalidateMask();
        renderSingleFrame.current();
      });
    }

    const resetPointerWake = () => {
      hasPointerRef.current = false;
      lastPointerSampleRef.current = null;
      pointerUvRef.current.x = 0.5;
      pointerUvRef.current.y = 0.5;
      targetPointerUvRef.current.x = 0.5;
      targetPointerUvRef.current.y = 0.5;
      pointerVelRef.current.x = 0;
      pointerVelRef.current.y = 0;
      wakeEnergyRef.current = 0;
    };

    const handlePointerMove = (event: PointerEvent) => {
      if (
        pausedRef.current ||
        !motionAllowedRef.current ||
        document.hidden ||
        !isWindowFocusedRef.current
      ) {
        return;
      }
      const rect = canvas.getBoundingClientRect();
      if (rect.width <= 0 || rect.height <= 0) return;

      const rawUvX = (event.clientX - rect.left) / rect.width;
      const rawUvY = (event.clientY - rect.top) / rect.height;
      const dxOutside = rawUvX < 0 ? -rawUvX : rawUvX > 1 ? rawUvX - 1 : 0;
      const dyOutside = (rawUvY < 0 ? -rawUvY : rawUvY > 1 ? rawUvY - 1 : 0) * 0.45;
      const outsideDist = Math.hypot(dxOutside, dyOutside);
      if (outsideDist > 0.55) {
        lastPointerSampleRef.current = null;
        return;
      }

      const proximity = Math.max(0, 1 - outsideDist / 0.55);
      const uvX = Math.max(-0.5, Math.min(1.5, rawUvX));
      const uvY = Math.max(-0.8, Math.min(1.8, rawUvY));
      const now = performance.now();

      const prevSample = lastPointerSampleRef.current;
      if (prevSample) {
        const dt = Math.max(0.008, (now - prevSample.time) * 0.001);
        const rawVx = Math.max(-2.2, Math.min(2.2, (uvX - prevSample.x) / dt));
        const rawVy = Math.max(-2.2, Math.min(2.2, (uvY - prevSample.y) / dt));
        pointerVelRef.current.x = pointerVelRef.current.x * 0.4 + rawVx * 0.6;
        pointerVelRef.current.y = pointerVelRef.current.y * 0.4 + rawVy * 0.6;
        const speed = Math.hypot(rawVx, rawVy);
        const nextEnergy = Math.min(1.15, proximity * (0.42 + speed * 0.38));
        if (nextEnergy > wakeEnergyRef.current) {
          wakeEnergyRef.current = nextEnergy;
        }
      } else {
        pointerUvRef.current.x = uvX;
        pointerUvRef.current.y = uvY;
        const entryEnergy = Math.min(0.85, proximity * 0.55);
        if (entryEnergy > wakeEnergyRef.current) {
          wakeEnergyRef.current = entryEnergy;
        }
      }

      targetPointerUvRef.current.x = uvX;
      targetPointerUvRef.current.y = uvY;
      hasPointerRef.current = true;
      lastPointerSampleRef.current = { x: uvX, y: uvY, time: now };
      syncLoopState.current();
    };

    const handlePointerLeave = () => {
      hasPointerRef.current = false;
      lastPointerSampleRef.current = null;
    };

    const handleFocus = () => {
      isWindowFocusedRef.current = true;
      syncLoopState.current();
    };

    const handleBlur = () => {
      isWindowFocusedRef.current = false;
      resetPointerWake();
      stopLoop.current();
    };

    const handleVisibilityChange = () => {
      syncLoopState.current();
    };

    const handleContextLost = (event: Event) => {
      event.preventDefault();
      stopLoop.current();
    };

    const handleContextRestored = () => {
      if (renderer.handleContextRestored()) {
        renderSingleFrame.current();
        syncLoopState.current();
      } else {
        setWebglFallback(true);
      }
    };

    canvas.addEventListener("webglcontextlost", handleContextLost);
    canvas.addEventListener("webglcontextrestored", handleContextRestored);
    window.addEventListener("pointermove", handlePointerMove, { passive: true });
    document.documentElement.addEventListener("mouseleave", handlePointerLeave);
    window.addEventListener("focus", handleFocus);
    window.addEventListener("blur", handleBlur);
    document.addEventListener("visibilitychange", handleVisibilityChange);

    syncLoopState.current();

    return () => {
      disposed = true;
      stopLoop.current();
      resizeObserver.disconnect();
      canvas.removeEventListener("webglcontextlost", handleContextLost);
      canvas.removeEventListener("webglcontextrestored", handleContextRestored);
      window.removeEventListener("pointermove", handlePointerMove);
      document.documentElement.removeEventListener("mouseleave", handlePointerLeave);
      window.removeEventListener("focus", handleFocus);
      window.removeEventListener("blur", handleBlur);
      document.removeEventListener("visibilitychange", handleVisibilityChange);
      renderer.dispose();
      rendererRef.current = null;
    };
  }, [webglFallback]);

  useEffect(() => {
    renderSingleFrame.current();
  }, [palette]);

  useEffect(() => {
    if (!motionAllowed) {
      revealElapsedRef.current = REVEAL_DURATION_SECONDS;
      hasPointerRef.current = false;
      lastPointerSampleRef.current = null;
      pointerUvRef.current.x = 0.5;
      pointerUvRef.current.y = 0.5;
      targetPointerUvRef.current.x = 0.5;
      targetPointerUvRef.current.y = 0.5;
      pointerVelRef.current.x = 0;
      pointerVelRef.current.y = 0;
      wakeEnergyRef.current = 0;
    }
    syncLoopState.current();
  }, [motionAllowed, paused]);

  if (webglFallback) {
    return <StaticBrandSvg />;
  }

  return (
    <canvas
      ref={canvasRef}
      className="empty-screen__brand-canvas"
      role="img"
      aria-label="Krypton Player"
    />
  );
});
