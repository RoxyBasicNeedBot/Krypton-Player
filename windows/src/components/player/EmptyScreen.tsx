import { lazy, Suspense, useCallback, useEffect, useRef, useState } from "react";
import { invoke } from "@tauri-apps/api/core";
import { Check, FolderOpen, Settings } from "lucide-react";
import { useTranslation } from "../../i18n/LanguageContext";
import { StaticBrandSvg } from "./empty-screen/StaticBrandSvg";

const EmptyScreenInteractive = lazy(
  () => import("./empty-screen/EmptyScreenInteractive"),
);

export interface EmptyScreenProps {
  /** Pauses background splash effects when an opaque modal covers the player. */
  readonly paused?: boolean;
  readonly onOpenFile?: () => void;
  readonly onOpenSettings?: () => void;
}

/**
 * Zero-overhead idle splash screen:
 * 1. Paints the vector Krypton Player brand wordmark immediately on frame 0 (<0.1ms).
 * 2. Defers loading the interactive Dot Grid + Liquid Ether WebGL chunk (~55ms)
 *    so launching straight into a video skips WebGL compilation completely.
 * 3. Replaces the identical-geometry static SVG seamlessly once WebGL paints its first frame
 *    at `u_reveal = 0`, then smoothly reveals Liquid Ether inside the shader over 850ms.
 */
export function EmptyScreen({
  paused = false,
  onOpenFile,
  onOpenSettings,
}: EmptyScreenProps) {
  const { locale } = useTranslation();
  const isRu = locale === "ru";
  const containerRef = useRef<HTMLDivElement | null>(null);
  const [interactiveEnabled, setInteractiveEnabled] = useState(false);
  const [shaderReady, setShaderReady] = useState(false);

  const handleShaderReady = useCallback(() => {
    setShaderReady(true);
  }, []);

  const handleSetAsDefault = useCallback(async () => {
    try {
      await invoke("register_file_associations", { locale });
    } catch (err) {
      console.error("Failed to register file associations:", err);
    }
    try {
      await invoke("open_default_apps_settings");
    } catch (err) {
      console.error("Failed to open Windows Default Apps:", err);
    }
  }, [locale]);

  useEffect(() => {
    let cancelled = false;
    const timerId = setTimeout(() => {
      if (!cancelled) {
        setInteractiveEnabled(true);
      }
    }, 55);

    return () => {
      cancelled = true;
      clearTimeout(timerId);
    };
  }, []);

  return (
    <div ref={containerRef} className="empty-screen">
      {!shaderReady && (
        <div className="empty-screen__brand empty-screen__brand--static">
          <StaticBrandSvg />
        </div>
      )}
      {interactiveEnabled && (
        <Suspense fallback={null}>
          <EmptyScreenInteractive
            containerRef={containerRef}
            paused={paused}
            onShaderReady={handleShaderReady}
          />
        </Suspense>
      )}
      <div
        className="empty-screen__actions"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="empty-screen__buttons">
          <button
            type="button"
            className="empty-screen__btn empty-screen__btn--primary"
            onClick={(e) => {
              e.stopPropagation();
              onOpenFile?.();
            }}
          >
            <FolderOpen size={16} strokeWidth={1.9} aria-hidden="true" />
            <span>{isRu ? "Открыть файл" : "Open File"}</span>
          </button>
          <button
            type="button"
            className="empty-screen__btn empty-screen__btn--secondary"
            onClick={(e) => {
              e.stopPropagation();
              void handleSetAsDefault();
            }}
          >
            <Check size={15} strokeWidth={1.9} aria-hidden="true" />
            <span>{isRu ? "По умолчанию" : "Set Default"}</span>
          </button>
          <button
            type="button"
            className="empty-screen__btn empty-screen__btn--secondary"
            onClick={(e) => {
              e.stopPropagation();
              onOpenSettings?.();
            }}
          >
            <Settings size={15} strokeWidth={1.9} aria-hidden="true" />
            <span>{isRu ? "Настройки" : "Settings"}</span>
          </button>
        </div>
        <p className="empty-screen__hint">
          {isRu
            ? "или перетащите видео / аудио файл сюда · Ctrl+O"
            : "or drop a video / audio file anywhere · Ctrl+O"}
        </p>
      </div>
    </div>
  );
}
