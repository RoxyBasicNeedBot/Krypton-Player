import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { invoke } from "@tauri-apps/api/core";
import { openUrl } from "@tauri-apps/plugin-opener";
import {
  AlertCircle,
  ArrowLeft,
  ArrowRight,
  Bookmark,
  Calendar,
  Check,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  Clock,
  Copy,
  ExternalLink,
  Film,
  Info,
  Loader2,
  Play,
  Plus,
  RefreshCw,
  Search,
  Sparkles,
  Star,
  Tv,
  User,
  X,
} from "lucide-react";
import { useTranslation } from "../../i18n/LanguageContext";
import {
  extractErrorMessage,
  formatRuntimeLabel,
  type AnimeDetail,
  type AnimeFeedResponse,
  type AnimeMediaItem,
  type AnimeScheduleResponse,
  type ExploreCapabilities,
  type ExploreCategory,
  type ExploreDetail,
  type ExploreItem,
  type LocalVideoItem,
  type TelegramVideoItem,
  type TvScheduleResponse,
  type WatchlistStatus,
} from "../../types/hub";
import {
  consumePendingExploreTarget,
  extractAmbientRgb,
  findMatchingLibraryCopy,
  formatAirTime,
  formatCountdown,
  parseMediaFilename,
  removeWatchlistEntry,
  setWatchlistEntry,
  subscribeOpenExploreTarget,
  useLazyVisible,
  useRemoteImage,
  useWatchlist,
  type PendingExploreTarget,
} from "../../utils/hubMedia";

type SubTab = "discover" | "movies" | "series" | "anime" | "schedule" | "watchlist";
type SortChoice = "trending" | "top_rated" | "newest";
type ScheduleMode = "anime" | "tv";

interface ExploreViewProps {
  searchQuery: string;
  onClearSearch?: () => void;
  onOpenFile?: (path?: string) => void;
  localVideos?: LocalVideoItem[];
  telegramVideos?: TelegramVideoItem[];
  onAmbientChange?: (rgb: string | null) => void;
}

const ANIME_GENRES = [
  "Action",
  "Adventure",
  "Comedy",
  "Drama",
  "Fantasy",
  "Horror",
  "Mystery",
  "Psychological",
  "Romance",
  "Sci-Fi",
  "Slice of Life",
  "Sports",
  "Supernatural",
  "Thriller",
] as const;

const ANIME_SEASONS = ["WINTER", "SPRING", "SUMMER", "FALL"] as const;

const STATUS_LABELS: Record<WatchlistStatus, { en: string; ru: string }> = {
  watching: { en: "Watching", ru: "Смотрю" },
  planning: { en: "Plan to Watch", ru: "В планах" },
  completed: { en: "Completed", ru: "Просмотрено" },
  on_hold: { en: "On Hold", ru: "Отложено" },
  dropped: { en: "Dropped", ru: "Брошено" },
};

const ALL_STATUSES: WatchlistStatus[] = [
  "watching",
  "planning",
  "completed",
  "on_hold",
  "dropped",
];

function watchlistKey(source: string, id: string | number): string {
  return `${source}:${id}`;
}

function formatDayLabel(isoDate: string, isRu: boolean): string {
  const ms = Date.parse(`${isoDate}T00:00:00Z`);
  if (!Number.isFinite(ms)) return isoDate;
  try {
    return new Intl.DateTimeFormat(isRu ? "ru-RU" : "en-US", {
      weekday: "short",
      timeZone: "UTC",
    }).format(new Date(ms));
  } catch {
    return isoDate;
  }
}

interface PosterCardProps {
  title: string;
  sub: string;
  imageUrl?: string | null;
  rating?: number | null;
  badgeBottomLeft?: string | null;
  inWatchlist: boolean;
  onOpen: () => void;
  onQuickInfo?: () => void;
  onToggleWatchlist: () => void;
}

function ExplorePosterCard({
  title,
  sub,
  imageUrl,
  rating,
  badgeBottomLeft,
  inWatchlist,
  onOpen,
  onQuickInfo,
  onToggleWatchlist,
}: PosterCardProps) {
  const { ref, visible } = useLazyVisible<HTMLElement>("280px");
  const { src } = useRemoteImage(visible ? imageUrl : null, "explore");

  return (
    <article ref={ref} className="kp-poster-card" style={{ position: "relative" }}>
      <div className="kp-poster-card__media">
        <button
          type="button"
          onClick={onOpen}
          aria-label={title}
          style={{
            position: "absolute",
            inset: 0,
            width: "100%",
            height: "100%",
            padding: 0,
            border: "none",
            background: "transparent",
            cursor: "pointer",
            display: "flex",
            alignItems: "center",
            justifyContent: "center",
          }}
        >
          {src ? (
            <img
              src={src}
              alt={title}
              decoding="async"
              className="kp-poster-card__img"
            />
          ) : (
            <div className="kp-media-card__placeholder">
              <Film size={24} strokeWidth={1.5} aria-hidden="true" />
            </div>
          )}
        </button>

        {typeof rating === "number" && rating > 0 && (
          <span
            className="kp-poster-card__rating"
            style={{ pointerEvents: "none" }}
          >
            <Star size={10} strokeWidth={2.2} aria-hidden="true" />
            <span>{rating.toFixed(1)}</span>
          </span>
        )}

        {badgeBottomLeft && (
          <span
            className="kp-poster-card__badge-bl"
            style={{ pointerEvents: "none" }}
          >
            {badgeBottomLeft}
          </span>
        )}

        <div
          className={`kp-poster-card__actions ${
            inWatchlist ? "kp-poster-card__actions--saved" : ""
          }`}
        >
          <button
            type="button"
            className="kp-icon-btn kp-poster-card__action-btn"
            aria-label={inWatchlist ? "Remove from watchlist" : "Add to watchlist"}
            onClick={(e) => {
              e.stopPropagation();
              onToggleWatchlist();
            }}
            style={{
              width: 26,
              height: 26,
              background: inWatchlist
                ? "#c82331"
                : "rgba(15, 14, 18, 0.86)",
              color: inWatchlist ? "#fcfbfe" : "var(--kp-text-1)",
              borderColor: inWatchlist
                ? "rgba(240, 71, 79, 0.78)"
                : "rgba(255,255,255,0.16)",
            }}
          >
            {inWatchlist ? (
              <Check size={12} strokeWidth={2.5} aria-hidden="true" />
            ) : (
              <Plus size={12} strokeWidth={2.2} aria-hidden="true" />
            )}
          </button>
          {onQuickInfo && (
            <button
              type="button"
              className="kp-icon-btn kp-poster-card__action-btn kp-poster-card__info-btn"
              aria-label="Quick preview"
              onClick={(e) => {
                e.stopPropagation();
                onQuickInfo();
              }}
              style={{
                width: 26,
                height: 26,
                background: "rgba(15, 14, 18, 0.86)",
                borderColor: "rgba(255,255,255,0.16)",
              }}
            >
              <Info size={12} strokeWidth={2} aria-hidden="true" />
            </button>
          )}
        </div>
      </div>

      <button
        type="button"
        onClick={onOpen}
        style={{
          padding: 0,
          border: "none",
          background: "transparent",
          textAlign: "left",
          cursor: "pointer",
          color: "inherit",
        }}
      >
        <div className="kp-poster-card__title" title={title}>
          {title}
        </div>
        <div className="kp-poster-card__sub">{sub}</div>
      </button>
    </article>
  );
}

interface SpotlightSlide {
  key: string;
  title: string;
  eyebrow: string;
  meta: string[];
  overview: string | null;
  backdropUrl: string | null;
  imdbRating?: number | null;
  malRating?: number | null;
  inWatchlist: boolean;
  onOpen: () => void;
  onToggleWatchlist: () => void;
}

function ExploreSpotlight({
  slides,
  onAmbientChange,
  isRu,
}: {
  slides: SpotlightSlide[];
  onAmbientChange?: (rgb: string | null) => void;
  isRu: boolean;
}) {
  const [idx, setIdx] = useState(0);
  const [paused, setPaused] = useState(false);

  const safeIdx = slides.length > 0 ? idx % slides.length : 0;
  const active = slides[safeIdx] ?? null;
  const { src: bgSrc } = useRemoteImage(active?.backdropUrl ?? null, "explore");

  useEffect(() => {
    if (!onAmbientChange || !bgSrc) return;
    let cancelled = false;
    void extractAmbientRgb(bgSrc).then((rgb) => {
      if (!cancelled) onAmbientChange(rgb);
    });
    return () => {
      cancelled = true;
    };
  }, [bgSrc, onAmbientChange]);

  useEffect(() => {
    if (paused || slides.length <= 1) return;
    const timer = window.setInterval(() => {
      setIdx((prev) => (prev + 1) % slides.length);
    }, 7500);
    return () => window.clearInterval(timer);
  }, [paused, slides.length]);

  if (!active) return null;

  return (
    <section
      className="kp-spotlight kp-spotlight--card"
      onMouseEnter={() => setPaused(true)}
      onMouseLeave={() => setPaused(false)}
    >
      <div className="kp-spotlight__media">
        {bgSrc ? (
          <img src={bgSrc} alt="" decoding="async" className="kp-spotlight__img" />
        ) : (
          <div className="kp-spotlight__fallback" />
        )}
        <div className="kp-spotlight__scrim" aria-hidden="true" />
      </div>

      <div className="kp-spotlight__body">
        <div className="kp-spotlight__copy">
          <div className="kp-spotlight__eyebrow">{active.eyebrow}</div>
          <h2 className="kp-spotlight__title">{active.title}</h2>
          <div className="kp-spotlight__meta">
            {typeof active.imdbRating === "number" && active.imdbRating > 0 && (
              <span className="kp-badge kp-badge--imdb">
                IMDb {active.imdbRating.toFixed(1)}
              </span>
            )}
            {typeof active.malRating === "number" && active.malRating > 0 && (
              <span className="kp-badge kp-badge--mal">
                AniList {Math.round(active.malRating)}%
              </span>
            )}
            {active.meta.map((m, i) => (
              <span key={i}>{m}</span>
            ))}
          </div>
          {active.overview && (
            <p className="kp-spotlight__desc">{active.overview}</p>
          )}
          <div className="kp-spotlight__actions">
            <button
              type="button"
              className="kp-btn kp-btn--primary"
              onClick={active.onOpen}
            >
              <Play size={14} fill="currentColor" aria-hidden="true" />
              <span>{isRu ? "Подробнее" : "Open Details"}</span>
            </button>
            <button
              type="button"
              className="kp-btn kp-btn--secondary"
              onClick={active.onToggleWatchlist}
            >
              {active.inWatchlist ? (
                <Check size={14} strokeWidth={2.3} aria-hidden="true" />
              ) : (
                <Bookmark size={14} strokeWidth={2} aria-hidden="true" />
              )}
              <span>
                {active.inWatchlist
                  ? isRu
                    ? "В списке"
                    : "In Watchlist"
                  : isRu
                    ? "В список"
                    : "Watchlist"}
              </span>
            </button>
          </div>
        </div>

        {slides.length > 1 && (
          <div className="kp-spotlight__controls">
            <button
              type="button"
              className="kp-spotlight__arrow"
              aria-label="Previous"
              onClick={() =>
                setIdx((prev) => (prev - 1 + slides.length) % slides.length)
              }
            >
              <ChevronLeft size={15} aria-hidden="true" />
            </button>
            <div className="kp-spotlight__dots">
              {slides.map((slide, i) => (
                <button
                  key={slide.key}
                  type="button"
                  aria-label={slide.title}
                  className={`kp-spotlight__dot ${
                    i === safeIdx ? "kp-spotlight__dot--active" : ""
                  }`}
                  onClick={() => setIdx(i)}
                />
              ))}
            </div>
            <button
              type="button"
              className="kp-spotlight__arrow"
              aria-label="Next"
              onClick={() => setIdx((prev) => (prev + 1) % slides.length)}
            >
              <ChevronRight size={15} aria-hidden="true" />
            </button>
          </div>
        )}
      </div>
    </section>
  );
}

