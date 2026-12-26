import { useSyncExternalStore } from "react";
import { invoke } from "@tauri-apps/api/core";
import {
  KRYPTON_LOGO_BADGE_PATH,
  KRYPTON_LOGO_EMBLEM_PATHS,
  KRYPTON_LOGO_VIEWBOX,
} from "../components/common/KryptonBrandIcons";

/** Application logo fill style: gradient or solid color. */
export type AppIconPresetKind = "gradient" | "solid";

/** Krypton Player logo color scheme identifier. */
export type AppIconVariantId =
  | "aqua"
  | "arctic"
  | "amethyst"
  | "sunset"
  | "emerald"
  | "lime"
  | "sakura"
  | "gold"
  | "pearl"
  | "monochrome"
  | "solid_white"
  | "solid_gray"
  | "solid_blue"
  | "solid_cyan"
  | "solid_green"
  | "solid_yellow"
  | "solid_orange"
  | "solid_red"
  | "solid_pink"
  | "solid_purple";

/** App icon path descriptor with optional fill rule. */
export interface AppIconPath {
  d: string;
  fillRule?: "evenodd";
}

/** App icon color scheme preset description. */
export interface AppIconPreset {
  id: AppIconVariantId;
  /** Preset group (gradient or solid). */
  kind: AppIconPresetKind;
  /** Solid fill color for solid presets. */
  solidColor?: string;
  /** Linear gradient stops inside `APP_ICON_VIEWBOX`. */
  stops?: { offset: string; color: string }[];
}

export const APP_ICON_STORAGE_KEY = "l-mpv-app-icon";
export const APP_ICON_CHANGED_EVENT = "l-mpv-app-icon-changed";
export const APP_ICON_MIGRATION_KEY = "krypton-icon-migrated-v1";
export const DEFAULT_APP_ICON_VARIANT: AppIconVariantId = "monochrome";

/** Exact viewBox geometry from `krypton-brand-symbolic.svg`. */
export const APP_ICON_VIEWBOX = KRYPTON_LOGO_VIEWBOX;

/** Diagonal linear gradient vector coordinates inside `512x512` space. */
export const APP_ICON_GRADIENT_COORDS = {
  x1: "64",
  y1: "448",
  x2: "448",
  y2: "64",
} as const;

/** All 4 exact Krypton Player monochrome vector logo paths (badge cutout + play emblem). */
export const APP_ICON_PATHS: AppIconPath[] = [
  { d: KRYPTON_LOGO_BADGE_PATH, fillRule: "evenodd" },
  ...KRYPTON_LOGO_EMBLEM_PATHS.map((d) => ({ d })),
];

/** Outer badge cutout path exported for backwards compatibility. */
export const APP_ICON_PATH_D = KRYPTON_LOGO_BADGE_PATH;

/** Ten smooth gradient color presets for the Krypton Player logo. */
export const APP_ICON_GRADIENT_PRESETS: AppIconPreset[] = [
  {
    id: "aqua",
    kind: "gradient",
    stops: [
      { offset: "0.2", color: "#057fd5" },
      { offset: "0.9", color: "#0ebdae" },
    ],
  },
  {
    id: "arctic",
    kind: "gradient",
    stops: [
      { offset: "0.2", color: "#2563eb" },
      { offset: "0.9", color: "#67e8f9" },
    ],
  },
  {
    id: "amethyst",
    kind: "gradient",
    stops: [
      { offset: "0.2", color: "#6d28d9" },
      { offset: "0.9", color: "#f472b6" },
    ],
  },
  {
    id: "sunset",
    kind: "gradient",
    stops: [
      { offset: "0.2", color: "#e11d48" },
      { offset: "0.9", color: "#fbbf24" },
    ],
  },
  {
    id: "emerald",
    kind: "gradient",
    stops: [
      { offset: "0.2", color: "#059669" },
      { offset: "0.9", color: "#6ee7b7" },
    ],
  },
  {
    id: "lime",
    kind: "gradient",
    stops: [
      { offset: "0.2", color: "#65a30d" },
      { offset: "0.9", color: "#bef264" },
    ],
  },
  {
    id: "sakura",
    kind: "gradient",
    stops: [
      { offset: "0.2", color: "#db2777" },
      { offset: "0.9", color: "#fbcfe8" },
    ],
  },
  {
    id: "gold",
    kind: "gradient",
    stops: [
      { offset: "0.2", color: "#d97706" },
      { offset: "0.9", color: "#fde047" },
    ],
  },
  {
    id: "pearl",
    kind: "gradient",
    stops: [
      { offset: "0.2", color: "#e2e8f0" },
      { offset: "0.9", color: "#ffffff" },
    ],
  },
  {
    id: "monochrome",
    kind: "gradient",
    stops: [
      { offset: "0.2", color: "#94a3b8" },
      { offset: "0.9", color: "#ffffff" },
    ],
  },
];

