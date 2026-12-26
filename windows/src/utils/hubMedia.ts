import {
  useCallback,
  useEffect,
  useRef,
  useState,
  useSyncExternalStore,
  type RefObject,
} from "react";
import { invoke } from "@tauri-apps/api/core";
import type {
  AnimeMediaItem,
  ExploreItem,
  LocalVideoItem,
  TelegramVideoItem,
  WatchlistEntry,
} from "../types/hub";

/* ─── Filename Metadata Parser ─────────────────────────────────────── */

export type MediaResolution = "4K" | "1080p" | "720p" | "SD" | null;
export type MediaHdr = "DV" | "HDR10+" | "HDR" | null;
export type MediaCodec = "AV1" | "HEVC" | "H.264" | null;
export type MediaAudio = "ATMOS" | "TrueHD" | "FLAC" | "EAC3" | "DTS" | null;
export type MediaCategoryHint = "anime" | "series" | "movie";

export interface ParsedMediaMeta {
  rawName: string;
  title: string;
  year: string | null;
  season: number | null;
  episode: number | null;
  episodeLabel: string | null;
  resolution: MediaResolution;
  hdr: MediaHdr;
  codec: MediaCodec;
  audio: MediaAudio;
  categoryHint: MediaCategoryHint;
  badges: string[];
  sizeHint: string | null;
}

const VIDEO_EXT_RE =
  /\.(?:mkv|mp4|mov|webm|avi|m4v|ts|m2ts|flv|wmv|ogv|mpg|mpeg|3gp)$/i;
const LEADING_GROUP_RE = /^\[([^\]]{1,28})\]\s*/;
const CRC_TAG_RE = /\[[0-9A-Fa-f]{8}\]/g;
const SCENE_SPLIT_RE =
  /(?:^|[\s._(-])(?:2160p|1080p|720p|576p|480p|4k|uhd|web[-._ ]?dl|webrip|bluray|blu-ray|bdrip|brrip|remux|hdtv|dvdrip|hdrip|x265|h\.?265|hevc|x264|h\.?264|av1|avc|10[-._ ]?bit|8[-._ ]?bit|hdr10\+|hdr10plus|hdr10|hdr|dolby[-._ ]?vision|dovi|dv|atmos|truehd|dts(?:-hd)?|dts-x|flac|aac(?:\d\.\d)?|eac3|ddp(?:\d\.\d)?|dd\+|ac3|opus|dual[-._ ]?audio|multi[-._ ]?subs?|repack|proper|extended|unrated|directors[-._ ]?cut|imax|nf|amzn|dsnp|atvp|hmax|cr|crunchyroll|subsplease|erai-raws)(?=$|[\s._)\]-])/i;
