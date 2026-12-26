import {
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from "react";
import { invoke } from "@tauri-apps/api/core";
import {
  Compass,
  CornerDownLeft,
  Film,
  FolderOpen,
  FolderPlus,
  Loader2,
  PanelLeft,
  Play,
  RefreshCw,
  Search,
  Settings,
  Sparkles,
  X,
} from "lucide-react";
import { useTranslation } from "../../i18n/LanguageContext";
import { TelegramMonoIcon } from "../common/KryptonBrandIcons";
import {
  formatBytes,
  formatDurationCompact,
  type AnimeMediaItem,
  type ExploreItem,
  type HubTab,
  type LocalVideoItem,
  type TelegramVideoItem,
} from "../../types/hub";
import { parseMediaFilename } from "../../utils/hubMedia";

export interface CommandPaletteProps {
  open: boolean;
  onClose: () => void;
  localVideos: LocalVideoItem[];
  telegramVideos: TelegramVideoItem[];
  onOpenLocalVideo: (path: string) => void;
  onOpenTelegramVideo: (video: TelegramVideoItem) => void;
  onOpenExploreItem: (item: ExploreItem) => void;
  onOpenExploreAnime: (item: AnimeMediaItem) => void;
  onOpenFile: () => void;
  onAddFolder: () => void;
  onSyncTelegram: () => void;
  onOpenSettings: () => void;
  onToggleSidebar: () => void;
  onNavigate: (tab: HubTab) => void;
}

interface PaletteEntry {
  id: string;
  group: string;
  title: string;
  subtitle?: string;
  hint?: string;
  icon: ReactNode;
  run: () => void;
}

export function CommandPalette({
  open,
  onClose,
  localVideos,
  telegramVideos,
  onOpenLocalVideo,
  onOpenTelegramVideo,
  onOpenExploreItem,
  onOpenExploreAnime,
  onOpenFile,
  onAddFolder,
  onSyncTelegram,
  onOpenSettings,
  onToggleSidebar,
  onNavigate,
}: CommandPaletteProps) {
  const { locale } = useTranslation();
  const isRu = locale === "ru";

  const [query, setQuery] = useState("");
  const [activeIndex, setActiveIndex] = useState(0);
  const [remoteExplore, setRemoteExplore] = useState<ExploreItem[]>([]);
  const [remoteAnime, setRemoteAnime] = useState<AnimeMediaItem[]>([]);
  const [remoteLoading, setRemoteLoading] = useState(false);

  const inputRef = useRef<HTMLInputElement | null>(null);
  const bodyRef = useRef<HTMLDivElement | null>(null);
  const reqIdRef = useRef(0);

  // Reset state and auto-focus input whenever opened.
  useEffect(() => {
    if (!open) {
      reqIdRef.current += 1;
      return;
    }
    setQuery("");
    setActiveIndex(0);
    setRemoteExplore([]);
    setRemoteAnime([]);
    setRemoteLoading(false);
    const raf = window.requestAnimationFrame(() => {
      inputRef.current?.focus();
    });
    return () => window.cancelAnimationFrame(raf);
  }, [open]);

  // Debounced live Explore + Anime search.
  useEffect(() => {
    if (!open) return;
    const trimmed = query.trim();
    if (trimmed.length < 2) {
      reqIdRef.current += 1;
      setRemoteExplore([]);
      setRemoteAnime([]);
      setRemoteLoading(false);
      return;
    }

    const reqId = ++reqIdRef.current;
    setRemoteLoading(true);
    const timer = window.setTimeout(() => {
      void Promise.allSettled([
        invoke<ExploreItem[]>("explore_search", { query: trimmed }),
        invoke<AnimeMediaItem[]>("explore_search_anime", { query: trimmed }),
      ]).then(([exploreRes, animeRes]) => {
        if (reqId !== reqIdRef.current) return;
        setRemoteExplore(
          exploreRes.status === "fulfilled" && Array.isArray(exploreRes.value)
            ? exploreRes.value.slice(0, 6)
            : [],
        );
        setRemoteAnime(
          animeRes.status === "fulfilled" && Array.isArray(animeRes.value)
            ? animeRes.value.slice(0, 4)
            : [],
        );
        setRemoteLoading(false);
      });
    }, 260);

    return () => window.clearTimeout(timer);
  }, [open, query]);

  const entries = useMemo<PaletteEntry[]>(() => {
    const q = query.trim().toLowerCase();
    const list: PaletteEntry[] = [];

    const actions: Array<PaletteEntry & { keywords: string }> = [
      {
        id: "act-open-file",
        group: isRu ? "Действия" : "Actions",
        title: isRu ? "Открыть файл" : "Open File",
        subtitle: isRu ? "Выбрать видео на диске" : "Pick any video file from disk",
        hint: "Play",
        icon: <FolderOpen size={15} strokeWidth={1.9} aria-hidden="true" />,
        keywords: "open file play browse video открыть файл",
        run: () => onOpenFile(),
      },
      {
        id: "act-add-folder",
        group: isRu ? "Действия" : "Actions",
        title: isRu ? "Добавить папку" : "Add Folder",
        subtitle: isRu ? "Проиндексировать локальную папку" : "Index a folder into Local Videos",
        icon: <FolderPlus size={15} strokeWidth={1.9} aria-hidden="true" />,
        keywords: "add folder library scan добавить папку",
        run: () => onAddFolder(),
      },
      {
        id: "act-sync-tg",
        group: isRu ? "Действия" : "Actions",
        title: isRu ? "Синхронизировать Telegram" : "Sync Telegram",
        subtitle: isRu ? "Обновить список видео из облака" : "Refresh Telegram Cloud library",
        icon: <RefreshCw size={15} strokeWidth={1.9} aria-hidden="true" />,
        keywords: "sync refresh telegram cloud синхронизация телеграм",
        run: () => onSyncTelegram(),
      },
      {
        id: "act-settings",
        group: isRu ? "Действия" : "Actions",
        title: isRu ? "Настройки" : "Settings",
        subtitle: isRu ? "Параметры плеера и видео" : "Player, shaders, subtitles & audio",
        icon: <Settings size={15} strokeWidth={1.9} aria-hidden="true" />,
        keywords: "settings preferences config настройки",
        run: () => onOpenSettings(),
      },
      {
        id: "act-toggle-sidebar",
        group: isRu ? "Действия" : "Actions",
        title: isRu ? "Свернуть или развернуть панель" : "Toggle Sidebar",
        subtitle: "Ctrl+B",
        icon: <PanelLeft size={15} strokeWidth={1.9} aria-hidden="true" />,
        keywords: "toggle sidebar collapse rail боковая панель",
        run: () => onToggleSidebar(),
      },
      {
        id: "nav-explore",
        group: isRu ? "Навигация" : "Navigate",
        title: isRu ? "Перейти в Обзор" : "Go to Explore",
        icon: <Compass size={15} strokeWidth={1.9} aria-hidden="true" />,
        keywords: "explore discover movies series anime обзор",
        run: () => onNavigate("explore"),
      },
      {
        id: "nav-local",
        group: isRu ? "Навигация" : "Navigate",
        title: isRu ? "Перейти к локальным видео" : "Go to Local Videos",
        icon: <Film size={15} strokeWidth={1.9} aria-hidden="true" />,
        keywords: "local videos library folders локальные видео",
        run: () => onNavigate("local"),
      },
      {
        id: "nav-telegram",
        group: isRu ? "Навигация" : "Navigate",
        title: isRu ? "Перейти в Telegram Cloud" : "Go to Telegram Cloud",
        icon: <TelegramMonoIcon size={15} />,
        keywords: "telegram cloud channels телеграм облако",
        run: () => onNavigate("telegram"),
      },
    ];

    if (!q) {
      for (const act of actions.slice(0, 5)) list.push(act);
    } else {
      for (const act of actions) {
        if (
          act.title.toLowerCase().includes(q) ||
          act.keywords.toLowerCase().includes(q)
        ) {
          list.push(act);
        }
      }
    }

    // Local videos search
    const matchedLocal = (
      q
        ? localVideos.filter((v) => {
            const parsed = parseMediaFilename(v.name);
            return (
              v.name.toLowerCase().includes(q) ||
              parsed.title.toLowerCase().includes(q) ||
              v.folder_name.toLowerCase().includes(q)
            );
          })
        : [...localVideos].sort(
            (a, b) => b.modified_epoch_secs - a.modified_epoch_secs,
          )
    ).slice(0, q ? 6 : 4);

    for (const v of matchedLocal) {
      const parsed = parseMediaFilename(v.name);
      const dur = formatDurationCompact(v.duration);
      const subParts = [parsed.episodeLabel, v.folder_name, dur, formatBytes(v.size_bytes)].filter(Boolean);
      list.push({
        id: `local-${v.path}`,
        group: isRu ? "Локальная библиотека" : "Local Library",
        title: parsed.title,
        subtitle: subParts.join(" · "),
        hint: parsed.badges[0],
        icon: <Play size={14} strokeWidth={2} aria-hidden="true" />,
        run: () => onOpenLocalVideo(v.path),
      });
    }

    // Telegram videos search
    const matchedTg = (
      q
        ? telegramVideos.filter((v) => {
            const parsed = parseMediaFilename(v.name);
            return (
              v.name.toLowerCase().includes(q) ||
              parsed.title.toLowerCase().includes(q)
            );
          })
        : telegramVideos
    ).slice(0, q ? 5 : 3);

    for (const v of matchedTg) {
      const parsed = parseMediaFilename(v.name);
      const dur = formatDurationCompact(v.duration);
      const subParts = [parsed.episodeLabel, dur, formatBytes(v.size_bytes)].filter(Boolean);
      list.push({
        id: `tg-${v.file_id}`,
        group: "Telegram Cloud",
        title: parsed.title,
        subtitle: subParts.join(" · "),
        hint: parsed.badges[0] ?? "Stream",
        icon: <TelegramMonoIcon size={14} />,
        run: () => onOpenTelegramVideo(v),
      });
    }

    // Explore movies & series
    for (const item of remoteExplore) {
      const rating =
        typeof item.rating === "number" && item.rating > 0
          ? `★ ${item.rating.toFixed(1)}`
          : null;
      const subParts = [
        item.media_type === "tv" ? (isRu ? "Сериал" : "Series") : (isRu ? "Фильм" : "Movie"),
        item.year,
        rating,
      ].filter(Boolean);
      list.push({
        id: `exp-${item.source}-${item.id}`,
        group: isRu ? "Каталог Explore" : "Explore Catalog",
        title: item.title,
        subtitle: subParts.join(" · "),
        hint: item.source.toUpperCase(),
        icon: <Compass size={14} strokeWidth={1.9} aria-hidden="true" />,
        run: () => onOpenExploreItem(item),
      });
    }

    // Anime results
    for (const item of remoteAnime) {
      const score =
        typeof item.average_score === "number" && item.average_score > 0
          ? `${item.average_score}%`
          : null;
      const subParts = [
        item.format ?? "ANIME",
        item.season_year ? String(item.season_year) : null,
        item.episodes ? `${item.episodes} ep` : null,
        score,
      ].filter(Boolean);
      list.push({
        id: `anime-${item.id}`,
        group: isRu ? "Аниме" : "Anime",
        title: item.title,
        subtitle: subParts.join(" · "),
        hint: "AniList",
        icon: <Sparkles size={14} strokeWidth={1.9} aria-hidden="true" />,
        run: () => onOpenExploreAnime(item),
      });
    }

    return list;
  }, [
    isRu,
    localVideos,
    onAddFolder,
    onNavigate,
    onOpenExploreAnime,
    onOpenExploreItem,
    onOpenFile,
    onOpenLocalVideo,
    onOpenSettings,
    onOpenTelegramVideo,
    onSyncTelegram,
    onToggleSidebar,
    query,
    remoteAnime,
    remoteExplore,
    telegramVideos,
  ]);

  // Clamp active index when result count shrinks.
  useEffect(() => {
    setActiveIndex((prev) => {
      if (entries.length === 0) return 0;
      return Math.min(prev, entries.length - 1);
    });
  }, [entries.length]);

  // Scroll highlighted row into view.
  useEffect(() => {
    if (!open) return;
    const activeEl = bodyRef.current?.querySelector<HTMLElement>(
      `[data-cmd-index="${activeIndex}"]`,
    );
    activeEl?.scrollIntoView({ block: "nearest" });
  }, [activeIndex, open]);

  // Keyboard navigation inside open palette.
  useEffect(() => {
    if (!open) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        e.preventDefault();
        e.stopPropagation();
        onClose();
        return;
      }
      if (e.key === "ArrowDown") {
        e.preventDefault();
        if (entries.length === 0) return;
        setActiveIndex((prev) => (prev + 1) % entries.length);
        return;
      }
      if (e.key === "ArrowUp") {
        e.preventDefault();
        if (entries.length === 0) return;
        setActiveIndex((prev) => (prev - 1 + entries.length) % entries.length);
        return;
      }
      if (e.key === "Enter") {
        e.preventDefault();
        const chosen = entries[activeIndex];
        if (chosen) {
          onClose();
          chosen.run();
        }
      }
    };
    window.addEventListener("keydown", onKeyDown, true);
    return () => window.removeEventListener("keydown", onKeyDown, true);
  }, [activeIndex, entries, onClose, open]);

  // Group entries while retaining flat keyboard indices.
  const grouped = useMemo(() => {
    const groups: Array<{ label: string; items: Array<{ entry: PaletteEntry; index: number }> }> = [];
    const indexMap = new Map<string, number>();
    entries.forEach((entry, index) => {
      let gIdx = indexMap.get(entry.group);
      if (gIdx === undefined) {
        gIdx = groups.length;
        indexMap.set(entry.group, gIdx);
        groups.push({ label: entry.group, items: [] });
      }
      groups[gIdx].items.push({ entry, index });
    });
    return groups;
  }, [entries]);

  if (!open) return null;

  return (
    <div
      className="kp-cmd-backdrop"
      role="dialog"
      aria-modal="true"
      aria-label={isRu ? "Быстрый поиск и команды" : "Command palette"}
      onMouseDown={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
    >
      <div className="kp-cmd" onMouseDown={(e) => e.stopPropagation()}>
        <div className="kp-cmd__input-row">
          {remoteLoading ? (
            <Loader2
              size={16}
              strokeWidth={2}
              className="kp-spin"
              style={{ color: "var(--kp-text-2)", flexShrink: 0 }}
              aria-hidden="true"
            />
          ) : (
            <Search
              size={16}
              strokeWidth={2}
              style={{ color: "var(--kp-text-3)", flexShrink: 0 }}
              aria-hidden="true"
            />
          )}
          <input
            ref={inputRef}
            type="text"
            className="kp-cmd__input"
            value={query}
            onChange={(e) => {
              setQuery(e.target.value);
              setActiveIndex(0);
            }}
            placeholder={
              isRu
                ? "Поиск видео, Telegram, фильмов, аниме или команд…"
                : "Search videos, Telegram, movies, anime, or commands…"
            }
            aria-label={isRu ? "Поле быстрого поиска" : "Search everything"}
          />
          {query && (
            <button
              type="button"
              className="kp-icon-btn"
              style={{ width: 26, height: 26 }}
              aria-label={isRu ? "Очистить" : "Clear"}
              onClick={() => {
                setQuery("");
                setActiveIndex(0);
                inputRef.current?.focus();
              }}
            >
              <X size={14} strokeWidth={2} aria-hidden="true" />
            </button>
          )}
          <span className="kp-kbd">Esc</span>
        </div>

        <div className="kp-cmd__body" ref={bodyRef} role="listbox">
          {grouped.length === 0 ? (
            <div className="kp-cmd__empty">
              {remoteLoading
                ? isRu
                  ? "Ищем в каталоге Explore…"
                  : "Searching Explore catalog…"
                : isRu
                  ? "Ничего не найдено."
                  : "No matching results."}
            </div>
          ) : (
            grouped.map((group) => (
              <div key={group.label} className="kp-cmd__group">
                <div className="kp-cmd__group-label">{group.label}</div>
                {group.items.map(({ entry, index }) => {
                  const isActive = index === activeIndex;
                  return (
                    <button
                      key={entry.id}
                      type="button"
                      role="option"
                      aria-selected={isActive}
                      data-cmd-index={index}
                      className={`kp-cmd__item ${isActive ? "kp-cmd__item--active" : ""}`}
                      onMouseEnter={() => setActiveIndex(index)}
                      onClick={() => {
                        onClose();
                        entry.run();
                      }}
                    >
                      <span className="kp-cmd__icon">{entry.icon}</span>
                      <span className="kp-cmd__text">
                        <span className="kp-cmd__title">{entry.title}</span>
                        {entry.subtitle && (
                          <span className="kp-cmd__sub">{entry.subtitle}</span>
                        )}
                      </span>
                      {entry.hint && (
                        <span className="kp-cmd__hint">{entry.hint}</span>
                      )}
                      {isActive && (
                        <CornerDownLeft
                          size={13}
                          strokeWidth={2}
                          style={{ color: "var(--kp-text-3)", flexShrink: 0 }}
                          aria-hidden="true"
                        />
                      )}
                    </button>
                  );
                })}
              </div>
            ))
          )}
        </div>

        <div className="kp-cmd__footer">
          <div style={{ display: "inline-flex", alignItems: "center", gap: 10 }}>
            <span>
              <span className="kp-kbd">↑↓</span>{" "}
              {isRu ? "Выбор" : "Navigate"}
            </span>
            <span>
              <span className="kp-kbd">↵</span>{" "}
              {isRu ? "Открыть" : "Open"}
            </span>
          </div>
          <span>
            {query.trim().length === 1
              ? isRu
                ? "Введите ещё символ для поиска в Explore"
                : "Type 2+ chars to search Explore"
              : `${entries.length} ${isRu ? "результатов" : "results"}`}
          </span>
        </div>
      </div>
    </div>
  );
}
