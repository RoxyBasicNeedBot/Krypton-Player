export type HubTab = "home" | "local" | "explore" | "telegram";

export interface OnboardingState {
  onboarding_completed: boolean;
  library_video_folders: string[];
  library_scan_defaults: boolean;
  default_folders: string[];
}

export interface LibraryFolderInfo {
  path: string;
  name: string;
  video_count: number;
  is_default: boolean;
}

export interface LocalVideoItem {
  path: string;
  name: string;
  folder_name: string;
  folder_path: string;
  extension: string;
  size_bytes: number;
  modified_epoch_secs: number;
  position: number;
  duration: number;
  played_pct: number;
  completed: boolean;
}

export interface LocalLibrarySnapshot {
  folders: LibraryFolderInfo[];
  videos: LocalVideoItem[];
}

export interface TelegramProfile {
  user_id: string;
  username?: string | null;
  first_name?: string | null;
  profile_photo?: string | null;
}

export interface TelegramStatus {
  backend_configured: boolean;
  linked: boolean;
  profile: TelegramProfile | null;
}

export interface TelegramVideoItem {
  db_id?: string | null;
  file_id: string;
  name: string;
  size_bytes: number;
  duration: number;
  date_added?: string | null;
  mime_type?: string | null;
  thumbnail_id?: string | null;
  channel_id?: string | null;
}

export interface TelegramChannelItem {
  id: string;
  title: string;
  username?: string | null;
  video_count: number;
  photo_id?: string | null;
}

export type ExploreCategory =
  | "trending"
  | "movies"
  | "series"
  | "kdrama"
  | "top_rated"
  | "action"
  | "comedy"
  | "scifi";

export interface ExploreItem {
  id: string;
  title: string;
  media_type: string;
  source: string;
  year?: string | null;
  rating?: number | null;
  poster_url?: string | null;
  backdrop_url?: string | null;
  overview?: string | null;
}

export interface ExploreDetail {
  id: string;
  title: string;
  media_type: string;
  source: string;
  year?: string | null;
  runtime?: string | null;
  rating?: number | null;
  genres: string[];
  poster_url?: string | null;
  backdrop_url?: string | null;
  overview?: string | null;
  cast: string[];
  tagline?: string | null;
}

export function formatBytes(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes <= 0) return "0 B";
  const units = ["B", "KB", "MB", "GB", "TB"];
  let value = bytes;
  let idx = 0;
  while (value >= 1024 && idx < units.length - 1) {
    value /= 1024;
    idx += 1;
  }
  const decimals = idx === 0 ? 0 : value >= 100 ? 0 : 1;
  return `${value.toFixed(decimals)} ${units[idx]}`;
}

export function formatDurationCompact(seconds: number): string {
  if (!Number.isFinite(seconds) || seconds <= 0) return "";
  const total = Math.floor(seconds);
  const h = Math.floor(total / 3600);
  const m = Math.floor((total % 3600) / 60);
  const s = total % 60;
  const pad = (n: number) => String(n).padStart(2, "0");
  if (h > 0) return `${h}:${pad(m)}:${pad(s)}`;
  return `${m}:${pad(s)}`;
}

export function formatRelativeDate(epochSecs: number, isRu: boolean): string {
  if (!Number.isFinite(epochSecs) || epochSecs <= 0) return "";
  const ms = epochSecs > 1e12 ? epochSecs : epochSecs * 1000;
  const diffSec = Math.max(0, Math.floor((Date.now() - ms) / 1000));
  if (diffSec < 60) return isRu ? "Только что" : "Just now";
  if (diffSec < 3600) {
    const mins = Math.floor(diffSec / 60);
    return isRu ? `${mins} мин назад` : `${mins}m ago`;
  }
  if (diffSec < 86400) {
    const hrs = Math.floor(diffSec / 3600);
    return isRu ? `${hrs} ч назад` : `${hrs}h ago`;
  }
  const days = Math.floor(diffSec / 86400);
  if (days < 30) {
    return isRu ? `${days} дн назад` : `${days}d ago`;
  }
  try {
    return new Intl.DateTimeFormat(isRu ? "ru-RU" : "en-US", {
      month: "short",
      day: "numeric",
      year: days >= 365 ? "numeric" : undefined,
    }).format(new Date(ms));
  } catch {
    return "";
  }
}

export function formatVideoTitle(filename: string): string {
  const base = filename.replace(/\.[^/.]+$/, "");
  return base || filename;
}

export function formatFolderBasename(folderPath: string): string {
  const trimmed = folderPath.replace(/[\\/]+$/, "");
  const parts = trimmed.split(/[\\/]/);
  return parts[parts.length - 1] || folderPath;
}

export function normalizeImageDataUrl(value?: string | null): string | null {
  if (!value) return null;
  const trimmed = value.trim();
  if (!trimmed) return null;
  if (
    trimmed.startsWith("data:") ||
    trimmed.startsWith("http://") ||
    trimmed.startsWith("https://")
  ) {
    return trimmed;
  }
  return `data:image/jpeg;base64,${trimmed}`;
}

export function formatRuntimeLabel(
  runtime: string | number | null | undefined,
  isRu: boolean,
): string {
  if (runtime === null || runtime === undefined || runtime === "") return "";
  if (typeof runtime === "number") {
    if (!Number.isFinite(runtime) || runtime <= 0) return "";
    const mins = Math.round(runtime);
    if (mins >= 60) {
      const h = Math.floor(mins / 60);
      const m = mins % 60;
      return isRu ? `${h} ч ${m > 0 ? `${m} мин` : ""}`.trim() : `${h}h ${m > 0 ? `${m}m` : ""}`.trim();
    }
    return isRu ? `${mins} мин` : `${mins}m`;
  }
  return String(runtime);
}

export function extractErrorMessage(err: unknown, fallback: string): string {
  if (typeof err === "string" && err.trim()) return err.trim();
  if (err instanceof Error && err.message.trim()) return err.message.trim();
  if (err && typeof err === "object" && "message" in err) {
    const msg = (err as { message?: unknown }).message;
    if (typeof msg === "string" && msg.trim()) return msg.trim();
  }
  return fallback;
}
