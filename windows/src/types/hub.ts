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
  chat_id?: number | null;
  message_id?: number | null;
  channel_username?: string | null;
}

export interface TelegramChannelItem {
  id: string;
  title: string;
  username?: string | null;
  video_count: number;
  photo_id?: string | null;
}

/** Alias matching backend DTO shorthand. */
export type TelegramChannel = TelegramChannelItem;

export type ExploreCategory =
  | "trending"
  | "movies"
  | "series"
  | "kdrama"
  | "top_rated"
  | "action"
  | "comedy"
  | "scifi";

/* ─── Explore & Enriched Provider DTOs (1-to-1 with explore.rs) ─── */

export interface ExploreCapabilities {
  has_gateway: boolean;
  has_tmdb: boolean;
  has_fanart: boolean;
  has_trakt: boolean;
  has_simkl: boolean;
  has_wetrakr: boolean;
  has_mdblist: boolean;
  has_opensubtitles: boolean;
}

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

export interface ExploreCredit {
  name: string;
  role: string;
  category: string;
  image_url?: string | null;
  person_id?: string | null;
}

export interface ExploreVideoAsset {
  key: string;
  name: string;
  site: string;
  video_type: string;
  official: boolean;
  thumb_url?: string | null;
}

export interface ExploreSeasonBrief {
  season_number: number;
  name: string;
  episode_count: number;
  air_date?: string | null;
  poster_url?: string | null;
  overview?: string | null;
}

export interface ExploreExternalIds {
  imdb_id?: string | null;
  tvdb_id?: string | null;
  tmdb_id?: string | null;
  anilist_id?: number | null;
  mal_id?: number | null;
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
  // Additive enriched fields from explore.rs
  vote_average?: number | null;
  vote_count?: number | null;
  status?: string | null;
  certification?: string | null;
  original_title?: string | null;
  original_language?: string | null;
  logo_url?: string | null;
  trailer_key?: string | null;
  credits?: ExploreCredit[];
  crew?: ExploreCredit[];
  videos?: ExploreVideoAsset[];
  seasons?: ExploreSeasonBrief[];
  seasons_count?: number | null;
  external_ids?: ExploreExternalIds | null;
}

/* ─── Anime DTOs (AniList / Jikan / AniZip) ──────────────────────── */

export interface AnimeNextAiring {
  episode: number;
  airing_at: number;
  time_until_airing: number;
}

export interface AnimeMediaItem {
  id: number;
  mal_id?: number | null;
  title: string;
  romaji_title?: string | null;
  native_title?: string | null;
  source: string;
  banner_image?: string | null;
  cover_image?: string | null;
  cover_color?: string | null;
  description?: string | null;
  average_score?: number | null;
  rating?: number | null;
  popularity?: number | null;
  episodes?: number | null;
  duration_mins?: number | null;
  status?: string | null;
  format?: string | null;
  season?: string | null;
  season_year?: number | null;
  genres: string[];
  next_airing_episode?: AnimeNextAiring | null;
}

export interface AnimeFeedResponse {
  source: string;
  season: string;
  season_year: number;
  page: number;
  hero?: AnimeMediaItem | null;
  trending: AnimeMediaItem[];
  popular_this_season: AnimeMediaItem[];
  top_rated: AnimeMediaItem[];
}

export interface AnimeScheduleEntry {
  schedule_id: number;
  anilist_id: number;
  mal_id?: number | null;
  title: string;
  episode: number;
  total_episodes?: number | null;
  airing_at: number;
  time_until_airing: number;
  cover_image?: string | null;
  banner_image?: string | null;
  cover_color?: string | null;
  average_score?: number | null;
  format?: string | null;
  genres: string[];
}

export interface AnimeScheduleDay {
  date: string;
  day_start_epoch: number;
  entries: AnimeScheduleEntry[];
}

export interface AnimeScheduleResponse {
  source: string;
  generated_at: number;
  days: AnimeScheduleDay[];
}

export interface AnimeTrailer {
  id: string;
  site: string;
  thumbnail?: string | null;
  url?: string | null;
}

export interface AnimeCharacter {
  id: number;
  name: string;
  native_name?: string | null;
  role?: string | null;
  image_url?: string | null;
  voice_actor_name?: string | null;
  voice_actor_image?: string | null;
}

export interface AnimeRelation {
  relation_type: string;
  anilist_id: number;
  mal_id?: number | null;
  media_type?: string | null;
  format?: string | null;
  status?: string | null;
  episodes?: number | null;
  average_score?: number | null;
  title: string;
  cover_image?: string | null;
  banner_image?: string | null;
}