/** Ten solid (single-color) presets for the Krypton Player logo. */
export const APP_ICON_SOLID_PRESETS: AppIconPreset[] = [
  { id: "solid_white", kind: "solid", solidColor: "#ffffff" },
  { id: "solid_gray", kind: "solid", solidColor: "#94a3b8" },
  { id: "solid_blue", kind: "solid", solidColor: "#3b82f6" },
  { id: "solid_cyan", kind: "solid", solidColor: "#06b6d4" },
  { id: "solid_green", kind: "solid", solidColor: "#22c55e" },
  { id: "solid_yellow", kind: "solid", solidColor: "#eab308" },
  { id: "solid_orange", kind: "solid", solidColor: "#f97316" },
  { id: "solid_red", kind: "solid", solidColor: "#ef4444" },
  { id: "solid_pink", kind: "solid", solidColor: "#ec4899" },
  { id: "solid_purple", kind: "solid", solidColor: "#8b5cf6" },
];

/** All official Krypton Player logo color presets (10 gradient and 10 solid). */
export const APP_ICON_PRESETS: AppIconPreset[] = [
  ...APP_ICON_GRADIENT_PRESETS,
  ...APP_ICON_SOLID_PRESETS,
];

const APP_ICON_IDS = new Set<string>(APP_ICON_PRESETS.map((p) => p.id));

/** Validates and normalizes an app icon color preset identifier. */
export function normalizeAppIconVariant(raw: string | null | undefined): AppIconVariantId {
  if (raw && APP_ICON_IDS.has(raw)) {
    return raw as AppIconVariantId;
  }
  return DEFAULT_APP_ICON_VARIANT;
}

/** Returns the gradient/color preset for the given identifier. */
export function getAppIconPreset(variantId?: AppIconVariantId | string | null): AppIconPreset {
  const normalized = normalizeAppIconVariant(variantId);
  return APP_ICON_PRESETS.find((p) => p.id === normalized) || APP_ICON_PRESETS[0];
}

/** One-time migration resetting legacy `"aqua"` default to Krypton `"monochrome"`. */
function ensureAppIconMigration(): void {
  try {
    if (localStorage.getItem(APP_ICON_MIGRATION_KEY)) {
      return;
    }
    if (localStorage.getItem(APP_ICON_STORAGE_KEY) === "aqua") {
      localStorage.setItem(APP_ICON_STORAGE_KEY, DEFAULT_APP_ICON_VARIANT);
    }
    localStorage.setItem(APP_ICON_MIGRATION_KEY, "1");
  } catch {
    // Ignore storage access errors in restricted environments.
  }
}

if (typeof window !== "undefined") {
  ensureAppIconMigration();
}

/** Returns the explicitly saved preset from localStorage, or undefined if not yet set. */
export function getExplicitSavedAppIcon(): AppIconVariantId | undefined {
  ensureAppIconMigration();
  try {
    const raw = localStorage.getItem(APP_ICON_STORAGE_KEY);
    return raw ? normalizeAppIconVariant(raw) : undefined;
  } catch {
    return undefined;
  }
}

/** Reads the saved icon preset from localStorage. */
export function getSavedAppIcon(): AppIconVariantId {
  ensureAppIconMigration();
  try {
    return normalizeAppIconVariant(localStorage.getItem(APP_ICON_STORAGE_KEY));
  } catch {
    return DEFAULT_APP_ICON_VARIANT;
  }
}

/** Saves the icon preset to localStorage and notifies the backend (for Taskbar/windows). */
export function saveAppIcon(variant: AppIconVariantId, notifyBackend = true): AppIconVariantId {
  const normalized = normalizeAppIconVariant(variant);
  try {
    localStorage.setItem(APP_ICON_STORAGE_KEY, normalized);
  } catch (err) {
    console.error("Ошибка сохранения расцветки иконки приложения:", err);
  }

  window.dispatchEvent(new CustomEvent(APP_ICON_CHANGED_EVENT, { detail: normalized }));
  window.dispatchEvent(new Event("l-mpv-settings-changed"));

  if (notifyBackend) {
    invoke("set_app_icon_variant", { variant: normalized }).catch((err) => {
      console.error("Ошибка применения системной иконки приложения:", err);
    });
  }

  return normalized;
}

function subscribeAppIcon(callback: () => void): () => void {
  const handleStorage = (e: StorageEvent) => {
    if (e.key === null || e.key === APP_ICON_STORAGE_KEY) {
      callback();
    }
  };
  window.addEventListener(APP_ICON_CHANGED_EVENT, callback);
  window.addEventListener("storage", handleStorage);
  return () => {
    window.removeEventListener(APP_ICON_CHANGED_EVENT, callback);
    window.removeEventListener("storage", handleStorage);
  };
}

/** Reactive hook returning the active app icon color preset. */
export function useAppIconVariant(): AppIconVariantId {
  return useSyncExternalStore(subscribeAppIcon, getSavedAppIcon, () => DEFAULT_APP_ICON_VARIANT);
}