export function ExploreView({
  searchQuery,
  onClearSearch,
  onOpenFile,
  localVideos: propLocalVideos,
  telegramVideos: propTelegramVideos,
  onAmbientChange,
}: ExploreViewProps) {
  const { locale } = useTranslation();
  const isRu = locale === "ru";
  const watchlist = useWatchlist();

  const [subTab, setSubTab] = useState<SubTab>("discover");
  const [sort, setSort] = useState<SortChoice>("trending");
  const [animeGenre, setAnimeGenre] = useState<string | null>(null);
  const [animeSeason, setAnimeSeason] = useState<string | null>(null);
  const [watchlistFilter, setWatchlistFilter] = useState<WatchlistStatus | "all">("all");
  const [scheduleMode, setScheduleMode] = useState<ScheduleMode>("anime");
  const [selectedScheduleDay, setSelectedScheduleDay] = useState<string | null>(null);

  const [openMenu, setOpenMenu] = useState<"genre" | "season" | "sort" | "wl" | null>(null);
  const [capabilities, setCapabilities] = useState<ExploreCapabilities | null>(null);

  const [debouncedQuery, setDebouncedQuery] = useState("");
  const [discoverItems, setDiscoverItems] = useState<ExploreItem[]>([]);
  const [moviesItems, setMoviesItems] = useState<ExploreItem[]>([]);
  const [seriesItems, setSeriesItems] = useState<ExploreItem[]>([]);
  const [searchResults, setSearchResults] = useState<ExploreItem[]>([]);
  const [animeSearchResults, setAnimeSearchResults] = useState<AnimeMediaItem[]>([]);
  const [feedLoading, setFeedLoading] = useState(false);
  const [feedError, setFeedError] = useState<string | null>(null);

  const [animeFeed, setAnimeFeed] = useState<AnimeFeedResponse | null>(null);
  const [animeLoading, setAnimeLoading] = useState(false);
  const [animeError, setAnimeError] = useState<string | null>(null);

  const [animeSchedule, setAnimeSchedule] = useState<AnimeScheduleResponse | null>(null);
  const [tvSchedule, setTvSchedule] = useState<TvScheduleResponse | null>(null);
  const [scheduleLoading, setScheduleLoading] = useState(false);

  // Quick side-inspector drawer (Stremio style)
  const [drawerTarget, setDrawerTarget] = useState<PendingExploreTarget | null>(null);

  // Full-bleed detail page
  const [detailTarget, setDetailTarget] = useState<PendingExploreTarget | null>(null);
  const [exploreDetail, setExploreDetail] = useState<ExploreDetail | null>(null);
  const [animeDetail, setAnimeDetail] = useState<AnimeDetail | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailError, setDetailError] = useState<string | null>(null);
  const [streamingMatch, setStreamingMatch] = useState(false);

  // Local/Telegram copy lookup fallback when AppHub doesn't pass arrays.
  const [fallbackLocal, setFallbackLocal] = useState<LocalVideoItem[]>([]);
  const [fallbackTelegram, setFallbackTelegram] = useState<TelegramVideoItem[]>([]);

  const feedReqRef = useRef(0);
  const detailReqRef = useRef(0);

  const activeLocalVideos = propLocalVideos ?? fallbackLocal;
  const activeTelegramVideos = propTelegramVideos ?? fallbackTelegram;

  const { src: detailBackdropSrc } = useRemoteImage(
    detailTarget
      ? detailTarget.kind === "explore"
        ? (exploreDetail?.backdrop_url ?? detailTarget.item.backdrop_url)
        : (animeDetail?.banner_image ?? detailTarget.item.banner_image)
      : null,
    "explore",
  );
  const { src: detailPosterSrc } = useRemoteImage(
    detailTarget
      ? detailTarget.kind === "explore"
        ? (exploreDetail?.poster_url ?? detailTarget.item.poster_url)
        : (animeDetail?.cover_image ?? detailTarget.item.cover_image)
      : null,
    "explore",
  );
  const { src: detailLogoSrc } = useRemoteImage(
    detailTarget
      ? detailTarget.kind === "explore"
        ? (exploreDetail?.logo_url ?? null)
        : (animeDetail?.clearlogo_url ?? null)
      : null,
    "explore",
  );

  useEffect(() => {
    if (!onAmbientChange || !detailBackdropSrc) return;
    let cancelled = false;
    void extractAmbientRgb(detailBackdropSrc).then((rgb) => {
      if (!cancelled) onAmbientChange(rgb);
    });
    return () => {
      cancelled = true;
    };
  }, [detailBackdropSrc, onAmbientChange]);

  useEffect(() => {
    invoke<ExploreCapabilities>("explore_get_capabilities")
      .then((res) => setCapabilities(res))
      .catch(() => {});
  }, []);

  useEffect(() => {
    const trimmed = searchQuery.trim();
    if (!trimmed) {
      setDebouncedQuery("");
      return;
    }
    const timer = window.setTimeout(() => setDebouncedQuery(trimmed), 300);
    return () => window.clearTimeout(timer);
  }, [searchQuery]);

  useEffect(() => {
    if (!openMenu) return;
    const onPointerDown = (e: MouseEvent) => {
      const target = e.target as HTMLElement | null;
      if (target?.closest(".kp-popover-anchor")) return;
      setOpenMenu(null);
    };
    window.addEventListener("mousedown", onPointerDown);
    return () => window.removeEventListener("mousedown", onPointerDown);
  }, [openMenu]);

  const openFullDetail = useCallback(
    async (target: PendingExploreTarget) => {
      const reqId = ++detailReqRef.current;
      setOpenMenu(null);
      setDrawerTarget(null);
      setDetailTarget(target);
      setExploreDetail(null);
      setAnimeDetail(null);
      setDetailError(null);
      setDetailLoading(true);
      const scrollEl = document.querySelector<HTMLElement>(".kp-hub__scroll");
      if (scrollEl) scrollEl.scrollTop = 0;

      // Lazy fetch library lists once if parent didn't supply them.
      if (!propLocalVideos) {
        invoke<{ videos: LocalVideoItem[] }>("scan_local_videos")
          .then((snap) => setFallbackLocal(snap?.videos ?? []))
          .catch(() => {});
      }
      if (!propTelegramVideos) {
        invoke<TelegramVideoItem[]>("telegram_list_videos")
          .then((list) => setFallbackTelegram(Array.isArray(list) ? list : []))
          .catch(() => {});
      }

      try {
        if (target.kind === "explore") {
          const res = await invoke<ExploreDetail>("explore_get_detail", {
            id: target.item.id,
            mediaType: target.item.media_type,
            source: target.item.source,
          });
          if (reqId !== detailReqRef.current) return;
          setExploreDetail(res);
        } else if (target.item.source === "anilist") {
          const res = await invoke<AnimeDetail>("explore_get_anime_detail", {
            anilistId: target.item.id,
          });
          if (reqId !== detailReqRef.current) return;
          setAnimeDetail(res);
        } else {
          // Jikan fallback: do not call explore_get_anime_detail with MAL ID.
          setAnimeDetail(null);
        }
      } catch (err) {
        if (reqId !== detailReqRef.current) return;
        setDetailError(
          extractErrorMessage(
            err,
            isRu
              ? "Не удалось загрузить подробности."
              : "Failed to load details.",
          ),
        );
      } finally {
        if (reqId === detailReqRef.current) setDetailLoading(false);
      }
    },
    [isRu, propLocalVideos, propTelegramVideos],
  );

  // Consume navigation handoffs from HomeView / CommandPalette.
  useEffect(() => {
    const initial = consumePendingExploreTarget();
    if (initial) {
      void openFullDetail(initial);
    }
    return subscribeOpenExploreTarget((target) => {
      void openFullDetail(target);
    });
  }, [openFullDetail]);

  const loadExploreCategory = useCallback(async () => {
    const reqId = ++feedReqRef.current;
    setFeedLoading(true);
    setFeedError(null);
    try {
      if (debouncedQuery) {
        const [movieRes, animeRes] = await Promise.allSettled([
          invoke<ExploreItem[]>("explore_search", { query: debouncedQuery }),
          invoke<AnimeMediaItem[]>("explore_search_anime", {
            query: debouncedQuery,
          }),
        ]);
        if (reqId !== feedReqRef.current) return;
        setSearchResults(
          movieRes.status === "fulfilled" && Array.isArray(movieRes.value)
            ? movieRes.value
            : [],
        );
        setAnimeSearchResults(
          animeRes.status === "fulfilled" && Array.isArray(animeRes.value)
            ? animeRes.value
            : [],
        );
      } else if (subTab === "discover") {
        const [trending, movies, series] = await Promise.allSettled([
          invoke<ExploreItem[]>("explore_get_feed", {
            category: "trending" as ExploreCategory,
          }),
          invoke<ExploreItem[]>("explore_get_feed", {
            category: "movies" as ExploreCategory,
          }),
          invoke<ExploreItem[]>("explore_get_feed", {
            category: "series" as ExploreCategory,
          }),
        ]);
        if (reqId !== feedReqRef.current) return;
        setDiscoverItems(
          trending.status === "fulfilled" && Array.isArray(trending.value)
            ? trending.value
            : [],
        );
        setMoviesItems(
          movies.status === "fulfilled" && Array.isArray(movies.value)
            ? movies.value
            : [],
        );
        setSeriesItems(
          series.status === "fulfilled" && Array.isArray(series.value)
            ? series.value
            : [],
        );
      } else if (subTab === "movies") {
        const cat: ExploreCategory =
          sort === "top_rated" ? "top_rated" : "movies";
        const res = await invoke<ExploreItem[]>("explore_get_feed", {
          category: cat,
        });
        if (reqId !== feedReqRef.current) return;
        setMoviesItems(Array.isArray(res) ? res : []);
      } else if (subTab === "series") {
        const res = await invoke<ExploreItem[]>("explore_get_feed", {
          category: "series" as ExploreCategory,
        });
        if (reqId !== feedReqRef.current) return;
        setSeriesItems(Array.isArray(res) ? res : []);
      }
    } catch (err) {
      if (reqId !== feedReqRef.current) return;
      setFeedError(
        extractErrorMessage(
          err,
          isRu ? "Не удалось загрузить каталог." : "Failed to load catalog.",
        ),
      );
    } finally {
      if (reqId === feedReqRef.current) setFeedLoading(false);
    }
  }, [debouncedQuery, isRu, sort, subTab]);

  const loadAnime = useCallback(async () => {
    setAnimeLoading(true);
    setAnimeError(null);
    try {
      const res = await invoke<AnimeFeedResponse>("explore_get_anime_feed", {
        genre: animeGenre,
        season: animeSeason,
        page: 1,
      });
      setAnimeFeed(res);
    } catch (err) {
      setAnimeError(
        extractErrorMessage(
          err,
          isRu ? "Не удалось загрузить аниме." : "Failed to load anime feed.",
        ),
      );
    } finally {
      setAnimeLoading(false);
    }
  }, [animeGenre, animeSeason, isRu]);

  const loadSchedules = useCallback(async () => {
    setScheduleLoading(true);
    try {
      const [an, tv] = await Promise.allSettled([
        invoke<AnimeScheduleResponse>("explore_get_anime_schedule"),
        invoke<TvScheduleResponse>("explore_get_tv_schedule"),
      ]);
      if (an.status === "fulfilled") {
        setAnimeSchedule(an.value);
        setSelectedScheduleDay(
          (cur) => cur ?? an.value.days[0]?.date ?? null,
        );
      }
      if (tv.status === "fulfilled") {
        setTvSchedule(tv.value);
      }
    } finally {
      setScheduleLoading(false);
    }
  }, []);

  useEffect(() => {
    if (debouncedQuery || subTab === "discover" || subTab === "movies" || subTab === "series") {
      void loadExploreCategory();
    }
  }, [debouncedQuery, loadExploreCategory, subTab]);

  useEffect(() => {
    if ((subTab === "anime" || subTab === "discover") && !debouncedQuery) {
      void loadAnime();
    }
  }, [animeGenre, animeSeason, debouncedQuery, loadAnime, subTab]);

  useEffect(() => {
    if (subTab === "schedule" && !animeSchedule && !tvSchedule) {
      void loadSchedules();
    }
  }, [animeSchedule, loadSchedules, subTab, tvSchedule]);

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        if (openMenu) {
          setOpenMenu(null);
        } else if (detailTarget) {
          detailReqRef.current += 1;
          setDetailTarget(null);
        } else if (drawerTarget) {
          setDrawerTarget(null);
        }
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [detailTarget, drawerTarget, openMenu]);

  const watchlistMap = useMemo(() => {
    const map = new Map<string, WatchlistStatus>();
    for (const entry of watchlist) map.set(entry.key, entry.status);
    return map;
  }, [watchlist]);

  const toggleExploreWatchlist = useCallback(
    (item: ExploreItem) => {
      const key = watchlistKey(item.source, item.id);
      if (watchlistMap.has(key)) {
        removeWatchlistEntry(key);
      } else {
        setWatchlistEntry({
          key,
          id: item.id,
          source: item.source === "imdb" ? "imdb" : "tmdb",
          media_type: item.media_type,
          title: item.title,
          year: item.year ?? null,
          poster_url: item.poster_url ?? null,
          rating: item.rating ?? null,
          status: "planning",
          updated_at: Date.now(),
        });
      }
    },
    [watchlistMap],
  );

  const toggleAnimeWatchlist = useCallback(
    (item: AnimeMediaItem) => {
      const key = watchlistKey(item.source, item.id);
      if (watchlistMap.has(key)) {
        removeWatchlistEntry(key);
      } else {
        setWatchlistEntry({
          key,
          id: String(item.id),
          source: item.source === "jikan" ? "jikan" : "anilist",
          media_type: "anime",
          title: item.title,
          year: item.season_year ? String(item.season_year) : null,
          poster_url: item.cover_image ?? null,
          rating: item.rating ?? null,
          status: "planning",
          updated_at: Date.now(),
          total: item.episodes ?? null,
        });
      }
    },
    [watchlistMap],
  );

  const sortExploreList = useCallback(
    (list: ExploreItem[]) => {
      const copy = [...list];
      if (sort === "top_rated") {
        copy.sort((a, b) => (b.rating ?? 0) - (a.rating ?? 0));
      } else if (sort === "newest") {
        copy.sort((a, b) => Number(b.year ?? 0) - Number(a.year ?? 0));
      }
      return copy;
    },
    [sort],
  );

  const spotlightSlides = useMemo<SpotlightSlide[]>(() => {
    if (debouncedQuery) return [];
    if (subTab === "anime" && animeFeed) {
      return animeFeed.trending.slice(0, 5).map((item) => {
        const key = watchlistKey(item.source, item.id);
        return {
          key,
          title: item.title,
          eyebrow: `${isRu ? "АНИМЕ" : "ANIME"} · ${item.format ?? "TV"}`,
          meta: [
            item.season_year ? String(item.season_year) : null,
            item.episodes ? `${item.episodes} eps` : null,
            item.genres.slice(0, 2).join(", ") || null,
          ].filter((v): v is string => Boolean(v)),
          overview: item.description ?? null,
          backdropUrl: item.banner_image ?? item.cover_image ?? null,
          malRating: item.average_score ?? null,
          inWatchlist: watchlistMap.has(key),
          onOpen: () => void openFullDetail({ kind: "anime", item }),
          onToggleWatchlist: () => toggleAnimeWatchlist(item),
        };
      });
    }
    const pool =
      subTab === "movies"
        ? moviesItems
        : subTab === "series"
          ? seriesItems
          : discoverItems;
    return pool.slice(0, 5).map((item) => {
      const key = watchlistKey(item.source, item.id);
      return {
        key,
        title: item.title,
        eyebrow:
          item.media_type === "tv" || item.media_type === "series"
            ? isRu
              ? "СЕРИАЛ В ТРЕНДЕ"
              : "TRENDING SERIES"
            : isRu
              ? "ФИЛЬМ В ТРЕНДЕ"
              : "TRENDING FEATURE",
        meta: [item.year ?? null].filter((v): v is string => Boolean(v)),
        overview: item.overview ?? null,
        backdropUrl: item.backdrop_url ?? item.poster_url ?? null,
        imdbRating: item.rating ?? null,
        inWatchlist: watchlistMap.has(key),
        onOpen: () => void openFullDetail({ kind: "explore", item }),
        onToggleWatchlist: () => toggleExploreWatchlist(item),
      };
    });
  }, [
    animeFeed,
    debouncedQuery,
    discoverItems,
    isRu,
    moviesItems,
    openFullDetail,
    seriesItems,
    subTab,
    toggleAnimeWatchlist,
    toggleExploreWatchlist,
    watchlistMap,
  ]);

  const handlePlayMatchedTelegram = useCallback(
    async (video: TelegramVideoItem) => {
      if (!onOpenFile) return;
      setStreamingMatch(true);
      try {
        const url = await invoke<string>("telegram_prepare_stream", {
          fileId: video.file_id,
          fileName: video.name || "video.mp4",
          sizeBytes: video.size_bytes,
          mimeType: video.mime_type ?? null,
          messageId: video.message_id ?? null,
          channelUsername: video.channel_username ?? null,
        });
        onOpenFile(url);
      } finally {
        setStreamingMatch(false);
      }
    },
    [onOpenFile],
  );

  /* ── Full-Bleed Detail Page ── */
  if (detailTarget) {
    const isAnime = detailTarget.kind === "anime";
    const dTitle = isAnime
      ? (animeDetail?.title ?? detailTarget.item.title)
      : (exploreDetail?.title ?? detailTarget.item.title);
    const dYear = isAnime
      ? (animeDetail?.season_year
          ? String(animeDetail.season_year)
          : detailTarget.item.season_year
            ? String(detailTarget.item.season_year)
            : null)
      : (exploreDetail?.year ?? detailTarget.item.year ?? null);
    const dOverview = isAnime
      ? (animeDetail?.description ?? detailTarget.item.description ?? null)
      : (exploreDetail?.overview ?? detailTarget.item.overview ?? null);
    const dGenres = isAnime
      ? (animeDetail?.genres ?? detailTarget.item.genres ?? [])
      : (exploreDetail?.genres ?? []);
    const dKey = watchlistKey(detailTarget.item.source, detailTarget.item.id);
    const currentWlStatus = watchlistMap.get(dKey) ?? null;

    const matches = findMatchingLibraryCopy(
      dTitle,
      dYear,
      activeLocalVideos,
      activeTelegramVideos,
    );
    const bestLocal = matches.local[0] ?? null;
    const bestTg = matches.telegram[0] ?? null;

    const trailerUrl = isAnime
      ? animeDetail?.trailer?.url ?? null
      : exploreDetail?.trailer_key
        ? `https://www.youtube.com/watch?v=${exploreDetail.trailer_key}`
        : null;

    const isJikanOnly =
      isAnime && detailTarget.item.source === "jikan" && !animeDetail;

    return (
      <div className="kp-detail-page">
        <div className="kp-detail-hero">
          <div className="kp-detail-hero__media" aria-hidden="true">
            {detailBackdropSrc ? (
              <img
                src={detailBackdropSrc}
                alt=""
                decoding="async"
                className="kp-detail-hero__bg"
              />
            ) : (
              <div className="kp-spotlight__fallback" />
            )}
            <div className="kp-detail-hero__scrim" />
          </div>

          <button
            type="button"
            className="kp-btn kp-btn--secondary kp-btn--sm kp-detail-hero__back"
            onClick={() => {
              detailReqRef.current += 1;
              setOpenMenu(null);
              setDetailTarget(null);
            }}
          >
            <ArrowLeft size={14} strokeWidth={2} aria-hidden="true" />
            <span>{isRu ? "Назад" : "Back"}</span>
          </button>

          <div className="kp-detail-hero__content">
            <div className="kp-detail-poster">
              {detailPosterSrc ? (
                <img src={detailPosterSrc} alt={dTitle} decoding="async" />
              ) : (
                <div className="kp-media-card__placeholder">
                  <Film size={28} strokeWidth={1.4} aria-hidden="true" />
                </div>
              )}
            </div>

            <div
              style={{
                display: "flex",
                flexDirection: "column",
                gap: 12,
                minWidth: 0,
              }}
            >
              {detailLogoSrc ? (
                <img
                  src={detailLogoSrc}
                  alt={dTitle}
                  className="kp-detail-logo"
                />
              ) : (
                <h1 className="kp-detail-title">{dTitle}</h1>
              )}

              {/* Multi-rating pills */}
              <div className="kp-detail-ratings">
                {!isAnime &&
                  typeof (exploreDetail?.rating ?? detailTarget.item.rating) ===
                    "number" &&
                  (exploreDetail?.rating ?? detailTarget.item.rating ?? 0) >
                    0 && (
                    <span className="kp-rating-chip kp-rating-chip--imdb">
                      <Star size={12} strokeWidth={2.2} aria-hidden="true" />
                      <span>
                        IMDb{" "}
                        {(
                          exploreDetail?.rating ??
                          detailTarget.item.rating ??
                          0
                        ).toFixed(1)}
                      </span>
                    </span>
                  )}
                {!isAnime &&
                  typeof exploreDetail?.vote_average === "number" &&
                  exploreDetail.vote_average > 0 && (
                    <span className="kp-rating-chip">
                      <span>TMDB {exploreDetail.vote_average.toFixed(1)}</span>
                    </span>
                  )}
                {isAnime &&
                  typeof (
                    animeDetail?.average_score ??
                    detailTarget.item.average_score
                  ) === "number" &&
                  (animeDetail?.average_score ??
                    detailTarget.item.average_score ??
                    0) > 0 && (
                    <span className="kp-rating-chip kp-rating-chip--mal">
                      <Sparkles size={12} aria-hidden="true" />
                      <span>
                        AniList{" "}
                        {Math.round(
                          animeDetail?.average_score ??
                            detailTarget.item.average_score ??
                            0,
                        )}
                        %
                      </span>
                    </span>
                  )}
                {dYear && <span className="kp-tag">{dYear}</span>}
                {!isAnime && exploreDetail?.runtime && (
                  <span className="kp-tag">
                    {formatRuntimeLabel(exploreDetail.runtime, isRu)}
                  </span>
                )}
                {isAnime && animeDetail?.episodes && (
                  <span className="kp-tag">{animeDetail.episodes} eps</span>
                )}
                {!isAnime && exploreDetail?.certification && (
                  <span className="kp-tag">{exploreDetail.certification}</span>
                )}
                {(isAnime ? animeDetail?.status : exploreDetail?.status) && (
                  <span className="kp-tag">
                    {isAnime ? animeDetail?.status : exploreDetail?.status}
                  </span>
                )}
                {dGenres.slice(0, 4).map((g) => (
                  <span key={g} className="kp-tag">
                    {g}
                  </span>
                ))}
              </div>

              {dOverview && (
                <p
                  style={{
                    margin: 0,
                    maxWidth: 700,
                    fontSize: 13.5,
                    lineHeight: 1.58,
                    color: "rgba(245,245,247,0.82)",
                  }}
                >
                  {dOverview}
                </p>
              )}

              {/* Smart Library Match Play CTA + Secondary Actions */}
              <div className="kp-detail-match-cta">
                {bestLocal && onOpenFile ? (
                  <button
                    type="button"
                    className="kp-btn kp-btn--primary kp-btn--lg"
                    onClick={() => onOpenFile(bestLocal.path)}
                  >
                    <Play size={15} fill="currentColor" aria-hidden="true" />
                    <span>
                      {isRu ? "Смотреть локально" : "Play Local"}
                      {parseMediaFilename(bestLocal.name).resolution
                        ? ` · ${parseMediaFilename(bestLocal.name).resolution}`
                        : ""}
                    </span>
                  </button>
                ) : bestTg && onOpenFile ? (
                  <button
                    type="button"
                    className="kp-btn kp-btn--primary kp-btn--lg"
                    disabled={streamingMatch}
                    onClick={() => void handlePlayMatchedTelegram(bestTg)}
                  >
                    {streamingMatch ? (
                      <Loader2 size={15} className="kp-spin" aria-hidden="true" />
                    ) : (
                      <Play size={15} fill="currentColor" aria-hidden="true" />
                    )}
                    <span>{isRu ? "Из Telegram Cloud" : "Stream Cloud"}</span>
                  </button>
                ) : (
                  <button
                    type="button"
                    className="kp-btn kp-btn--primary kp-btn--lg"
                    onClick={() => onOpenFile?.()}
                  >
                    <Search size={15} strokeWidth={2} aria-hidden="true" />
                    <span>{isRu ? "Открыть файл" : "Open File"}</span>
                  </button>
                )}

                {trailerUrl && (
                  <button
                    type="button"
                    className="kp-btn kp-btn--secondary kp-btn--lg"
                    onClick={() => void openUrl(trailerUrl)}
                  >
                    <ExternalLink size={14} aria-hidden="true" />
                    <span>{isRu ? "Трейлер" : "Trailer"}</span>
                  </button>
                )}

                <div className="kp-popover-anchor">
                  <button
                    type="button"
                    className="kp-btn kp-btn--secondary kp-btn--lg"
                    aria-expanded={openMenu === "wl"}
                    onClick={() =>
                      setOpenMenu((cur) => (cur === "wl" ? null : "wl"))
                    }
                  >
                    {currentWlStatus ? (
                      <Check size={14} strokeWidth={2.4} aria-hidden="true" />
                    ) : (
                      <Bookmark size={14} strokeWidth={2} aria-hidden="true" />
                    )}
                    <span>
                      {currentWlStatus
                        ? isRu
                          ? STATUS_LABELS[currentWlStatus].ru
                          : STATUS_LABELS[currentWlStatus].en
                        : isRu
                          ? "В список"
                          : "Watchlist"}
                    </span>
                    <ChevronDown size={13} aria-hidden="true" />
                  </button>
                  {openMenu === "wl" && (
                    <div className="kp-popover kp-popover--left" role="menu">
                      {ALL_STATUSES.map((st) => (
                        <button
                          key={st}
                          type="button"
                          role="menuitem"
                          className={`kp-popover__item ${
                            currentWlStatus === st
                              ? "kp-popover__item--active"
                              : ""
                          }`}
                          onClick={() => {
                            setWatchlistEntry({
                              key: dKey,
                              id: String(detailTarget.item.id),
                              source: isAnime
                                ? detailTarget.item.source === "jikan"
                                  ? "jikan"
                                  : "anilist"
                                : detailTarget.item.source === "imdb"
                                  ? "imdb"
                                  : "tmdb",
                              media_type: isAnime
                                ? "anime"
                                : detailTarget.item.media_type,
                              title: dTitle,
                              year: dYear,
                              poster_url: isAnime
                                ? detailTarget.item.cover_image ?? null
                                : detailTarget.item.poster_url ?? null,
                              rating: detailTarget.item.rating ?? null,
                              status: st,
                              updated_at: Date.now(),
                            });
                            setOpenMenu(null);
                          }}
                        >
                          <span>{isRu ? STATUS_LABELS[st].ru : STATUS_LABELS[st].en}</span>
                          {currentWlStatus === st && <Check size={12} aria-hidden="true" />}
                        </button>
                      ))}
                      {currentWlStatus && (
                        <button
                          type="button"
                          role="menuitem"
                          className="kp-popover__item kp-popover__item--danger"
                          onClick={() => {
                            removeWatchlistEntry(dKey);
                            setOpenMenu(null);
                          }}
                        >
                          <span>{isRu ? "Убрать из списка" : "Remove"}</span>
                        </button>
                      )}
                    </div>
                  )}
                </div>

                <button
                  type="button"
                  className="kp-icon-btn kp-icon-btn--bordered"
                  style={{ width: 42, height: 42 }}
                  title={isRu ? "Копировать название" : "Copy Title"}
                  aria-label="Copy title"
                  onClick={() => {
                    if (navigator.clipboard?.writeText) {
                      void navigator.clipboard.writeText(dTitle).catch(() => {});
                    }
                  }}
                >
                  <Copy size={15} strokeWidth={2} aria-hidden="true" />
                </button>
              </div>
            </div>
          </div>
        </div>

        <div className="kp-view__inner">
          {detailLoading && (
            <div style={{ display: "inline-flex", alignItems: "center", gap: 8, color: "var(--kp-text-2)", fontSize: 13 }}>
              <Loader2 size={15} className="kp-spin" aria-hidden="true" />
              <span>{isRu ? "Загрузка метаданных..." : "Loading full metadata..."}</span>
            </div>
          )}

          {detailError && (
            <div className="kp-empty" style={{ padding: 24 }}>
              <AlertCircle size={20} aria-hidden="true" />
              <p className="kp-empty__desc">{detailError}</p>
            </div>
          )}

          {isJikanOnly && (
            <div className="kp-stats-strip">
              <span>
                {isRu
                  ? "Найдено через резервный поиск Jikan/MAL."
                  : "Loaded via Jikan / MyAnimeList fallback search."}
              </span>
              <button
                type="button"
                className="kp-btn kp-btn--secondary kp-btn--sm"
                style={{ marginLeft: "auto" }}
                onClick={() =>
                  void openUrl(`https://myanimelist.net/anime/${detailTarget.item.id}`)
                }
              >
                <ExternalLink size={12} aria-hidden="true" />
                <span>MyAnimeList</span>
              </button>
            </div>
          )}

          {/* AniZip Episodes Rail (Anime) */}
          {isAnime &&
            animeDetail?.anizip?.episodes &&
            animeDetail.anizip.episodes.length > 0 && (
              <section className="kp-section">
                <div className="kp-section-head">
                  <h2 className="kp-section-title">
                    {isRu ? "Эпизоды" : "Episodes"}{" "}
                    <span className="kp-count">
                      {animeDetail.anizip.episodes.length}
                    </span>
                  </h2>
                </div>
                <div className="kp-episodes-rail">
                  {animeDetail.anizip.episodes.slice(0, 36).map((ep) => (
                    <EpisodeThumbCard
                      key={`${ep.season_number ?? 1}-${ep.episode_number}`}
                      title={
                        ep.title ||
                        `${isRu ? "Эпизод" : "Episode"} ${ep.episode_number}`
                      }
                      sub={`E${String(ep.episode_number).padStart(2, "0")}${
                        ep.air_date ? ` · ${ep.air_date}` : ""
                      }`}
                      imageUrl={ep.image_url}
                      unwatched
                    />
                  ))}
                </div>
              </section>
            )}

          {/* TMDB Seasons Rail (Series) */}
          {!isAnime &&
            exploreDetail?.seasons &&
            exploreDetail.seasons.length > 0 && (
              <section className="kp-section">
                <div className="kp-section-head">
                  <h2 className="kp-section-title">
                    {isRu ? "Сезоны" : "Seasons"}{" "}
                    <span className="kp-count">
                      {exploreDetail.seasons.length}
                    </span>
                  </h2>
                </div>
                <div className="kp-episodes-rail">
                  {exploreDetail.seasons.map((season) => (
                    <EpisodeThumbCard
                      key={season.season_number}
                      title={season.name}
                      sub={`${season.episode_count} ${
                        isRu ? "эп." : "eps"
                      }${season.air_date ? ` · ${season.air_date.slice(0, 4)}` : ""}`}
                      imageUrl={season.poster_url}
                      unwatched={false}
                    />
                  ))}
                </div>
              </section>
            )}

          {/* Prequel / Sequel Relations (Anime) */}
          {isAnime &&
            animeDetail?.relations &&
            animeDetail.relations.length > 0 && (
              <section className="kp-section">
                <h2 className="kp-section-title">
                  {isRu ? "Связанные тайтлы" : "Franchise & Relations"}
                </h2>
                <div className="kp-relations-row">
                  {animeDetail.relations.slice(0, 12).map((rel) => (
                    <RelationChip
                      key={`${rel.relation_type}-${rel.anilist_id}`}
                      label={rel.relation_type.replace(/_/g, " ")}
                      title={rel.title}
                      imageUrl={rel.cover_image}
                      onClick={() =>
                        void openFullDetail({
                          kind: "anime",
                          item: {
                            id: rel.anilist_id,
                            mal_id: rel.mal_id ?? null,
                            title: rel.title,
                            source: "anilist",
                            banner_image: rel.banner_image ?? null,
                            cover_image: rel.cover_image ?? null,
                            average_score: rel.average_score ?? null,
                            episodes: rel.episodes ?? null,
                            status: rel.status ?? null,
                            format: rel.format ?? null,
                            genres: [],
                          },
                        })
                      }
                    />
                  ))}
                </div>
              </section>
            )}

          {/* Cast & Crew / Characters Rail */}
          {isAnime &&
          animeDetail?.characters &&
          animeDetail.characters.length > 0 ? (
            <section className="kp-section">
              <h2 className="kp-section-title">
                {isRu ? "Персонажи и сэйю" : "Characters & Voice Cast"}
              </h2>
              <div className="kp-cast-rail">
                {animeDetail.characters.slice(0, 18).map((ch) => (
                  <CastAvatarCard
                    key={ch.id}
                    name={ch.name}
                    role={ch.voice_actor_name || ch.role || ""}
                    imageUrl={ch.image_url}
                  />
                ))}
              </div>
            </section>
          ) : !isAnime &&
            exploreDetail?.credits &&
            exploreDetail.credits.length > 0 ? (
            <section className="kp-section">
              <h2 className="kp-section-title">
                {isRu ? "В ролях" : "Cast & Crew"}
              </h2>
              <div className="kp-cast-rail">
                {exploreDetail.credits.slice(0, 18).map((credit, i) => (
                  <CastAvatarCard
                    key={`${credit.name}-${i}`}
                    name={credit.name}
                    role={credit.role}
                    imageUrl={credit.image_url}
                  />
                ))}
              </div>
            </section>
          ) : null}
        </div>
      </div>
    );
  }

  /* ── Discover / Category / Anime / Schedule / Watchlist ── */
  const capBadges: string[] = [];
  if (capabilities?.has_tmdb || capabilities?.has_gateway) capBadges.push("TMDB");
  if (capabilities?.has_fanart) capBadges.push("Fanart");
  if (capabilities?.has_trakt) capBadges.push("Trakt ready");
  capBadges.push("AniList");
  capBadges.push("TVmaze");

  const activeDay =
    animeSchedule?.days.find((d) => d.date === selectedScheduleDay) ??
    animeSchedule?.days[0] ??
    null;

  return (
    <div className="kp-view">
      {/* Header + Floating Sub-Nav */}
      <div className="kp-section-head">
        <div className="kp-section-title-group">
          <h1 className="kp-page-title">
            {debouncedQuery
              ? isRu
                ? `Поиск: «${debouncedQuery}»`
                : `Search: "${debouncedQuery}"`
              : isRu
                ? "Обзор"
                : "Explore"}
          </h1>
          <span className="kp-count">{capBadges.join(" · ")}</span>
        </div>

        <div className="kp-toolbar">
          {debouncedQuery && onClearSearch && (
            <button
              type="button"
              className="kp-btn kp-btn--ghost kp-btn--sm"
              onClick={onClearSearch}
            >
              <X size={13} strokeWidth={2} aria-hidden="true" />
              <span>{isRu ? "Сбросить поиск" : "Clear Search"}</span>
            </button>
          )}
          <button
            type="button"
            className="kp-btn kp-btn--secondary kp-btn--sm"
            onClick={() => {
              if (subTab === "anime") void loadAnime();
              else if (subTab === "schedule") void loadSchedules();
              else void loadExploreCategory();
            }}
          >
            <RefreshCw
              size={13}
              strokeWidth={2}
              className={
                feedLoading || animeLoading || scheduleLoading
                  ? "kp-spin"
                  : undefined
              }
              aria-hidden="true"
            />
            <span>{isRu ? "Обновить" : "Refresh"}</span>
          </button>
        </div>
      </div>

      {!debouncedQuery && (
        <div
          style={{
            display: "flex",
            alignItems: "center",
            justifyContent: "space-between",
            gap: 12,
            flexWrap: "wrap",
          }}
        >
          <nav className="kp-explore-subnav" aria-label="Explore sections">
            {(
              [
                { id: "discover", en: "Discover", ru: "Обзор" },
                { id: "movies", en: "Movies", ru: "Фильмы" },
                { id: "series", en: "Series", ru: "Сериалы" },
                { id: "anime", en: "Anime", ru: "Аниме" },
                { id: "schedule", en: "Schedule", ru: "Расписание" },
                { id: "watchlist", en: "Watchlist", ru: "Список" },
              ] as const
            ).map((tab) => (
              <button
                key={tab.id}
                type="button"
                className={`kp-explore-subnav__btn ${
                  subTab === tab.id ? "kp-explore-subnav__btn--active" : ""
                }`}
                onClick={() => setSubTab(tab.id)}
              >
                <span>{isRu ? tab.ru : tab.en}</span>
                {tab.id === "watchlist" && watchlist.length > 0 && (
                  <span className="kp-count">{watchlist.length}</span>
                )}
              </button>
            ))}
          </nav>

          {(subTab === "movies" || subTab === "series") && (
            <div className="kp-popover-anchor">
              <button
                type="button"
                className="kp-pill"
                aria-expanded={openMenu === "sort"}
                onClick={() =>
                  setOpenMenu((cur) => (cur === "sort" ? null : "sort"))
                }
              >
                <span>
                  {sort === "trending"
                    ? isRu
                      ? "В тренде"
                      : "Trending"
                    : sort === "top_rated"
                      ? isRu
                        ? "Топ рейтинга"
                        : "Top Rated"
                      : isRu
                        ? "Новые"
                        : "Newest"}
                </span>
                <ChevronDown size={13} aria-hidden="true" />
              </button>
              {openMenu === "sort" && (
                <div className="kp-popover" role="menu">
                  {(
                    [
                      ["trending", isRu ? "В тренде" : "Trending"],
                      ["top_rated", isRu ? "Топ рейтинга" : "Top Rated"],
                      ["newest", isRu ? "Новые" : "Newest"],
                    ] as const
                  ).map(([val, label]) => (
                    <button
                      key={val}
                      type="button"
                      role="menuitem"
                      className={`kp-popover__item ${
                        sort === val ? "kp-popover__item--active" : ""
                      }`}
                      onClick={() => {
                        setSort(val);
                        setOpenMenu(null);
                      }}
                    >
                      <span>{label}</span>
                    </button>
                  ))}
                </div>
              )}
            </div>
          )}

          {subTab === "anime" && (
            <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
              <div className="kp-popover-anchor">
                <button
                  type="button"
                  className="kp-pill"
                  aria-expanded={openMenu === "genre"}
                  onClick={() =>
                    setOpenMenu((cur) => (cur === "genre" ? null : "genre"))
                  }
                >
                  <span>{animeGenre ?? (isRu ? "Жанр" : "Genre")}</span>
                  <ChevronDown size={13} aria-hidden="true" />
                </button>
                {openMenu === "genre" && (
                  <div
                    className="kp-popover"
                    style={{ maxHeight: 280, overflowY: "auto" }}
                    role="menu"
                  >
                    <button
                      type="button"
                      role="menuitem"
                      className={`kp-popover__item ${!animeGenre ? "kp-popover__item--active" : ""}`}
                      onClick={() => {
                        setAnimeGenre(null);
                        setOpenMenu(null);
                      }}
                    >
                      <span>{isRu ? "Все жанры" : "All Genres"}</span>
                    </button>
                    {ANIME_GENRES.map((g) => (
                      <button
                        key={g}
                        type="button"
                        role="menuitem"
                        className={`kp-popover__item ${animeGenre === g ? "kp-popover__item--active" : ""}`}
                        onClick={() => {
                          setAnimeGenre(g);
                          setOpenMenu(null);
                        }}
                      >
                        <span>{g}</span>
                      </button>
                    ))}
                  </div>
                )}
              </div>

              <div className="kp-popover-anchor">
                <button
                  type="button"
                  className="kp-pill"
                  aria-expanded={openMenu === "season"}
                  onClick={() =>
                    setOpenMenu((cur) => (cur === "season" ? null : "season"))
                  }
                >
                  <span>{animeSeason ?? (isRu ? "Сезон" : "Season")}</span>
                  <ChevronDown size={13} aria-hidden="true" />
                </button>
                {openMenu === "season" && (
                  <div className="kp-popover" role="menu">
                    <button
                      type="button"
                      role="menuitem"
                      className={`kp-popover__item ${!animeSeason ? "kp-popover__item--active" : ""}`}
                      onClick={() => {
                        setAnimeSeason(null);
                        setOpenMenu(null);
                      }}
                    >
                      <span>{isRu ? "Текущий сезон" : "Current Season"}</span>
                    </button>
                    {ANIME_SEASONS.map((s) => (
                      <button
                        key={s}
                        type="button"
                        role="menuitem"
                        className={`kp-popover__item ${animeSeason === s ? "kp-popover__item--active" : ""}`}
                        onClick={() => {
                          setAnimeSeason(s);
                          setOpenMenu(null);
                        }}
                      >
                        <span>{s}</span>
                      </button>
                    ))}
                  </div>
                )}
              </div>

              {(animeGenre || animeSeason) && (
                <button
                  type="button"
                  className="kp-btn kp-btn--ghost kp-btn--sm"
                  onClick={() => {
                    setAnimeGenre(null);
                    setAnimeSeason(null);
                  }}
                >
                  {isRu ? "Сброс" : "Reset"}
                </button>
              )}
            </div>
          )}
        </div>
      )}

      {/* Search Mode */}
      {debouncedQuery ? (
        feedLoading ? (
          <div className="kp-poster-grid">
            {Array.from({ length: 12 }).map((_, idx) => (
              <div key={idx} className="kp-poster-card">
                <div className="kp-poster-card__media kp-skeleton" />
              </div>
            ))}
          </div>
        ) : searchResults.length === 0 && animeSearchResults.length === 0 ? (
          <div className="kp-empty">
            <div className="kp-empty__icon">
              <Search size={22} aria-hidden="true" />
            </div>
            <h3 className="kp-empty__title">
              {isRu ? "Ничего не найдено" : "No results found"}
            </h3>
            <p className="kp-empty__desc">
              {isRu
                ? "Попробуйте другой поисковый запрос."
                : "Try searching with a different title."}
            </p>
          </div>
        ) : (
          <div style={{ display: "flex", flexDirection: "column", gap: 28 }}>
            {searchResults.length > 0 && (
              <section className="kp-section">
                <h2 className="kp-section-title">
                  {isRu ? "Фильмы и сериалы" : "Movies & Series"}{" "}
                  <span className="kp-count">{searchResults.length}</span>
                </h2>
                <div className="kp-poster-grid">
                  {searchResults.map((item) => (
                    <ExplorePosterCard
                      key={`${item.source}-${item.id}`}
                      title={item.title}
                      sub={item.year ?? item.media_type}
                      imageUrl={item.poster_url}
                      rating={item.rating}
                      inWatchlist={watchlistMap.has(
                        watchlistKey(item.source, item.id),
                      )}
                      onOpen={() =>
                        void openFullDetail({ kind: "explore", item })
                      }
                      onQuickInfo={() =>
                        setDrawerTarget({ kind: "explore", item })
                      }
                      onToggleWatchlist={() => toggleExploreWatchlist(item)}
                    />
                  ))}
                </div>
              </section>
            )}
            {animeSearchResults.length > 0 && (
              <section className="kp-section">
                <h2 className="kp-section-title">
                  {isRu ? "Аниме" : "Anime"}{" "}
                  <span className="kp-count">{animeSearchResults.length}</span>
                </h2>
                <div className="kp-poster-grid">
                  {animeSearchResults.map((item) => (
                    <ExplorePosterCard
                      key={`${item.source}-${item.id}`}
                      title={item.title}
                      sub={[item.season_year, item.format]
                        .filter(Boolean)
                        .join(" · ")}
                      imageUrl={item.cover_image}
                      rating={item.rating}
                      badgeBottomLeft={
                        item.episodes ? `${item.episodes} EP` : item.source.toUpperCase()
                      }
                      inWatchlist={watchlistMap.has(
                        watchlistKey(item.source, item.id),
                      )}
                      onOpen={() =>
                        void openFullDetail({ kind: "anime", item })
                      }
                      onQuickInfo={() =>
                        setDrawerTarget({ kind: "anime", item })
                      }
                      onToggleWatchlist={() => toggleAnimeWatchlist(item)}
                    />
                  ))}
                </div>
              </section>
            )}
          </div>
        )
      ) : subTab === "schedule" ? (
        <div style={{ display: "flex", flexDirection: "column", gap: 18 }}>
          <div className="kp-segmented" role="tablist">
            <button
              type="button"
              role="tab"
              aria-selected={scheduleMode === "anime"}
              className={`kp-segmented__btn ${scheduleMode === "anime" ? "kp-segmented__btn--active" : ""}`}
              onClick={() => setScheduleMode("anime")}
            >
              <Calendar size={13} aria-hidden="true" />
              <span>{isRu ? "Аниме (7 дней)" : "Anime (7 Days)"}</span>
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={scheduleMode === "tv"}
              className={`kp-segmented__btn ${scheduleMode === "tv" ? "kp-segmented__btn--active" : ""}`}
              onClick={() => setScheduleMode("tv")}
            >
              <Tv size={13} aria-hidden="true" />
              <span>{isRu ? "ТВ сегодня" : "TV Today"}</span>
            </button>
          </div>

          {scheduleLoading ? (
            <div className="kp-media-grid">
              {Array.from({ length: 6 }).map((_, idx) => (
                <div key={idx} className="kp-media-card__thumb kp-skeleton" />
              ))}
            </div>
          ) : scheduleMode === "anime" && animeSchedule ? (
            <>
              <div className="kp-pills-row">
                {animeSchedule.days.map((day, i) => (
                  <button
                    key={day.date}
                    type="button"
                    className={`kp-pill ${activeDay?.date === day.date ? "kp-pill--active" : ""}`}
                    onClick={() => setSelectedScheduleDay(day.date)}
                  >
                    <span>
                      {i === 0
                        ? isRu
                          ? "Сегодня"
                          : "Today"
                        : formatDayLabel(day.date, isRu)}
                    </span>
                    <span style={{ opacity: 0.65 }}>{day.entries.length}</span>
                  </button>
                ))}
              </div>
              {activeDay && (
                activeDay.entries.length === 0 ? (
                  <div className="kp-empty">
                    <Calendar size={22} aria-hidden="true" />
                    <p className="kp-empty__desc">
                      {isRu
                        ? "На этот день нет запланированных релизов."
                        : "No anime episodes scheduled for this day."}
                    </p>
                  </div>
                ) : (
                <div className="kp-schedule-grid" style={{ gridTemplateColumns: "repeat(auto-fill, minmax(260px, 1fr))" }}>
                  {activeDay.entries.map((entry) => (
                    <button
                      key={entry.schedule_id}
                      type="button"
                      className="kp-schedule-card"
                      onClick={() =>
                        void openFullDetail({
                          kind: "anime",
                          item: {
                            id: entry.anilist_id,
                            mal_id: entry.mal_id ?? null,
                            title: entry.title,
                            source: "anilist",
                            cover_image: entry.cover_image ?? null,
                            banner_image: entry.banner_image ?? null,
                            average_score: entry.average_score ?? null,
                            episodes: entry.total_episodes ?? null,
                            format: entry.format ?? null,
                            genres: entry.genres,
                          },
                        })
                      }
                    >
                      <div className="kp-schedule-card__top">
                        <span className="kp-badge kp-badge--watch">
                          <Clock size={10} aria-hidden="true" />
                          <span>{formatCountdown(entry.time_until_airing)}</span>
                        </span>
                        <span>
                          EP {entry.episode} · {formatAirTime(entry.airing_at)}
                        </span>
                      </div>
                      <div className="kp-schedule-card__title">{entry.title}</div>
                      {entry.genres.length > 0 && (
                        <div style={{ fontSize: 11, color: "var(--kp-text-3)" }}>
                          {entry.genres.slice(0, 3).join(" · ")}
                        </div>
                      )}
                    </button>
                  ))}
                </div>
                )
              )}
            </>
          ) : tvSchedule ? (
            <>
              <div className="kp-media-grid">
                {tvSchedule.items.map((item) => (
                  <TvScheduleCard key={item.episode_id} item={item} />
                ))}
              </div>
              <p style={{ margin: 0, fontSize: 11.5, color: "var(--kp-text-3)" }}>
                {tvSchedule.attribution}
              </p>
            </>
          ) : (
            <div className="kp-empty">
              <Calendar size={22} aria-hidden="true" />
              <p className="kp-empty__desc">
                {isRu ? "Расписание недоступно." : "Schedule currently unavailable."}
              </p>
            </div>
          )}
        </div>
      ) : subTab === "watchlist" ? (
        <div style={{ display: "flex", flexDirection: "column", gap: 18 }}>
          <div className="kp-pills-row">
            <button
              type="button"
              className={`kp-pill ${watchlistFilter === "all" ? "kp-pill--active" : ""}`}
              onClick={() => setWatchlistFilter("all")}
            >
              {isRu ? "Все" : "All"} ({watchlist.length})
            </button>
            {ALL_STATUSES.map((st) => {
              const count = watchlist.filter((w) => w.status === st).length;
              return (
                <button
                  key={st}
                  type="button"
                  className={`kp-pill ${watchlistFilter === st ? "kp-pill--active" : ""}`}
                  onClick={() => setWatchlistFilter(st)}
                >
                  {isRu ? STATUS_LABELS[st].ru : STATUS_LABELS[st].en} ({count})
                </button>
              );
            })}
          </div>
          {(() => {
            const list =
              watchlistFilter === "all"
                ? watchlist
                : watchlist.filter((w) => w.status === watchlistFilter);
            if (list.length === 0) {
              return (
                <div className="kp-empty">
                  <div className="kp-empty__icon">
                    <Bookmark size={22} aria-hidden="true" />
                  </div>
                  <h3 className="kp-empty__title">
                    {isRu ? "Список пуст" : "Your watchlist is empty"}
                  </h3>
                  <p className="kp-empty__desc">
                    {isRu
                      ? "Добавляйте фильмы, сериалы и аниме из Обзора."
                      : "Save movies, series, and anime from Explore."}
                  </p>
                </div>
              );
            }
            return (
              <div className="kp-poster-grid">
                {list.map((entry) => (
                  <ExplorePosterCard
                    key={entry.key}
                    title={entry.title}
                    sub={[
                      entry.year,
                      isRu
                        ? STATUS_LABELS[entry.status].ru
                        : STATUS_LABELS[entry.status].en,
                    ]
                      .filter(Boolean)
                      .join(" · ")}
                    imageUrl={entry.poster_url}
                    rating={entry.rating}
                    inWatchlist
                    onOpen={() => {
                      if (entry.source === "anilist" || entry.source === "jikan") {
                        void openFullDetail({
                          kind: "anime",
                          item: {
                            id: Number(entry.id) || 0,
                            title: entry.title,
                            source: entry.source,
                            cover_image: entry.poster_url ?? null,
                            rating: entry.rating ?? null,
                            genres: [],
                          },
                        });
                      } else {
                        void openFullDetail({
                          kind: "explore",
                          item: {
                            id: entry.id,
                            title: entry.title,
                            media_type: entry.media_type,
                            source: entry.source,
                            year: entry.year ?? null,
                            poster_url: entry.poster_url ?? null,
                            rating: entry.rating ?? null,
                          },
                        });
                      }
                    }}
                    onToggleWatchlist={() => removeWatchlistEntry(entry.key)}
                  />
                ))}
              </div>
            );
          })()}
        </div>
      ) : (
        <div style={{ display: "flex", flexDirection: "column", gap: 28 }}>
          <ExploreSpotlight
            slides={spotlightSlides}
            onAmbientChange={onAmbientChange}
            isRu={isRu}
          />

          {feedError && subTab !== "anime" && (
            <div className="kp-empty" style={{ padding: 24 }}>
              <AlertCircle size={20} aria-hidden="true" />
              <p className="kp-empty__desc">{feedError}</p>
            </div>
          )}
          {animeError && subTab === "anime" && (
            <div className="kp-empty" style={{ padding: 24 }}>
              <AlertCircle size={20} aria-hidden="true" />
              <p className="kp-empty__desc">{animeError}</p>
            </div>
          )}

          {subTab === "discover" && (
            <>
              <section className="kp-section">
                <h2 className="kp-section-title">
                  {isRu ? "В тренде сейчас" : "Trending Now"}
                </h2>
                <div className="kp-poster-grid">
                  {(feedLoading ? [] : discoverItems.slice(0, 12)).map((item) => (
                    <ExplorePosterCard
                      key={`${item.source}-${item.id}`}
                      title={item.title}
                      sub={item.year ?? item.media_type}
                      imageUrl={item.poster_url}
                      rating={item.rating}
                      inWatchlist={watchlistMap.has(
                        watchlistKey(item.source, item.id),
                      )}
                      onOpen={() =>
                        void openFullDetail({ kind: "explore", item })
                      }
                      onQuickInfo={() =>
                        setDrawerTarget({ kind: "explore", item })
                      }
                      onToggleWatchlist={() => toggleExploreWatchlist(item)}
                    />
                  ))}
                  {feedLoading &&
                    Array.from({ length: 6 }).map((_, i) => (
                      <div key={i} className="kp-poster-card__media kp-skeleton" />
                    ))}
                </div>
                {!feedLoading && !feedError && discoverItems.length === 0 && (
                  <div className="kp-empty">
                    <div className="kp-empty__icon">
                      <Film size={20} aria-hidden="true" />
                    </div>
                    <p className="kp-empty__desc">
                      {isRu
                        ? "Каталог временно недоступен. Попробуйте обновить."
                        : "Catalog is temporarily unavailable. Try refreshing."}
                    </p>
                  </div>
                )}
              </section>

              {animeFeed && animeFeed.trending.length > 0 && (
                <section className="kp-section">
                  <div className="kp-section-head">
                    <h2 className="kp-section-title">
                      {isRu ? "Аниме в тренде" : "Trending Anime"}
                    </h2>
                    <button
                      type="button"
                      className="kp-btn kp-btn--ghost kp-btn--sm"
                      onClick={() => setSubTab("anime")}
                    >
                      <span>{isRu ? "Все" : "See All"}</span>
                      <ArrowRight size={13} strokeWidth={2.2} aria-hidden="true" />
                    </button>
                  </div>
                  <div className="kp-poster-grid">
                    {animeFeed.trending.slice(0, 12).map((item) => (
                      <ExplorePosterCard
                        key={`${item.source}-${item.id}`}
                        title={item.title}
                        sub={[item.season_year, item.format]
                          .filter(Boolean)
                          .join(" · ")}
                        imageUrl={item.cover_image}
                        rating={item.rating}
                        badgeBottomLeft={
                          item.next_airing_episode
                            ? `EP ${item.next_airing_episode.episode}`
                            : item.episodes
                              ? `${item.episodes} EP`
                              : null
                        }
                        inWatchlist={watchlistMap.has(
                          watchlistKey(item.source, item.id),
                        )}
                        onOpen={() =>
                          void openFullDetail({ kind: "anime", item })
                        }
                        onQuickInfo={() =>
                          setDrawerTarget({ kind: "anime", item })
                        }
                        onToggleWatchlist={() => toggleAnimeWatchlist(item)}
                      />
                    ))}
                  </div>
                </section>
              )}
            </>
          )}

          {subTab === "movies" && (
            feedLoading && moviesItems.length === 0 ? (
              <div className="kp-poster-grid">
                {Array.from({ length: 12 }).map((_, i) => (
                  <div key={i} className="kp-poster-card__media kp-skeleton" />
                ))}
              </div>
            ) : !feedError && moviesItems.length === 0 ? (
              <div className="kp-empty">
                <div className="kp-empty__icon">
                  <Film size={20} aria-hidden="true" />
                </div>
                <p className="kp-empty__desc">
                  {isRu ? "Фильмы не найдены." : "No movies available right now."}
                </p>
              </div>
            ) : (
            <div className="kp-poster-grid">
              {sortExploreList(moviesItems).map((item) => (
                <ExplorePosterCard
                  key={`${item.source}-${item.id}`}
                  title={item.title}
                  sub={item.year ?? "Movie"}
                  imageUrl={item.poster_url}
                  rating={item.rating}
                  inWatchlist={watchlistMap.has(
                    watchlistKey(item.source, item.id),
                  )}
                  onOpen={() => void openFullDetail({ kind: "explore", item })}
                  onQuickInfo={() => setDrawerTarget({ kind: "explore", item })}
                  onToggleWatchlist={() => toggleExploreWatchlist(item)}
                />
              ))}
            </div>
            )
          )}

          {subTab === "series" && (
            feedLoading && seriesItems.length === 0 ? (
              <div className="kp-poster-grid">
                {Array.from({ length: 12 }).map((_, i) => (
                  <div key={i} className="kp-poster-card__media kp-skeleton" />
                ))}
              </div>
            ) : !feedError && seriesItems.length === 0 ? (
              <div className="kp-empty">
                <div className="kp-empty__icon">
                  <Tv size={20} aria-hidden="true" />
                </div>
                <p className="kp-empty__desc">
                  {isRu ? "Сериалы не найдены." : "No series available right now."}
                </p>
              </div>
            ) : (
            <div className="kp-poster-grid">
              {sortExploreList(seriesItems).map((item) => (
                <ExplorePosterCard
                  key={`${item.source}-${item.id}`}
                  title={item.title}
                  sub={item.year ?? "Series"}
                  imageUrl={item.poster_url}
                  rating={item.rating}
                  inWatchlist={watchlistMap.has(
                    watchlistKey(item.source, item.id),
                  )}
                  onOpen={() => void openFullDetail({ kind: "explore", item })}
                  onQuickInfo={() => setDrawerTarget({ kind: "explore", item })}
                  onToggleWatchlist={() => toggleExploreWatchlist(item)}
                />
              ))}
            </div>
            )
          )}

          {subTab === "anime" && (
            animeLoading ? (
              <div className="kp-poster-grid">
                {Array.from({ length: 12 }).map((_, i) => (
                  <div key={i} className="kp-poster-card__media kp-skeleton" />
                ))}
              </div>
            ) : animeFeed ? (
              <>
                <section className="kp-section">
                  <h2 className="kp-section-title">
                    {isRu ? "Популярное в этом сезоне" : "Popular This Season"}{" "}
                    <span className="kp-count">
                      {animeFeed.season} {animeFeed.season_year}
                    </span>
                  </h2>
                  <div className="kp-poster-grid">
                    {animeFeed.popular_this_season.map((item) => (
                      <ExplorePosterCard
                        key={`pop-${item.id}`}
                        title={item.title}
                        sub={[item.season_year, item.format]
                          .filter(Boolean)
                          .join(" · ")}
                        imageUrl={item.cover_image}
                        rating={item.rating}
                        badgeBottomLeft={
                          item.next_airing_episode
                            ? `EP ${item.next_airing_episode.episode}`
                            : item.episodes
                              ? `${item.episodes} EP`
                              : null
                        }
                        inWatchlist={watchlistMap.has(
                          watchlistKey(item.source, item.id),
                        )}
                        onOpen={() =>
                          void openFullDetail({ kind: "anime", item })
                        }
                        onQuickInfo={() =>
                          setDrawerTarget({ kind: "anime", item })
                        }
                        onToggleWatchlist={() => toggleAnimeWatchlist(item)}
                      />
                    ))}
                  </div>
                </section>

                <section className="kp-section">
                  <h2 className="kp-section-title">
                    {isRu ? "Топ рейтинга" : "Top Rated Anime"}
                  </h2>
                  <div className="kp-poster-grid">
                    {animeFeed.top_rated.map((item) => (
                      <ExplorePosterCard
                        key={`top-${item.id}`}
                        title={item.title}
                        sub={[item.season_year, item.format]
                          .filter(Boolean)
                          .join(" · ")}
                        imageUrl={item.cover_image}
                        rating={item.rating}
                        inWatchlist={watchlistMap.has(
                          watchlistKey(item.source, item.id),
                        )}
                        onOpen={() =>
                          void openFullDetail({ kind: "anime", item })
                        }
                        onQuickInfo={() =>
                          setDrawerTarget({ kind: "anime", item })
                        }
                        onToggleWatchlist={() => toggleAnimeWatchlist(item)}
                      />
                    ))}
                  </div>
                </section>
              </>
            ) : null
          )}
        </div>
      )}

      {/* Stremio-style Quick Side-Inspector Drawer */}
      {drawerTarget && (
        <QuickInspectorDrawer
          target={drawerTarget}
          inWatchlist={watchlistMap.has(
            watchlistKey(drawerTarget.item.source, drawerTarget.item.id),
          )}
          isRu={isRu}
          onClose={() => setDrawerTarget(null)}
          onOpenFull={() => void openFullDetail(drawerTarget)}
          onToggleWatchlist={() =>
            drawerTarget.kind === "explore"
              ? toggleExploreWatchlist(drawerTarget.item)
              : toggleAnimeWatchlist(drawerTarget.item)
          }
        />
      )}
    </div>
  );
}

