import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import {
  ChevronDown,
  ChevronLeft,
  Copy,
  Film,
  FolderOpen,
  LayoutGrid,
  ListVideo,
  MoreHorizontal,
  Play,
  Plus,
  RefreshCw,
  Search,
  Sparkles,
  Upload,
} from "lucide-react";
import { useTranslation } from "../../i18n/LanguageContext";
import {
  formatBytes,
  formatDurationCompact,
  type LibraryFolderInfo,
  type LocalVideoItem,
} from "../../types/hub";
import {
  formatRelativeDate,
  parseMediaFilename,
  useLazyVisible,
  useRemoteImage,
} from "../../utils/hubMedia";

type LayoutMode = "grid" | "list";
type SortMode = "newest" | "name" | "largest" | "duration" | "resolution";
type SmartFilter =
  | "all"
  | "in_progress"
  | "unwatched"
  | "uhd_hdr"
  | "movies"
  | "series"
  | "anime"
  | "unmatched";

interface LocalVideosViewProps {
  folders: LibraryFolderInfo[];
  videos: LocalVideoItem[];
  isScanning: boolean;
  searchQuery: string;
  thumbnails: Record<string, string | null>;
  onRequestThumbnails: (paths: string[]) => void;
  onRefresh: () => void;
  onAddFolder: () => void;
  onOpenFile: (path?: string) => void;
  onSearchExplore?: (query: string) => void;
}

const ALPHABET = [
  "#",
  "A",
  "B",
  "C",
  "D",
  "E",
  "F",
  "G",
  "H",
  "I",
  "J",
  "K",
  "L",
  "M",
  "N",
  "O",
  "P",
  "Q",
  "R",
  "S",
  "T",
  "U",
  "V",
  "W",
  "X",
  "Y",
  "Z",
] as const;