export interface AnimeExternalLink {
  site: string;
  url: string;
  link_type?: string | null;
}

export interface AniZipEpisode {
  episode_number: number;
  season_number?: number | null;
  absolute_episode_number?: number | null;
  title?: string | null;
  overview?: string | null;
  air_date?: string | null;
  runtime_mins?: number | null;
  image_url?: string | null;
  rating?: number | null;
}

export interface AniZipMapping {
  anilist_id?: number | null;
  mal_id?: number | null;
  kitsu_id?: number | null;
  anidb_id?: number | null;
  tvdb_id?: string | null;
  tmdb_id?: string | null;
  imdb_id?: string | null;
  episode_count?: number | null;
  special_count?: number | null;
  episodes: AniZipEpisode[];
}

export interface AnimeDetail {
  id: number;
  mal_id?: number | null;
  title: string;
  romaji_title?: string | null;
  native_title?: string | null;
  synonyms: string[];
  source: string;
  banner_image?: string | null;
  cover_image?: string | null;
  cover_color?: string | null;
  clearlogo_url?: string | null;
  description?: string | null;
  average_score?: number | null;
  mean_score?: number | null;
  rating?: number | null;
  popularity?: number | null;
  favourites?: number | null;
  episodes?: number | null;
  duration_mins?: number | null;
  status?: string | null;
  format?: string | null;
  season?: string | null;
  season_year?: number | null;
  start_date?: string | null;
  end_date?: string | null;
  genres: string[];
  studios: string[];
  origin_source?: string | null;
  country_of_origin?: string | null;
  trailer?: AnimeTrailer | null;
  next_airing_episode?: AnimeNextAiring | null;
  characters: AnimeCharacter[];
  relations: AnimeRelation[];
  external_links: AnimeExternalLink[];
  external_ids: ExploreExternalIds;
  anizip?: AniZipMapping | null;
}

/* ─── TV Schedule & Curated Shelves DTOs ─────────────────────────── */

export interface TvScheduleItem {
  episode_id: number;
  show_id: number;
  show_name: string;
  episode_name: string;
  season?: number | null;
  episode_number?: number | null;
  airdate?: string | null;
  airtime?: string | null;
  airstamp?: string | null;
  runtime_mins?: number | null;
  network?: string | null;
  show_type?: string | null;
  rating?: number | null;
  genres: string[];
  summary?: string | null;
  still_url?: string | null;
  poster_url?: string | null;
  imdb_id?: string | null;
  tvdb_id?: string | null;
  source: string;
  attribution: string;
}

export interface TvScheduleResponse {
  source: string;
  attribution: string;
  items: TvScheduleItem[];
}

export interface MdblistShelfItem {
  rank?: number | null;
  title: string;
  media_type: string;
  year?: string | null;
  tmdb_id?: string | null;
  imdb_id?: string | null;
  tvdb_id?: string | null;
  source: string;
}

/* ─── Local Watchlist DTOs ───────────────────────────────────────── */

export type WatchlistStatus =
  | "watching"
  | "planning"
  | "completed"
  | "on_hold"
  | "dropped";

export interface WatchlistEntry {
  key: string;
  id: string;
  source: "tmdb" | "imdb" | "anilist" | "jikan";
  media_type: string;
  title: string;
  year?: string | null;
  poster_url?: string | null;
  rating?: number | null;
  status: WatchlistStatus;
  updated_at: number;
  progress?: number;
  total?: number | null;
}

/* ─── Formatting Helpers (backward compatible) ───────────────────── */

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

export function formatDuration(seconds: number): string {
  return formatDurationCompact(seconds);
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

export function relativeParentLabel(filePath: string): string {
  if (!filePath) return "";
  const normalized = filePath.replace(/\\/g, "/").replace(/\/+$/, "");
  const parts = normalized.split("/").filter(Boolean);
  if (parts.length < 2) return "";
  const parent = parts[parts.length - 2];
  const grandparent = parts.length >= 3 ? parts[parts.length - 3] : "";
  if (grandparent && !/^[a-zA-Z]:$/.test(grandparent) && grandparent.length <= 18) {
    return `${grandparent} / ${parent}`;
  }
  return parent;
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
      return isRu
        ? `${h} ч ${m > 0 ? `${m} мин` : ""}`.trim()
        : `${h}h ${m > 0 ? `${m}m` : ""}`.trim();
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