function EpisodeThumbCard({
  title,
  sub,
  imageUrl,
  unwatched,
}: {
  title: string;
  sub: string;
  imageUrl?: string | null;
  unwatched: boolean;
}) {
  const { ref, visible } = useLazyVisible<HTMLDivElement>("240px");
  const { src } = useRemoteImage(visible ? imageUrl : null, "explore");
  return (
    <div ref={ref} className="kp-episode-card" style={{ cursor: "default" }}>
      <div className="kp-episode-card__thumb">
        {src ? (
          <img src={src} alt={title} decoding="async" className="kp-episode-card__img" />
        ) : (
          <div className="kp-media-card__placeholder">
            <Tv size={20} strokeWidth={1.5} aria-hidden="true" />
          </div>
        )}
        {unwatched && <span className="kp-unwatched-tri" aria-hidden="true" />}
      </div>
      <div className="kp-media-card__meta">
        <span className="kp-media-card__title" title={title}>
          {title}
        </span>
        <span className="kp-media-card__sub">{sub}</span>
      </div>
    </div>
  );
}

function RelationChip({
  label,
  title,
  imageUrl,
  onClick,
}: {
  label: string;
  title: string;
  imageUrl?: string | null;
  onClick: () => void;
}) {
  const { src } = useRemoteImage(imageUrl, "explore");
  return (
    <button type="button" className="kp-relation-chip" onClick={onClick}>
      {src ? (
        <img src={src} alt="" className="kp-relation-chip__thumb" decoding="async" />
      ) : (
        <div
          className="kp-relation-chip__thumb"
          style={{ display: "flex", alignItems: "center", justifyContent: "center" }}
        >
          <Film size={12} aria-hidden="true" />
        </div>
      )}
      <span style={{ display: "flex", flexDirection: "column", alignItems: "flex-start" }}>
        <span style={{ fontSize: 10, color: "var(--kp-text-3)", textTransform: "uppercase" }}>
          {label}
        </span>
        <span style={{ maxWidth: 160, overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>
          {title}
        </span>
      </span>
    </button>
  );
}

function CastAvatarCard({
  name,
  role,
  imageUrl,
}: {
  name: string;
  role: string;
  imageUrl?: string | null;
}) {
  const { ref, visible } = useLazyVisible<HTMLDivElement>("200px");
  const { src } = useRemoteImage(visible ? imageUrl : null, "explore");
  return (
    <div ref={ref} className="kp-cast-card">
      <div className="kp-cast-card__avatar">
        {src ? (
          <img src={src} alt={name} decoding="async" />
        ) : (
          <User size={22} strokeWidth={1.6} aria-hidden="true" />
        )}
      </div>
      <div className="kp-cast-card__name" title={name}>
        {name}
      </div>
      {role && (
        <div className="kp-cast-card__role" title={role}>
          {role}
        </div>
      )}
    </div>
  );
}

function TvScheduleCard({
  item,
}: {
  item: TvScheduleResponse["items"][number];
}) {
  const { ref, visible } = useLazyVisible<HTMLElement>("260px");
  const { src } = useRemoteImage(
    visible ? (item.still_url ?? item.poster_url) : null,
    "explore",
  );
  return (
    <article ref={ref} className="kp-media-card" style={{ cursor: "default" }}>
      <div className="kp-media-card__thumb">
        {src ? (
          <img
            src={src}
            alt={item.show_name}
            decoding="async"
            className="kp-media-card__img"
          />
        ) : (
          <div className="kp-media-card__placeholder">
            <Tv size={22} strokeWidth={1.5} aria-hidden="true" />
          </div>
        )}
        {item.airtime && (
          <span className="kp-media-card__duration">{item.airtime}</span>
        )}
      </div>
      <div className="kp-media-card__meta">
        <span className="kp-media-card__title">{item.show_name}</span>
        <span className="kp-media-card__sub">
          {item.season && item.episode_number
            ? `S${String(item.season).padStart(2, "0")}E${String(item.episode_number).padStart(2, "0")}`
            : item.episode_name}
          {item.network ? ` · ${item.network}` : ""}
        </span>
      </div>
    </article>
  );
}

function QuickInspectorDrawer({
  target,
  inWatchlist,
  isRu,
  onClose,
  onOpenFull,
  onToggleWatchlist,
}: {
  target: PendingExploreTarget;
  inWatchlist: boolean;
  isRu: boolean;
  onClose: () => void;
  onOpenFull: () => void;
  onToggleWatchlist: () => void;
}) {
  const isAnime = target.kind === "anime";
  const imageUrl = isAnime
    ? (target.item.banner_image ?? target.item.cover_image)
    : (target.item.backdrop_url ?? target.item.poster_url);
  const { src } = useRemoteImage(imageUrl, "explore");
  const title = target.item.title;
  const overview = isAnime ? target.item.description : target.item.overview;
  const rating = isAnime ? target.item.average_score : target.item.rating;

  return (
    <div className="kp-drawer-backdrop" onClick={onClose}>
      <aside className="kp-drawer" onClick={(e) => e.stopPropagation()}>
        <div
          style={{
            position: "relative",
            height: 220,
            background: "var(--kp-surface-2)",
            overflow: "hidden",
            flexShrink: 0,
          }}
        >
          {src && (
            <img
              src={src}
              alt=""
              style={{ width: "100%", height: "100%", objectFit: "cover" }}
            />
          )}
          <div
            style={{
              position: "absolute",
              inset: 0,
              background:
                "linear-gradient(180deg, rgba(22, 21, 26, 0.16) 0%, rgba(22, 21, 26, 0.96) 100%)",
            }}
          />
          <button
            type="button"
            className="kp-icon-btn kp-icon-btn--bordered"
            style={{ position: "absolute", top: 14, right: 14 }}
            aria-label={isRu ? "Закрыть" : "Close"}
            onClick={onClose}
          >
            <X size={15} aria-hidden="true" />
          </button>
        </div>
        <div
          style={{
            padding: "4px 22px 24px",
            display: "flex",
            flexDirection: "column",
            gap: 14,
          }}
        >
          <h2 style={{ margin: 0, fontSize: 22, fontWeight: 700 }}>{title}</h2>
          <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
            {typeof rating === "number" && rating > 0 && (
              <span
                className={`kp-badge ${isAnime ? "kp-badge--mal" : "kp-badge--imdb"}`}
              >
                {isAnime
                  ? `AniList ${Math.round(rating)}%`
                  : `IMDb ${rating.toFixed(1)}`}
              </span>
            )}
            {isAnime && target.item.episodes && (
              <span className="kp-badge">{target.item.episodes} eps</span>
            )}
            {!isAnime && target.item.year && (
              <span className="kp-badge">{target.item.year}</span>
            )}
          </div>
          {overview && (
            <p
              style={{
                margin: 0,
                fontSize: 13,
                lineHeight: 1.58,
                color: "var(--kp-text-2)",
              }}
            >
              {overview}
            </p>
          )}
          <div style={{ display: "flex", gap: 8, marginTop: 6 }}>
            <button
              type="button"
              className="kp-btn kp-btn--primary"
              style={{ flex: "1 1 auto" }}
              onClick={onOpenFull}
            >
              <Play size={14} fill="currentColor" aria-hidden="true" />
              <span>{isRu ? "Открыть страницу" : "Full Details"}</span>
            </button>
            <button
              type="button"
              className="kp-btn kp-btn--secondary"
              onClick={onToggleWatchlist}
            >
              {inWatchlist ? <Check size={14} aria-hidden="true" /> : <Bookmark size={14} aria-hidden="true" />}
              <span>{inWatchlist ? (isRu ? "В списке" : "Saved") : (isRu ? "Список" : "Save")}</span>
            </button>
          </div>
        </div>
      </aside>
    </div>
  );
}