function normalizeDirKey(dirPath: string): string {
  let normalized = dirPath.trim().replace(/\//g, "\\");
  while (normalized.length > 3 && normalized.endsWith("\\")) {
    normalized = normalized.slice(0, -1);
  }
  return normalized.toLowerCase();
}

function isVideoInFolder(videoFolderPath: string, rootFolderPath: string): boolean {
  const root = normalizeDirKey(rootFolderPath);
  const folder = normalizeDirKey(videoFolderPath);
  if (!root) return false;
  if (folder === root) return true;
  const prefix = root.endsWith("\\") ? root : `${root}\\`;
  return folder.startsWith(prefix);
}

function getProgressPct(video: LocalVideoItem): number {
  if (video.played_pct > 0) return Math.min(100, Math.max(0, video.played_pct));
  if (video.duration > 0 && video.position > 0) {
    return Math.min(100, Math.max(0, (video.position / video.duration) * 100));
  }
  return 0;
}

function resolutionRank(res: "4K" | "1080p" | "720p" | "SD" | null): number {
  if (res === "4K") return 4;
  if (res === "1080p") return 3;
  if (res === "720p") return 2;
  if (res === "SD") return 1;
  return 0;
}

function letterBucket(title: string): string {
  const first = title.trim().charAt(0).toUpperCase();
  return first >= "A" && first <= "Z" ? first : "#";
}

interface LocalVideoRowItem {
  video: LocalVideoItem;
  meta: ReturnType<typeof parseMediaFilename>;
  pct: number;
  unwatched: boolean;
  letter: string;
}

interface LocalCardProps {
  item: LocalVideoRowItem;
  fallbackThumb: string | null | undefined;
  isRu: boolean;
  menuOpen: boolean;
  onToggleMenu: (path: string | null) => void;
  onOpenFile: (path: string) => void;
  onSearchExplore?: (query: string) => void;
  onCopyPath: (path: string) => void;
  registerAnchor: (letter: string, el: HTMLElement | null) => void;
  isFirstOfLetter: boolean;
}

function LocalGridCard({
  item,
  fallbackThumb,
  isRu,
  menuOpen,
  onToggleMenu,
  onOpenFile,
  onSearchExplore,
  onCopyPath,
  registerAnchor,
  isFirstOfLetter,
}: LocalCardProps) {
  const { video, meta, pct, unwatched, letter } = item;
  const { ref, visible } = useLazyVisible<HTMLElement>("280px");
  const { src: lazySrc } = useRemoteImage(visible ? video.path : null, "local");
  const thumb = fallbackThumb ?? lazySrc;
  const durationLabel = formatDurationCompact(video.duration);
  const relDate = formatRelativeDate(video.modified_epoch_secs, isRu);

  const setRef = useCallback(
    (node: HTMLElement | null) => {
      ref.current = node;
      if (isFirstOfLetter) registerAnchor(letter, node);
    },
    [isFirstOfLetter, letter, ref, registerAnchor],
  );

  return (
    <article
      ref={setRef}
      className={`kp-media-card ${menuOpen ? "kp-media-card--menu-open" : ""}`}
      style={{ position: "relative" }}
    >
      <div
        role="button"
        tabIndex={0}
        className="kp-media-card__thumb"
        aria-label={meta.title}
        onClick={() => onOpenFile(video.path)}
        onKeyDown={(e) => {
          if (e.key === "Enter" || e.key === " ") {
            e.preventDefault();
            onOpenFile(video.path);
          }
        }}
      >
        {thumb ? (
          <img
            src={thumb}
            alt={meta.title}
            decoding="async"
            className="kp-media-card__img"
          />
        ) : (
          <div className="kp-media-card__placeholder">
            <Film size={24} strokeWidth={1.5} aria-hidden="true" />
          </div>
        )}
        <span className="kp-media-card__play" aria-hidden="true">
          <Play size={16} fill="currentColor" strokeWidth={1.5} />
        </span>
        {meta.badges.length > 0 && (
          <div className="kp-media-card__badges">
            {meta.badges.slice(0, 2).map((badge) => (
              <span
                key={badge}
                className={`kp-badge ${
                  badge === "DV" || badge === "HDR10+" || badge === "HDR"
                    ? "kp-badge--hdr"
                    : ""
                }`}
              >
                {badge}
              </span>
            ))}
          </div>
        )}
        {unwatched && <span className="kp-unwatched-tri" aria-hidden="true" />}
        {durationLabel && (
          <span className="kp-media-card__duration">{durationLabel}</span>
        )}
        {pct > 0 && pct < 100 && (
          <div className="kp-progress" aria-hidden="true">
            <div className="kp-progress__fill" style={{ width: `${pct}%` }} />
          </div>
        )}
      </div>

      <div
        style={{
          display: "flex",
          alignItems: "flex-start",
          justifyContent: "space-between",
          gap: 6,
        }}
      >
        <div
          className="kp-media-card__meta"
          style={{ flex: "1 1 auto", cursor: "pointer" }}
          onClick={() => onOpenFile(video.path)}
        >
          <span className="kp-media-card__title" title={video.name}>
            {meta.title}
          </span>
          <span className="kp-media-card__sub">
            {meta.year && <span>{meta.year}</span>}
            {meta.episodeLabel && <span>{meta.episodeLabel}</span>}
            <span>{formatBytes(video.size_bytes)}</span>
            {relDate && <span>· {relDate}</span>}
          </span>
        </div>

        <div
          className="kp-popover-anchor"
          onClick={(e) => e.stopPropagation()}
        >
          <button
            type="button"
            className="kp-icon-btn"
            style={{ width: 26, height: 26 }}
            aria-label={isRu ? "Действия" : "Actions"}
            aria-expanded={menuOpen}
            onClick={() => onToggleMenu(menuOpen ? null : video.path)}
          >
            <MoreHorizontal size={14} strokeWidth={2} aria-hidden="true" />
          </button>
          {menuOpen && (
            <div className="kp-popover" role="menu">
              <button
                type="button"
                className="kp-popover__item"
                role="menuitem"
                onClick={() => {
                  onToggleMenu(null);
                  onOpenFile(video.path);
                }}
              >
                <span>{isRu ? "Смотреть" : "Play"}</span>
                <Play size={12} aria-hidden="true" />
              </button>
              {onSearchExplore && (
                <button
                  type="button"
                  className="kp-popover__item"
                  role="menuitem"
                  onClick={() => {
                    onToggleMenu(null);
                    onSearchExplore(meta.title);
                  }}
                >
                  <span>{isRu ? "Найти в Обзоре" : "Search on Explore"}</span>
                  <Search size={12} aria-hidden="true" />
                </button>
              )}
              <button
                type="button"
                className="kp-popover__item"
                role="menuitem"
                onClick={() => {
                  onToggleMenu(null);
                  onCopyPath(video.path);
                }}
              >
                <span>{isRu ? "Копировать путь" : "Copy Path"}</span>
                <Copy size={12} aria-hidden="true" />
              </button>
            </div>
          )}
        </div>
      </div>
    </article>
  );
}

interface LocalTableRowProps {
  item: LocalVideoRowItem;
  fallbackThumb: string | null | undefined;
  isRu: boolean;
  onOpenFile: (path: string) => void;
  registerAnchor: (letter: string, el: HTMLElement | null) => void;
  isFirstOfLetter: boolean;
}

function LocalTableRow({
  item,
  fallbackThumb,
  isRu,
  onOpenFile,
  registerAnchor,
  isFirstOfLetter,
}: LocalTableRowProps) {
  const { video, meta, pct, letter } = item;
  const { ref, visible } = useLazyVisible<HTMLButtonElement>("280px");
  const { src: lazySrc } = useRemoteImage(visible ? video.path : null, "local");
  const thumb = fallbackThumb ?? lazySrc;
  const durationLabel = formatDurationCompact(video.duration) || "—";
  const relDate = formatRelativeDate(video.modified_epoch_secs, isRu) || "—";

  const setRef = useCallback(
    (node: HTMLButtonElement | null) => {
      ref.current = node;
      if (isFirstOfLetter) registerAnchor(letter, node);
    },
    [isFirstOfLetter, letter, ref, registerAnchor],
  );

  return (
    <button
      ref={setRef}
      type="button"
      className="kp-table-row"
      onClick={() => onOpenFile(video.path)}
    >
      <div className="kp-table-row__thumb">
        {thumb ? (
          <img src={thumb} alt={meta.title} decoding="async" />
        ) : (
          <Film
            size={15}
            strokeWidth={1.6}
            style={{ color: "rgba(255,255,255,0.26)" }}
            aria-hidden="true"
          />
        )}
        {pct > 0 && pct < 100 && (
          <div className="kp-progress" aria-hidden="true">
            <div className="kp-progress__fill" style={{ width: `${pct}%` }} />
          </div>
        )}
      </div>
      <div className="kp-list-row__main">
        <span className="kp-list-row__title" title={video.name}>
          {meta.title}
        </span>
        <span className="kp-list-row__folder">
          {[video.folder_name, meta.year, meta.episodeLabel]
            .filter(Boolean)
            .join(" · ")}
        </span>
      </div>
      <div style={{ display: "flex", gap: 4, justifyContent: "flex-end" }}>
        {meta.badges.length > 0 ? (
          meta.badges.slice(0, 2).map((badge) => (
            <span
              key={badge}
              className={`kp-badge ${
                badge === "DV" || badge === "HDR10+" || badge === "HDR"
                  ? "kp-badge--hdr"
                  : ""
              }`}
              style={{ height: 18, padding: "0 5px", fontSize: 9.5 }}
            >
              {badge}
            </span>
          ))
        ) : (
          <span className="kp-count">
            {(video.extension || "VID").toUpperCase()}
          </span>
        )}
      </div>
      <span className="kp-list-row__cell">{formatBytes(video.size_bytes)}</span>
      <span className="kp-list-row__cell kp-table-row__date">
        {durationLabel} · {relDate}
      </span>
    </button>
  );
}

export function LocalVideosView({
  folders,
  videos,
  isScanning,
  searchQuery,
  thumbnails,
  onRequestThumbnails,
  onRefresh,
  onAddFolder,
  onOpenFile,
  onSearchExplore,
}: LocalVideosViewProps) {
  const { locale } = useTranslation();
  const isRu = locale === "ru";

  // Keep prop signature intact; lazy image store handles per-card fetching.
  void onRequestThumbnails;

  const [layout, setLayout] = useState<LayoutMode>("grid");
  const [sort, setSort] = useState<SortMode>("newest");
  const [smartFilter, setSmartFilter] = useState<SmartFilter>("all");
  const [selectedFolder, setSelectedFolder] = useState<string | null>(null);
  const [sortOpen, setSortOpen] = useState(false);
  const [menuPath, setMenuPath] = useState<string | null>(null);
  const [dragActive, setDragActive] = useState(false);
  const [activeLetter, setActiveLetter] = useState<string | null>(null);

  const anchorsRef = useRef<Map<string, HTMLElement>>(new Map());
  const dragCounterRef = useRef(0);

  const registerAnchor = useCallback((letter: string, el: HTMLElement | null) => {
    if (el) {
      anchorsRef.current.set(letter, el);
    }
  }, []);

  useEffect(() => {
    if (!sortOpen && !menuPath) return;
    const onPointerDown = (e: MouseEvent) => {
      const target = e.target as HTMLElement | null;
      if (target?.closest(".kp-popover-anchor")) return;
      setSortOpen(false);
      setMenuPath(null);
    };
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        setSortOpen(false);
        setMenuPath(null);
      }
    };
    window.addEventListener("mousedown", onPointerDown);
    window.addEventListener("keydown", onKeyDown);
    return () => {
      window.removeEventListener("mousedown", onPointerDown);
      window.removeEventListener("keydown", onKeyDown);
    };
  }, [menuPath, sortOpen]);

  const parsedItems = useMemo<LocalVideoRowItem[]>(() => {
    return videos.map((video) => {
      const meta = parseMediaFilename(video.name);
      const pct = getProgressPct(video);
      const unwatched = video.position <= 0 && !video.completed && pct <= 0;
      return {
        video,
        meta,
        pct,
        unwatched,
        letter: letterBucket(meta.title),
      };
    });
  }, [videos]);

  const stats = useMemo(() => {
    let totalBytes = 0;
    let inProgress = 0;
    let unwatched = 0;
    let unmatched = 0;
    for (const entry of parsedItems) {
      totalBytes += entry.video.size_bytes;
      if (entry.pct > 0 && entry.pct < 100 && !entry.video.completed) {
        inProgress += 1;
      }
      if (entry.unwatched) unwatched += 1;
      if (!entry.meta.year) unmatched += 1;
    }
    return {
      total: parsedItems.length,
      totalBytes,
      inProgress,
      unwatched,
      unmatched,
    };
  }, [parsedItems]);

  const query = searchQuery.trim().toLowerCase();

  const filteredItems = useMemo(() => {
    let list = parsedItems;
    if (selectedFolder) {
      list = list.filter((it) =>
        isVideoInFolder(it.video.folder_path, selectedFolder),
      );
    }
    if (smartFilter === "in_progress") {
      list = list.filter(
        (it) => it.pct > 0 && it.pct < 100 && !it.video.completed,
      );
    } else if (smartFilter === "unwatched") {
      list = list.filter((it) => it.unwatched);
    } else if (smartFilter === "uhd_hdr") {
      list = list.filter(
        (it) => it.meta.resolution === "4K" || it.meta.hdr !== null,
      );
    } else if (smartFilter === "movies") {
      list = list.filter((it) => it.meta.categoryHint === "movie");
    } else if (smartFilter === "series") {
      list = list.filter((it) => it.meta.categoryHint === "series");
    } else if (smartFilter === "anime") {
      list = list.filter((it) => it.meta.categoryHint === "anime");
    } else if (smartFilter === "unmatched") {
      list = list.filter((it) => !it.meta.year);
    }
    if (query) {
      list = list.filter(
        (it) =>
          it.meta.title.toLowerCase().includes(query) ||
          it.video.name.toLowerCase().includes(query) ||
          it.video.folder_name.toLowerCase().includes(query),
      );
    }

    const sorted = [...list];
    switch (sort) {
      case "name":
        sorted.sort((a, b) =>
          a.meta.title.localeCompare(b.meta.title, isRu ? "ru" : "en"),
        );
        break;
      case "largest":
        sorted.sort((a, b) => b.video.size_bytes - a.video.size_bytes);
        break;
      case "duration":
        sorted.sort((a, b) => b.video.duration - a.video.duration);
        break;
      case "resolution":
        sorted.sort(
          (a, b) =>
            resolutionRank(b.meta.resolution) -
              resolutionRank(a.meta.resolution) ||
            b.video.size_bytes - a.video.size_bytes,
        );
        break;
      case "newest":
      default:
        sorted.sort(
          (a, b) => b.video.modified_epoch_secs - a.video.modified_epoch_secs,
        );
        break;
    }
    return sorted;
  }, [isRu, parsedItems, query, selectedFolder, smartFilter, sort]);

  useEffect(() => {
    anchorsRef.current.clear();
  }, [filteredItems, layout, sort]);

  const populatedLetters = useMemo(() => {
    const set = new Set<string>();
    for (const it of filteredItems) set.add(it.letter);
    return set;
  }, [filteredItems]);

  const firstIndexByLetter = useMemo(() => {
    const map = new Map<string, number>();
    filteredItems.forEach((it, idx) => {
      if (!map.has(it.letter)) map.set(it.letter, idx);
    });
    return map;
  }, [filteredItems]);

  const showAzRail = sort === "name" && filteredItems.length >= 24;

  const activeFolderInfo = useMemo(() => {
    if (!selectedFolder) return null;
    return folders.find((f) => f.path === selectedFolder) ?? null;
  }, [folders, selectedFolder]);

  const handleCopyPath = useCallback((path: string) => {
    if (navigator.clipboard?.writeText) {
      void navigator.clipboard.writeText(path).catch(() => {});
    }
  }, []);

  const handleJumpLetter = useCallback((letter: string) => {
    setActiveLetter(letter);
    const el = anchorsRef.current.get(letter);
    if (el) {
      el.scrollIntoView({ behavior: "smooth", block: "start" });
    }
  }, []);

  const sortLabels: Record<SortMode, string> = {
    newest: isRu ? "Сначала новые" : "Newest",
    name: isRu ? "Имя А–Я" : "Name A–Z",
    largest: isRu ? "Размер" : "Largest",
    duration: isRu ? "Длительность" : "Duration",
    resolution: isRu ? "Разрешение" : "Resolution",
  };

  const smartPills: ReadonlyArray<{ id: SmartFilter; label: string }> = [
    { id: "all", label: isRu ? "Все" : "All" },
    { id: "in_progress", label: isRu ? "В процессе" : "In Progress" },
    { id: "unwatched", label: isRu ? "Не просмотрено" : "Unwatched" },
    { id: "uhd_hdr", label: "4K / HDR" },
    { id: "movies", label: isRu ? "Фильмы" : "Movies" },
    { id: "series", label: isRu ? "Сериалы" : "Series" },
    { id: "anime", label: isRu ? "Аниме" : "Anime" },
  ];

  return (
    <>
    <div
      className="kp-view"
      onDragEnter={(e) => {
        if (e.dataTransfer?.types?.includes("Files")) {
          dragCounterRef.current += 1;
          setDragActive(true);
        }
      }}
      onDragLeave={() => {
        dragCounterRef.current = Math.max(0, dragCounterRef.current - 1);
        if (dragCounterRef.current === 0) setDragActive(false);
      }}
      onDrop={() => {
        dragCounterRef.current = 0;
        setDragActive(false);
      }}
    >
      {/* Header */}
      <div className="kp-section-head">
        <div className="kp-section-title-group">
          {selectedFolder && (
            <div className="kp-breadcrumb">
              <button
                type="button"
                className="kp-breadcrumb__btn"
                onClick={() => setSelectedFolder(null)}
              >
                <ChevronLeft size={14} strokeWidth={2.2} aria-hidden="true" />
                <span>{isRu ? "Все папки" : "All Folders"}</span>
              </button>
              <span aria-hidden="true">/</span>
            </div>
          )}
          <h1 className="kp-page-title">
            {activeFolderInfo
              ? activeFolderInfo.name
              : isRu
                ? "Локальные видео"
                : "Local Videos"}
          </h1>
          <span className="kp-count">{filteredItems.length}</span>
        </div>

        <div className="kp-toolbar">
          <div className="kp-segmented" aria-label={isRu ? "Вид" : "Layout"}>
            <button
              type="button"
              className={`kp-segmented__btn ${
                layout === "grid" ? "kp-segmented__btn--active" : ""
              }`}
              aria-label={isRu ? "Сетка" : "Grid"}
              onClick={() => setLayout("grid")}
            >
              <LayoutGrid size={13} strokeWidth={2} aria-hidden="true" />
            </button>
            <button
              type="button"
              className={`kp-segmented__btn ${
                layout === "list" ? "kp-segmented__btn--active" : ""
              }`}
              aria-label={isRu ? "Список" : "List"}
              onClick={() => setLayout("list")}
            >
              <ListVideo size={13} strokeWidth={2} aria-hidden="true" />
            </button>
          </div>

          <button
            type="button"
            className="kp-icon-btn kp-icon-btn--bordered"
            title={isRu ? "Пересканировать" : "Rescan"}
            aria-label={isRu ? "Пересканировать" : "Rescan"}
            onClick={onRefresh}
            disabled={isScanning}
          >
            <RefreshCw
              size={14}
              strokeWidth={2}
              className={isScanning ? "kp-spin" : undefined}
              aria-hidden="true"
            />
          </button>

          <button
            type="button"
            className="kp-btn kp-btn--secondary kp-btn--sm"
            onClick={onAddFolder}
          >
            <Plus size={14} strokeWidth={2.2} aria-hidden="true" />
            <span>{isRu ? "Добавить папку" : "Add Folder"}</span>
          </button>
        </div>
      </div>

      {/* Library Stats Strip */}
      <div className="kp-stats-strip">
        <span className="kp-stats-strip__item">
          <span className="kp-stats-strip__val">{stats.total}</span>
          <span>{isRu ? "видео" : stats.total === 1 ? "video" : "videos"}</span>
        </span>
        <span style={{ opacity: 0.25 }}>·</span>
        <span className="kp-stats-strip__item">
          <span className="kp-stats-strip__val">
            {formatBytes(stats.totalBytes)}
          </span>
        </span>
        <span style={{ opacity: 0.25 }}>·</span>
        <span className="kp-stats-strip__item">
          <span className="kp-stats-strip__val">{stats.inProgress}</span>
          <span>{isRu ? "в процессе" : "in progress"}</span>
        </span>
        <span style={{ opacity: 0.25 }}>·</span>
        <span className="kp-stats-strip__item">
          <span className="kp-stats-strip__val">{stats.unwatched}</span>
          <span>{isRu ? "не просм." : "unwatched"}</span>
        </span>
        <span style={{ opacity: 0.25 }}>·</span>
        <span className="kp-stats-strip__item">
          <span className="kp-stats-strip__val">{stats.unmatched}</span>
          <span>{isRu ? "без метаданных" : "unmatched"}</span>
        </span>

        {stats.unmatched > 0 && (
          <button
            type="button"
            className={`kp-pill ${smartFilter === "unmatched" ? "kp-pill--active" : ""}`}
            style={{ marginLeft: "auto", height: 28, fontSize: 11.5 }}
            onClick={() =>
              setSmartFilter((cur) =>
                cur === "unmatched" ? "all" : "unmatched",
              )
            }
          >
            <Sparkles size={12} strokeWidth={2} aria-hidden="true" />
            <span>
              {isRu
                ? `Разобрать (${stats.unmatched})`
                : `Resolve unmatched (${stats.unmatched})`}
            </span>
          </button>
        )}
      </div>

      {/* Smart Filter Pills + Folder Chips + Custom Sort Popover */}
      <div
        style={{
          display: "flex",
          alignItems: "center",
          justifyContent: "space-between",
          gap: 12,
        }}
      >
        <div
          className="kp-pills-row"
          style={{ flex: "1 1 auto", minWidth: 0 }}
          role="tablist"
          aria-label={isRu ? "Фильтры" : "Filters"}
        >
          {smartPills.map((pill) => (
            <button
              key={pill.id}
              type="button"
              role="tab"
              aria-selected={smartFilter === pill.id}
              className={`kp-pill ${smartFilter === pill.id ? "kp-pill--active" : ""}`}
              onClick={() => setSmartFilter(pill.id)}
            >
              {pill.label}
            </button>
          ))}
          {folders.length > 0 && (
            <span
              aria-hidden="true"
              style={{
                width: 1,
                height: 18,
                background: "rgba(255,255,255,0.12)",
                flexShrink: 0,
                margin: "0 2px",
              }}
            />
          )}
          {folders.map((folder) => {
            const active = selectedFolder === folder.path;
            return (
              <button
                key={folder.path}
                type="button"
                className={`kp-pill ${active ? "kp-pill--active" : ""}`}
                title={folder.path}
                onClick={() =>
                  setSelectedFolder((cur) =>
                    cur === folder.path ? null : folder.path,
                  )
                }
              >
                <FolderOpen size={12} strokeWidth={2} aria-hidden="true" />
                <span>{folder.name}</span>
                <span style={{ opacity: 0.65 }}>{folder.video_count}</span>
              </button>
            );
          })}
        </div>

        <div className="kp-popover-anchor" style={{ flexShrink: 0 }}>
          <button
            type="button"
            className="kp-pill"
            aria-expanded={sortOpen}
            onClick={() => setSortOpen((v) => !v)}
          >
            <span>
              {isRu ? "Сортировка: " : "Sort: "}
              {sortLabels[sort]}
            </span>
            <ChevronDown size={13} strokeWidth={2} aria-hidden="true" />
          </button>
          {sortOpen && (
            <div className="kp-popover" role="menu">
              {(Object.keys(sortLabels) as SortMode[]).map((mode) => (
                <button
                  key={mode}
                  type="button"
                  role="menuitem"
                  className={`kp-popover__item ${
                    sort === mode ? "kp-popover__item--active" : ""
                  }`}
                  onClick={() => {
                    setSort(mode);
                    setSortOpen(false);
                  }}
                >
                  <span>{sortLabels[mode]}</span>
                </button>
              ))}
            </div>
          )}
        </div>
      </div>

      {/* Content */}
      {filteredItems.length === 0 ? (
        <div className="kp-empty">
          <div className="kp-empty__icon">
            <Film size={22} strokeWidth={1.7} aria-hidden="true" />
          </div>
          <h3 className="kp-empty__title">
            {isScanning
              ? isRu
                ? "Сканирование локальных видео…"
                : "Scanning local videos…"
              : query || smartFilter !== "all" || selectedFolder
                ? isRu
                  ? "Нет подходящих видео"
                  : "No matching videos"
                : isRu
                  ? "Папки пока пусты"
                  : "No local videos yet"}
          </h3>
          <p className="kp-empty__desc">
            {query || smartFilter !== "all" || selectedFolder
              ? isRu
                ? "Попробуйте сбросить фильтры или изменить поисковый запрос."
                : "Try clearing your active filter or adjusting your search query."
              : isRu
                ? "Добавьте папку с фильмами или откройте отдельный файл."
                : "Add a folder containing videos or open a standalone file."}
          </p>
          <div style={{ display: "flex", gap: 8, marginTop: 4 }}>
            {smartFilter !== "all" || selectedFolder ? (
              <button
                type="button"
                className="kp-btn kp-btn--secondary kp-btn--sm"
                onClick={() => {
                  setSmartFilter("all");
                  setSelectedFolder(null);
                }}
              >
                {isRu ? "Сбросить фильтры" : "Reset Filters"}
              </button>
            ) : (
              <>
                <button
                  type="button"
                  className="kp-btn kp-btn--primary kp-btn--sm"
                  onClick={onAddFolder}
                >
                  <Plus size={14} strokeWidth={2.2} aria-hidden="true" />
                  <span>{isRu ? "Добавить папку" : "Add Folder"}</span>
                </button>
                <button
                  type="button"
                  className="kp-btn kp-btn--secondary kp-btn--sm"
                  onClick={() => onOpenFile()}
                >
                  <span>{isRu ? "Открыть файл" : "Open File"}</span>
                </button>
              </>
            )}
          </div>
        </div>
      ) : layout === "grid" ? (
        <div
          className="kp-media-grid"
          style={showAzRail ? { paddingRight: 28 } : undefined}
        >
          {filteredItems.map((item, idx) => (
            <LocalGridCard
              key={item.video.path}
              item={item}
              fallbackThumb={thumbnails[item.video.path]}
              isRu={isRu}
              menuOpen={menuPath === item.video.path}
              onToggleMenu={setMenuPath}
              onOpenFile={(p) => onOpenFile(p)}
              onSearchExplore={onSearchExplore}
              onCopyPath={handleCopyPath}
              registerAnchor={registerAnchor}
              isFirstOfLetter={firstIndexByLetter.get(item.letter) === idx}
            />
          ))}
        </div>
      ) : (
        <div
          className="kp-table"
          style={showAzRail ? { paddingRight: 28 } : undefined}
        >
          <div
            className="kp-table-row kp-table-row--header"
            style={{
              height: 32,
              cursor: "default",
              color: "var(--kp-text-3)",
              fontSize: 11,
              fontWeight: 600,
              letterSpacing: "0.05em",
              textTransform: "uppercase",
              position: "sticky",
              top: "calc(var(--titlebar-height, 40px) + 54px)",
              zIndex: 5,
            }}
          >
            <span />
            <button
              type="button"
              style={{
                border: "none",
                background: "transparent",
                color: sort === "name" ? "var(--kp-text-1)" : "inherit",
                font: "inherit",
                textAlign: "left",
                cursor: "pointer",
                padding: 0,
              }}
              onClick={() => setSort("name")}
            >
              {isRu ? "Название" : "Title"}
            </button>
            <button
              type="button"
              style={{
                border: "none",
                background: "transparent",
                color: sort === "resolution" ? "var(--kp-text-1)" : "inherit",
                font: "inherit",
                textAlign: "right",
                cursor: "pointer",
                padding: 0,
              }}
              onClick={() => setSort("resolution")}
            >
              {isRu ? "Качество" : "Quality"}
            </button>
            <button
              type="button"
              style={{
                border: "none",
                background: "transparent",
                color: sort === "largest" ? "var(--kp-text-1)" : "inherit",
                font: "inherit",
                textAlign: "right",
                cursor: "pointer",
                padding: 0,
              }}
              onClick={() => setSort("largest")}
            >
              {isRu ? "Размер" : "Size"}
            </button>
            <button
              type="button"
              className="kp-table-row__date"
              style={{
                border: "none",
                background: "transparent",
                color:
                  sort === "newest" || sort === "duration"
                    ? "var(--kp-text-1)"
                    : "inherit",
                font: "inherit",
                textAlign: "right",
                cursor: "pointer",
                padding: 0,
              }}
              onClick={() =>
                setSort((cur) => (cur === "duration" ? "newest" : "duration"))
              }
            >
              {isRu ? "Длит. / Изм." : "Length / Mod."}
            </button>
          </div>
          {filteredItems.map((item, idx) => (
            <LocalTableRow
              key={item.video.path}
              item={item}
              fallbackThumb={thumbnails[item.video.path]}
              isRu={isRu}
              onOpenFile={(p) => onOpenFile(p)}
              registerAnchor={registerAnchor}
              isFirstOfLetter={firstIndexByLetter.get(item.letter) === idx}
            />
          ))}
        </div>
      )}
    </div>

    {/* Render fixed overlays outside .kp-view so kpViewIn's transform never traps them */}
    {showAzRail && (
      <nav
        className="kp-az-rail"
        aria-label={isRu ? "Алфавитный указатель" : "Alphabet jump rail"}
      >
        {ALPHABET.map((letter) => {
          const enabled = populatedLetters.has(letter);
          return (
            <button
              key={letter}
              type="button"
              disabled={!enabled}
              className={`kp-az-rail__btn ${
                activeLetter === letter ? "kp-az-rail__btn--active" : ""
              }`}
              onClick={() => handleJumpLetter(letter)}
            >
              {letter}
            </button>
          );
        })}
      </nav>
    )}

    {dragActive && (
      <div className="kp-drop-zone" aria-hidden="true">
        <Upload size={28} strokeWidth={1.7} />
        <span style={{ fontSize: 15, fontWeight: 600 }}>
          {isRu ? "Отпустите видеофайл для открытия" : "Drop video file to play"}
        </span>
        <span style={{ fontSize: 12.5, color: "var(--kp-text-2)" }}>
          {isRu
            ? "Или нажмите «Добавить папку», чтобы проиндексировать библиотеку"
            : "Or use Add Folder to index a directory"}
        </span>
      </div>
    )}
    </>
  );
}