const YEAR_TOKEN_RE = /(?:^|[\s._([])((?:19|20)\d{2})(?=$|[\s._)\]-])/g;
const SXXEXX_RE = /(?:^|[\s._([])[Ss](\d{1,2})[ ._-]?[Ee](\d{1,3})(?=$|[\s._)\]-]|[Vv]\d)/;
const NXNN_RE = /(?:^|[\s._([])(\d{1,2})x(\d{2,3})(?=$|[\s._)\]-])/;
const EP_TOKEN_RE = /(?:^|[\s._([\-])(?:EP|Ep|ep|Episode|E)[ ._-]?(\d{1,3})(?=$|[\s._)\]-]|[Vv]\d)/;
const ANIME_DASH_EP_RE = /\s[-–—]\s(\d{2,3})(?:v\d)?(?=$|[\s._(\[])/;
const SIZE_HINT_RE = /\b(\d+(?:\.\d+)?\s?(?:GB|MB|TB))\b/i;

const parsedCache = new Map<string, ParsedMediaMeta>();

function cleanDisplayText(value: string): string {
  return value
    .replace(/_/g, " ")
    .replace(/\.(?!\d)/g, " ")
    .replace(/\[[^\]]*\]/g, " ")
    .replace(/\(\s*\)/g, " ")
    .replace(/\s[-–—•:]+\s*$/g, "")
    .replace(/^[-–—•:]+\s*/g, "")
    .replace(/\s{2,}/g, " ")
    .trim();
}

export function parseMediaFilename(name: string): ParsedMediaMeta {
  const cached = parsedCache.get(name);
  if (cached) return cached;

  const withoutExt = name.replace(VIDEO_EXT_RE, "").trim() || name;
  const hasLeadingFansub = LEADING_GROUP_RE.test(withoutExt);
  let working = withoutExt.replace(CRC_TAG_RE, " ");

  // Detect technical specs on the full basename before stripping tags.
  const lower = working.toLowerCase();

  let resolution: MediaResolution = null;
  if (/\b(?:2160p|4k|uhd)\b/i.test(lower)) resolution = "4K";
  else if (/\b1080p\b/i.test(lower)) resolution = "1080p";
  else if (/\b720p\b/i.test(lower)) resolution = "720p";
  else if (/\b(?:480p|576p|dvdrip)\b/i.test(lower)) resolution = "SD";

  let hdr: MediaHdr = null;
  if (/\b(?:hdr10\+|hdr10plus)\b/i.test(lower)) hdr = "HDR10+";
  else if (/\b(?:dolby[ ._-]?vision|dovi|dv)\b/i.test(lower)) hdr = "DV";
  else if (/\bhdr10?\b/i.test(lower)) hdr = "HDR";

  let codec: MediaCodec = null;
  if (/\bav1\b/i.test(lower)) codec = "AV1";
  else if (/\b(?:hevc|[xh][ ._-]?265)\b/i.test(lower)) codec = "HEVC";
  else if (/\b(?:avc|[xh][ ._-]?264)\b/i.test(lower)) codec = "H.264";

  let audio: MediaAudio = null;
  if (/\batmos\b/i.test(lower)) audio = "ATMOS";
  else if (/\btruehd\b/i.test(lower)) audio = "TrueHD";
  else if (/\bflac\b/i.test(lower)) audio = "FLAC";
  else if (/\b(?:eac3|ddp\d?(?:\.\d)?|dd\+)\b/i.test(lower)) audio = "EAC3";
  else if (/\bdts(?:-hd|-x)?\b/i.test(lower)) audio = "DTS";

  const sizeMatch = SIZE_HINT_RE.exec(working);
  const sizeHint = sizeMatch ? sizeMatch[1].replace(/\s+/, " ").toUpperCase() : null;

  // Strip leading fansub bracket group after capturing hasLeadingFansub.
  if (hasLeadingFansub) {
    working = working.replace(LEADING_GROUP_RE, "");
  }

  // Extract season & episode.
  let season: number | null = null;
  let episode: number | null = null;
  let epMatchIndex: number | null = null;

  const sxe = SXXEXX_RE.exec(working);
  if (sxe) {
    season = Number(sxe[1]);
    episode = Number(sxe[2]);
    epMatchIndex = sxe.index;
  } else {
    const nxn = NXNN_RE.exec(working);
    if (nxn) {
      season = Number(nxn[1]);
      episode = Number(nxn[2]);
      epMatchIndex = nxn.index;
    } else {
      const dashEp = ANIME_DASH_EP_RE.exec(working);
      if (dashEp) {
        episode = Number(dashEp[1]);
        epMatchIndex = dashEp.index;
      } else {
        const epTok = EP_TOKEN_RE.exec(working);
        if (epTok) {
          const candidate = Number(epTok[1]);
          if (candidate > 0 && candidate < 1000) {
            episode = candidate;
            epMatchIndex = epTok.index;
          }
        }
      }
    }
  }

  // Extract year (skip 2160 etc. and prefer the last valid release year before scene tags).
  let year: string | null = null;
  let yearMatchIndex: number | null = null;
  const maxYear = new Date().getFullYear() + 1;
  YEAR_TOKEN_RE.lastIndex = 0;
  let ym: RegExpExecArray | null;
  while ((ym = YEAR_TOKEN_RE.exec(working)) !== null) {
    const num = Number(ym[1]);
    if (num >= 1920 && num <= maxYear && ym.index > 0) {
      year = ym[1];
      yearMatchIndex = ym.index;
    }
  }

  // Slice title before the earliest meaningful delimiter (episode / year / scene tag).
  const cutCandidates: number[] = [];
  if (epMatchIndex !== null && epMatchIndex > 1) cutCandidates.push(epMatchIndex);
  if (yearMatchIndex !== null && yearMatchIndex > 1) cutCandidates.push(yearMatchIndex);
  const sceneMatch = SCENE_SPLIT_RE.exec(working);
  if (sceneMatch && sceneMatch.index > 1) cutCandidates.push(sceneMatch.index);

  let titleRaw = working;
  if (cutCandidates.length > 0) {
    const cutAt = Math.min(...cutCandidates);
    titleRaw = working.slice(0, cutAt);
  }
  // Remove trailing release group suffix like "-SPARKS" or "-RARBG".
  titleRaw = titleRaw.replace(/\s*-[A-Za-z0-9]{2,12}$/, (suffix) =>
    cutCandidates.length === 0 ? "" : suffix,
  );

  const title = cleanDisplayText(titleRaw) || cleanDisplayText(working) || withoutExt;

  const isAnimeHint =
    hasLeadingFansub ||
    /\b(?:dual[ ._-]?audio|crunchyroll|anilist|multi[ ._-]?subs?|bdrip|10[ ._-]?bit|subsplease|erai-raws|ember|judas)\b/i.test(
      lower,
    );

  let categoryHint: MediaCategoryHint = "movie";
  if (isAnimeHint && (episode !== null || hasLeadingFansub)) {
    categoryHint = "anime";
  } else if (
    episode !== null ||
    season !== null ||
    /\b(?:complete|season[ ._-]?\d+|s\d{1,2})\b/i.test(lower)
  ) {
    categoryHint = "series";
  }

  const episodeLabel =
    season !== null && episode !== null
      ? `S${String(season).padStart(2, "0")}E${String(episode).padStart(2, "0")}`
      : episode !== null
        ? `EP ${String(episode).padStart(2, "0")}`
        : null;

  // Max 2 concise display pills.
  const badges: string[] = [];
  if (resolution) badges.push(resolution);
  if (hdr && badges.length < 2) badges.push(hdr);
  else if (codec && badges.length < 2) badges.push(codec);
  else if (audio && badges.length < 2) badges.push(audio);

  const result: ParsedMediaMeta = {
    rawName: name,
    title,
    year,
    season,
    episode,
    episodeLabel,
    resolution,
    hdr,
    codec,
    audio,
    categoryHint,
    badges: badges.slice(0, 2),
    sizeHint,
  };

  if (parsedCache.size > 600) {
    const firstKey = parsedCache.keys().next().value;
    if (firstKey !== undefined) parsedCache.delete(firstKey);
  }
  parsedCache.set(name, result);
  return result;
}

/* ─── Relative Dates, Countdowns & Air Times ───────────────────────── */

export function formatRelativeDate(
  input: string | number | null | undefined,
  isRu = false,
): string {
  if (input === null || input === undefined || input === "") return "";
  let ms = NaN;
  if (typeof input === "number") {
    if (!Number.isFinite(input) || input <= 0) return "";
    ms = input > 1e12 ? input : input * 1000;
  } else {
    const trimmed = input.trim();
    if (!trimmed) return "";
    if (/^\d+$/.test(trimmed)) {
      const numeric = Number(trimmed);
      if (!Number.isFinite(numeric) || numeric <= 0) return "";
      ms = numeric > 1e12 ? numeric : numeric * 1000;
    } else {
      ms = Date.parse(trimmed);
    }
  }
  if (!Number.isFinite(ms) || ms <= 0) return "";

  const now = Date.now();
  const diffSec = Math.floor((now - ms) / 1000);
  if (diffSec < 0) {
    const futureSec = Math.abs(diffSec);
    if (futureSec < 3600) {
      const mins = Math.max(1, Math.round(futureSec / 60));
      return isRu ? `через ${mins} мин` : `in ${mins}m`;
    }
    if (futureSec < 86400) {
      const hrs = Math.round(futureSec / 3600);
      return isRu ? `через ${hrs} ч` : `in ${hrs}h`;
    }
  }
  if (diffSec >= 0 && diffSec < 60) return isRu ? "Только что" : "Just now";
  if (diffSec >= 0 && diffSec < 3600) {
    const mins = Math.floor(diffSec / 60);
    return isRu ? `${mins} мин назад` : `${mins}m ago`;
  }
  if (diffSec >= 0 && diffSec < 86400) {
    const hrs = Math.floor(diffSec / 3600);
    return isRu ? `${hrs} ч назад` : `${hrs}h ago`;
  }
  const days = Math.floor(Math.abs(diffSec) / 86400);
  if (diffSec >= 0 && days < 14) {
    return isRu ? `${days} дн назад` : `${days}d ago`;
  }
  try {
    const date = new Date(ms);
    const sameYear = date.getFullYear() === new Date(now).getFullYear();
    return new Intl.DateTimeFormat(isRu ? "ru-RU" : "en-US", {
      month: "short",
      day: "numeric",
      year: sameYear ? undefined : "numeric",
    }).format(date);
  } catch {
    return "";
  }
}

export function formatCountdown(seconds: number): string {
  if (!Number.isFinite(seconds) || seconds <= 0) return "Aired";
  const total = Math.floor(seconds);
  const days = Math.floor(total / 86400);
  const hrs = Math.floor((total % 86400) / 3600);
  const mins = Math.floor((total % 3600) / 60);
  if (days > 0) return hrs > 0 ? `${days}d ${hrs}h` : `${days}d`;
  if (hrs > 0) return mins > 0 ? `${hrs}h ${mins}m` : `${hrs}h`;
  if (mins > 0) return `${mins}m`;
  return "<1m";
}

export function formatAirTime(epochSec: number): string {
  if (!Number.isFinite(epochSec) || epochSec <= 0) return "";
  const ms = epochSec > 1e12 ? epochSec : epochSec * 1000;
  try {
    return new Intl.DateTimeFormat(undefined, {
      hour: "2-digit",
      minute: "2-digit",
      hour12: false,
    }).format(new Date(ms));
  } catch {
    return "";
  }
}

export function formatRemainingTime(
  position: number,
  duration: number,
  isRu = false,
): string {
  if (!Number.isFinite(duration) || duration <= 0) return "";
  const remaining = Math.max(0, Math.floor(duration - Math.max(0, position)));
  if (remaining <= 0) return "";
  const hrs = Math.floor(remaining / 3600);
  const mins = Math.max(1, Math.floor((remaining % 3600) / 60));
  if (hrs > 0) {
    const hPart = isRu ? `${hrs} ч` : `${hrs}h`;
    const mPart = isRu ? `${mins} мин` : `${mins}m`;
    return isRu ? `осталось ${hPart} ${mPart}` : `${hPart} ${mPart} left`;
  }
  return isRu ? `осталось ${mins} мин` : `${mins}m left`;
}

/* ─── External Image Store (useSyncExternalStore, zero grid re-render) ─── */

export type HubImageKind = "explore" | "telegram" | "local";

interface ImageQueueState {
  active: number;
  max: number;
  queue: Array<{ key: string; url: string }>;
}

const MAX_IMAGE_CACHE = 360;
const imageEntries = new Map<string, string | null>();
const imageInflight = new Set<string>();
const imageQueued = new Set<string>();
const imageListeners = new Map<string, Set<() => void>>();

const imageQueues: Record<HubImageKind, ImageQueueState> = {
  explore: { active: 0, max: 6, queue: [] },
  telegram: { active: 0, max: 4, queue: [] },
  local: { active: 0, max: 4, queue: [] },
};

function makeImageKey(url: string, kind: HubImageKind): string {
  return `${kind}::${url}`;
}

function notifyImageKey(key: string): void {
  const subs = imageListeners.get(key);
  if (!subs) return;
  for (const listener of subs) listener();
}

function setCachedImage(key: string, value: string | null): void {
  if (imageEntries.has(key)) {
    imageEntries.delete(key);
  }
  imageEntries.set(key, value);
  while (imageEntries.size > MAX_IMAGE_CACHE) {
    const oldest = imageEntries.keys().next().value;
    if (oldest === undefined) break;
    imageEntries.delete(oldest);
  }
  notifyImageKey(key);
}

function pumpImageQueue(kind: HubImageKind): void {
  const state = imageQueues[kind];
  while (state.active < state.max && state.queue.length > 0) {
    const next = state.queue.shift();
    if (!next) break;
    imageQueued.delete(next.key);
    if (imageEntries.has(next.key) || imageInflight.has(next.key)) continue;

    imageInflight.add(next.key);
    state.active += 1;
    notifyImageKey(next.key);

    const req =
      kind === "explore"
        ? invoke<string | null>("explore_fetch_image", { url: next.url })
        : kind === "telegram"
          ? invoke<string | null>("telegram_fetch_thumbnail", {
              idOrUrl: next.url,
            })
          : invoke<string | null>("get_local_video_thumbnail", {
              path: next.url,
            });

    req
      .then((dataUrl) => {
        setCachedImage(next.key, dataUrl ?? null);
      })
      .catch(() => {
        setCachedImage(next.key, null);
      })
      .finally(() => {
        imageInflight.delete(next.key);
        state.active -= 1;
        notifyImageKey(next.key);
        pumpImageQueue(kind);
      });
  }
}

export function prefetchHubImage(
  url: string | null | undefined,
  kind: HubImageKind,
): void {
  if (!url) return;
  const trimmed = url.trim();
  if (!trimmed) return;
  const key = makeImageKey(trimmed, kind);
  if (trimmed.startsWith("data:") || trimmed.startsWith("blob:")) {
    if (!imageEntries.has(key)) setCachedImage(key, trimmed);
    return;
  }
  if (
    imageEntries.has(key) ||
    imageInflight.has(key) ||
    imageQueued.has(key)
  ) {
    return;
  }
  imageQueued.add(key);
  imageQueues[kind].queue.push({ key, url: trimmed });
  pumpImageQueue(kind);
}

interface ImageStoreSnapshot {
  src: string | null;
  loading: boolean;
}

const EMPTY_IMG_SNAPSHOT: ImageStoreSnapshot = { src: null, loading: false };
const snapshotCache = new Map<string, ImageStoreSnapshot>();

function getImageSnapshot(
  url: string | null | undefined,
  kind: HubImageKind,
): ImageStoreSnapshot {
  if (!url) return EMPTY_IMG_SNAPSHOT;
  const trimmed = url.trim();
  if (!trimmed) return EMPTY_IMG_SNAPSHOT;
  if (trimmed.startsWith("data:") || trimmed.startsWith("blob:")) {
    const key = makeImageKey(trimmed, kind);
    const prev = snapshotCache.get(key);
    if (prev && prev.src === trimmed && !prev.loading) return prev;
    const next: ImageStoreSnapshot = { src: trimmed, loading: false };
    snapshotCache.set(key, next);
    return next;
  }
  const key = makeImageKey(trimmed, kind);
  const src = imageEntries.has(key) ? (imageEntries.get(key) ?? null) : null;
  const loading =
    !imageEntries.has(key) && (imageInflight.has(key) || imageQueued.has(key));
  const prev = snapshotCache.get(key);
  if (prev && prev.src === src && prev.loading === loading) return prev;
  const next: ImageStoreSnapshot = { src, loading };
  if (snapshotCache.size > MAX_IMAGE_CACHE * 2) {
    snapshotCache.clear();
  }
  snapshotCache.set(key, next);
  return next;
}

export function useRemoteImage(
  url: string | null | undefined,
  kind: HubImageKind,
): { src: string | null; loading: boolean } {
  const trimmed = url?.trim() ?? "";
  const key = trimmed ? makeImageKey(trimmed, kind) : "";

  const subscribe = useCallback(
    (listener: () => void) => {
      if (!key) return () => {};
      let subs = imageListeners.get(key);
      if (!subs) {
        subs = new Set();
        imageListeners.set(key, subs);
      }
      subs.add(listener);
      return () => {
        const current = imageListeners.get(key);
        if (!current) return;
        current.delete(listener);
        if (current.size === 0) imageListeners.delete(key);
      };
    },
    [key],
  );

  const getSnap = useCallback(
    () => getImageSnapshot(trimmed || null, kind),
    [trimmed, kind],
  );
  const snap = useSyncExternalStore(subscribe, getSnap, getSnap);

  useEffect(() => {
    if (trimmed) {
      prefetchHubImage(trimmed, kind);
    }
  }, [trimmed, kind]);

  return snap;
}

/* ─── Shared IntersectionObserver Lazy Visibility Hook ──────────────── */

const observerPool = new Map<
  string,
  {
    observer: IntersectionObserver;
    callbacks: WeakMap<Element, () => void>;
  }
>();

function getSharedObserver(rootMargin: string) {
  let entry = observerPool.get(rootMargin);
  if (!entry) {
    const callbacks = new WeakMap<Element, () => void>();
    const observer = new IntersectionObserver(
      (entries) => {
        for (const item of entries) {
          if (item.isIntersecting || item.intersectionRatio > 0) {
            const cb = callbacks.get(item.target);
            if (cb) {
              callbacks.delete(item.target);
              observer.unobserve(item.target);
              cb();
            }
          }
        }
      },
      { rootMargin, threshold: 0.01 },
    );
    entry = { observer, callbacks };
    observerPool.set(rootMargin, entry);
  }
  return entry;
}

export function useLazyVisible<T extends HTMLElement>(
  rootMargin = "260px",
): { ref: RefObject<T | null>; visible: boolean } {
  const ref = useRef<T | null>(null);
  const [visible, setVisible] = useState<boolean>(
    () => typeof IntersectionObserver === "undefined",
  );

  useEffect(() => {
    if (visible) return;
    if (typeof IntersectionObserver === "undefined") {
      setVisible(true);
      return;
    }
    const el = ref.current;
    if (!el) return;
    const { observer, callbacks } = getSharedObserver(rootMargin);
    callbacks.set(el, () => setVisible(true));
    observer.observe(el);
    return () => {
      callbacks.delete(el);
      observer.unobserve(el);
    };
  }, [rootMargin, visible]);

  return { ref, visible };
}

/* ─── Offscreen 16x16 Ambient Color Extractor ──────────────────────── */

const ambientCache = new Map<string, string | null>();

function rgbToHsl(r: number, g: number, b: number): [number, number, number] {
  const rn = r / 255;
  const gn = g / 255;
  const bn = b / 255;
  const max = Math.max(rn, gn, bn);
  const min = Math.min(rn, gn, bn);
  const l = (max + min) / 2;
  if (max === min) return [0, 0, l];
  const d = max - min;
  const s = l > 0.5 ? d / (2 - max - min) : d / (max + min);
  let h = 0;
  if (max === rn) h = (gn - bn) / d + (gn < bn ? 6 : 0);
  else if (max === gn) h = (bn - rn) / d + 2;
  else h = (rn - gn) / d + 4;
  return [h / 6, s, l];
}

function hslToRgb(h: number, s: number, l: number): [number, number, number] {
  if (s === 0) {
    const v = Math.round(l * 255);
    return [v, v, v];
  }
  const q = l < 0.5 ? l * (1 + s) : l + s - l * s;
  const p = 2 * l - q;
  const hue = (t: number) => {
    let x = t;
    if (x < 0) x += 1;
    if (x > 1) x -= 1;
    if (x < 1 / 6) return p + (q - p) * 6 * x;
    if (x < 1 / 2) return q;
    if (x < 2 / 3) return p + (q - p) * (2 / 3 - x) * 6;
    return p;
  };
  return [
    Math.round(hue(h + 1 / 3) * 255),
    Math.round(hue(h) * 255),
    Math.round(hue(h - 1 / 3) * 255),
  ];
}

export async function extractAmbientRgb(
  dataUrlOrSrc: string,
): Promise<string | null> {
  if (!dataUrlOrSrc || typeof document === "undefined") return null;
  const key =
    dataUrlOrSrc.length > 256
      ? `${dataUrlOrSrc.slice(0, 128)}::${dataUrlOrSrc.length}::${dataUrlOrSrc.slice(-64)}`
      : dataUrlOrSrc;
  if (ambientCache.has(key)) {
    return ambientCache.get(key) ?? null;
  }

  try {
    const img = new Image();
    img.decoding = "async";
    if (/^https?:\/\//i.test(dataUrlOrSrc)) {
      img.crossOrigin = "anonymous";
    }
    await new Promise<void>((resolve, reject) => {
      img.onload = () => resolve();
      img.onerror = () => reject(new Error("image load failed"));
      img.src = dataUrlOrSrc;
    });

    const size = 16;
    const canvas = document.createElement("canvas");
    canvas.width = size;
    canvas.height = size;
    const ctx = canvas.getContext("2d", { willReadFrequently: true });
    if (!ctx) {
      ambientCache.set(key, null);
      return null;
    }
    ctx.drawImage(img, 0, 0, size, size);
    const { data } = ctx.getImageData(0, 0, size, size);

    let rSum = 0;
    let gSum = 0;
    let bSum = 0;
    let weightSum = 0;

    for (let i = 0; i < data.length; i += 4) {
      const a = data[i + 3];
      if (a < 128) continue;
      const r = data[i];
      const g = data[i + 1];
      const b = data[i + 2];
      const [, sat, lum] = rgbToHsl(r, g, b);
      // Skip near-black and blown-out highlights so the glow reflects actual art mood.
      if (lum < 0.08 || lum > 0.9) continue;
      const weight = 0.25 + sat * 1.4;
      rSum += r * weight;
      gSum += g * weight;
      bSum += b * weight;
      weightSum += weight;
    }

    if (weightSum <= 0) {
      ambientCache.set(key, null);
      return null;
    }

    const [h, s, l] = rgbToHsl(
      rSum / weightSum,
      gSum / weightSum,
      bSum / weightSum,
    );
    const hDeg = h * 360;
    // Monochrome / near-gray posters fall back to the default Trakt crimson glow
    // instead of swinging sharply on ±2 RGB rounding noise.
    if (s < 0.12) {
      ambientCache.set(key, null);
      return null;
    }

    const smoothstep = (e0: number, e1: number, x: number) => {
      const t = Math.max(0, Math.min(1, (x - e0) / (e1 - e0)));
      return t * t * (3 - 2 * t);
    };

    // Unified obsidian-blended lightness/saturation band across every hue (no cliffs).
    const baseS = Math.min(0.38, Math.max(0.18, s * 0.72));
    const baseL = Math.min(0.41, Math.max(0.32, l * 0.85));

    let outH = hDeg;
    let outS = baseS;
    let outL = baseL;

    if (hDeg >= 244 && hDeg <= 345) {
      // Shift violet/magenta posters cleanly to Trakt crimson (355°) without
      // turning blues (<=244°) purple or jumping in lightness/hue at a hard boundary.
      if (hDeg < 262) {
        // Cross the blue→crimson pivot smoothly through low-chroma slate/obsidian.
        const u = (hDeg - 244) / 18;
        if (u < 0.5) {
          outH = 244;
          outS = baseS * (1 - smoothstep(0, 0.5, u) * 0.88);
        } else {
          outH = 355;
          const v = smoothstep(0.5, 1, u);
          outS = baseS * 0.12 + (Math.min(0.44, Math.max(0.24, s * 0.65)) - baseS * 0.12) * v;
        }
      } else if (hDeg <= 325) {
        outH = 355;
        outS = Math.min(0.44, Math.max(0.24, s * 0.65));
      } else {
        const w = smoothstep(325, 345, hDeg);
        outH = 355 - w * (355 - hDeg);
        outS = Math.min(0.44, Math.max(0.24, s * 0.65)) * (1 - w) + baseS * w;
      }
      outL = Math.min(0.41, Math.max(0.34, l * 0.85));
    } else if (hDeg > 345 || hDeg < 38) {
      // Slightly enrich warm reds/oranges toward crimson-friendly obsidian glow.
      outS = Math.min(0.44, Math.max(0.22, s * 0.72));
      outL = Math.min(0.41, Math.max(0.33, l * 0.85));
    }

    const [rawR, rawG, rawB] = hslToRgb(outH / 360, outS, outL);
    // Gentle pull toward obsidian (#16151a) so every hue blends seamlessly on #0f0e12.
    const obsidianBlend = 0.18;
    const outR = Math.round(rawR * (1 - obsidianBlend) + 22 * obsidianBlend);
    const outG = Math.round(rawG * (1 - obsidianBlend) + 21 * obsidianBlend);
    const outB = Math.round(rawB * (1 - obsidianBlend) + 26 * obsidianBlend);
    const rgb = `${outR}, ${outG}, ${outB}`;

    if (ambientCache.size > 120) {
      const firstKey = ambientCache.keys().next().value;
      if (firstKey !== undefined) ambientCache.delete(firstKey);
    }
    ambientCache.set(key, rgb);
    return rgb;
  } catch {
    ambientCache.set(key, null);
    return null;
  }
}

/* ─── Watchlist Local Store ────────────────────────────────────────── */

const WATCHLIST_KEY = "krypton-watchlist-v1";
const WATCHLIST_EVENT = "krypton-watchlist-changed";
const watchlistListeners = new Set<() => void>();
let watchlistSnapshot: WatchlistEntry[] | null = null;

function readWatchlistFromStorage(): WatchlistEntry[] {
  if (typeof window === "undefined") return [];
  try {
    const raw = window.localStorage.getItem(WATCHLIST_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed.filter(
      (entry): entry is WatchlistEntry =>
        Boolean(entry) &&
        typeof entry === "object" &&
        typeof entry.key === "string" &&
        typeof entry.id === "string" &&
        typeof entry.title === "string",
    );
  } catch {
    return [];
  }
}

function getWatchlistSnapshot(): WatchlistEntry[] {
  if (watchlistSnapshot === null) {
    watchlistSnapshot = readWatchlistFromStorage();
  }
  return watchlistSnapshot;
}

function writeWatchlist(next: WatchlistEntry[]): void {
  watchlistSnapshot = next;
  if (typeof window !== "undefined") {
    try {
      window.localStorage.setItem(WATCHLIST_KEY, JSON.stringify(next));
    } catch {
      // Storage full or unavailable; keep in-memory snapshot active.
    }
    window.dispatchEvent(new CustomEvent(WATCHLIST_EVENT));
  }
  for (const listener of watchlistListeners) listener();
}

function handleExternalWatchlistSync(): void {
  watchlistSnapshot = readWatchlistFromStorage();
  for (const listener of watchlistListeners) listener();
}

let watchlistEventsBound = false;
function ensureWatchlistEvents(): void {
  if (watchlistEventsBound || typeof window === "undefined") return;
  watchlistEventsBound = true;
  window.addEventListener(WATCHLIST_EVENT, () => {
    for (const listener of watchlistListeners) listener();
  });
  window.addEventListener("storage", (event) => {
    if (event.key === WATCHLIST_KEY) {
      handleExternalWatchlistSync();
    }
  });
}

export function getWatchlist(): WatchlistEntry[] {
  return [...getWatchlistSnapshot()];
}

export function getWatchlistEntry(key: string): WatchlistEntry | null {
  return getWatchlistSnapshot().find((entry) => entry.key === key) ?? null;
}

export function setWatchlistEntry(entry: WatchlistEntry): void {
  const current = getWatchlistSnapshot();
  const nextEntry: WatchlistEntry = {
    ...entry,
    updated_at: entry.updated_at || Date.now(),
  };
  const filtered = current.filter((item) => item.key !== entry.key);
  writeWatchlist([nextEntry, ...filtered]);
}

export function removeWatchlistEntry(key: string): void {
  const current = getWatchlistSnapshot();
  const next = current.filter((item) => item.key !== key);
  if (next.length !== current.length) {
    writeWatchlist(next);
  }
}

function subscribeWatchlist(listener: () => void): () => void {
  ensureWatchlistEvents();
  watchlistListeners.add(listener);
  return () => {
    watchlistListeners.delete(listener);
  };
}

export function useWatchlist(): WatchlistEntry[] {
  return useSyncExternalStore(
    subscribeWatchlist,
    getWatchlistSnapshot,
    getWatchlistSnapshot,
  );
}

/* ─── Explore ↔ Local/Telegram Library Matcher ─────────────────────── */

function normalizeTitleForMatch(input: string): string {
  return input
    .toLowerCase()
    .normalize("NFKD")
    .replace(/[\u0300-\u036f]/g, "")
    .replace(/[^a-z0-9\u0400-\u04ff]+/g, " ")
    .trim();
}

function isLibraryTitleMatch(
  targetNorm: string,
  targetYear: string | null,
  filename: string,
): number {
  if (!targetNorm) return 0;
  const parsed = parseMediaFilename(filename);
  const candidateNorm = normalizeTitleForMatch(parsed.title);
  if (!candidateNorm) return 0;

  if (targetYear && parsed.year && parsed.year !== targetYear) {
    return 0;
  }

  let score = 0;
  if (candidateNorm === targetNorm) {
    score = 100;
  } else if (
    targetNorm.length >= 4 &&
    (` ${candidateNorm} `.includes(` ${targetNorm} `) ||
      ` ${targetNorm} `.includes(` ${candidateNorm} `))
  ) {
    const ratio =
      Math.min(candidateNorm.length, targetNorm.length) /
      Math.max(candidateNorm.length, targetNorm.length);
    if (ratio >= 0.55) {
      score = 60 + Math.round(ratio * 25);
    }
  }

  if (score === 0) return 0;
  if (targetYear && parsed.year === targetYear) score += 15;
  if (parsed.resolution === "4K") score += 4;
  else if (parsed.resolution === "1080p") score += 2;
  return score;
}

export function findMatchingLibraryCopy(
  title: string,
  year: string | null | undefined,
  localVideos: LocalVideoItem[],
  telegramVideos: TelegramVideoItem[],
): { local: LocalVideoItem[]; telegram: TelegramVideoItem[] } {
  const targetNorm = normalizeTitleForMatch(title);
  const cleanYear = year ? String(year).match(/(?:19|20)\d{2}/)?.[0] ?? null : null;
  if (!targetNorm) return { local: [], telegram: [] };

  const localMatches = localVideos
    .map((video) => ({
      video,
      score: isLibraryTitleMatch(targetNorm, cleanYear, video.name),
    }))
    .filter((item) => item.score > 0)
    .sort(
      (a, b) =>
        b.score - a.score ||
        b.video.modified_epoch_secs - a.video.modified_epoch_secs,
    )
    .map((item) => item.video);

  const telegramMatches = telegramVideos
    .map((video) => ({
      video,
      score: isLibraryTitleMatch(targetNorm, cleanYear, video.name),
    }))
    .filter((item) => item.score > 0)
    .sort((a, b) => b.score - a.score)
    .map((item) => item.video);

  return { local: localMatches, telegram: telegramMatches };
}

/* ─── Pending Explore Navigation Bridge ────────────────────────────── */

export type PendingExploreTarget =
  | { kind: "explore"; item: ExploreItem }
  | { kind: "anime"; item: AnimeMediaItem };

let pendingExploreTarget: PendingExploreTarget | null = null;
const PENDING_EXPLORE_EVENT = "krypton-hub-open-explore";

export function dispatchOpenExploreTarget(target: PendingExploreTarget): void {
  pendingExploreTarget = target;
  if (typeof window !== "undefined") {
    window.dispatchEvent(
      new CustomEvent<PendingExploreTarget>(PENDING_EXPLORE_EVENT, {
        detail: target,
      }),
    );
  }
}

export function consumePendingExploreTarget(): PendingExploreTarget | null {
  const value = pendingExploreTarget;
  pendingExploreTarget = null;
  return value;
}

export function subscribeOpenExploreTarget(
  handler: (target: PendingExploreTarget) => void,
): () => void {
  if (typeof window === "undefined") return () => {};
  const listener = (event: Event) => {
    const custom = event as CustomEvent<PendingExploreTarget>;
    if (custom.detail) {
      pendingExploreTarget = null;
      handler(custom.detail);
    }
  };
  window.addEventListener(PENDING_EXPLORE_EVENT, listener);
  return () => window.removeEventListener(PENDING_EXPLORE_EVENT, listener);
}
