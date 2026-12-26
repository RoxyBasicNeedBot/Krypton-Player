import {
  useCallback,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from "react";
import {
  ArrowRight,
  Check,
  ChevronLeft,
  ChevronRight,
  Clock,
  Film,
  FolderOpen,
  FolderPlus,
  Info,
  Play,
  Star,
} from "lucide-react";
import { useTranslation } from "../../i18n/LanguageContext";
import { TelegramMonoIcon } from "../common/KryptonBrandIcons";
import {
  formatBytes,
  formatDurationCompact,
  type ExploreItem,
  type HubTab,
  type LocalVideoItem,
  type TelegramVideoItem,
} from "../../types/hub";
import {
  extractAmbientRgb,
  formatRelativeDate,
  formatRemainingTime,
  parseMediaFilename,
  useLazyVisible,
  useRemoteImage,
} from "../../utils/hubMedia";

export interface HomeViewProps {
  videos: LocalVideoItem[];
  isScanning: boolean;
  defaultSet: boolean;
  onOpenFile: (path?: string) => void;
  onAddFolder?: () => void;
  onNavigate: (tab: HubTab) => void;
  onSetDefault: () => void;
  exploreItems?: ExploreItem[];
  exploreLoading?: boolean;
  telegramLinked?: boolean;
  telegramVideos?: TelegramVideoItem[];
  onOpenExploreItem?: (item: ExploreItem) => void;
  onOpenTelegramVideo?: (video: TelegramVideoItem) => void;
  onAmbientChange?: (rgb: string | null) => void;
}

type SpotlightSlide =
  | { kind: "local"; key: string; video: LocalVideoItem }
  | { kind: "explore"; key: string; item: ExploreItem };

function getProgressPct(video: LocalVideoItem): number {
  if (video.played_pct > 0) return Math.min(100, Math.max(0, video.played_pct));
  if (video.duration > 0 && video.position > 0) {
    return Math.min(100, Math.max(0, (video.position / video.duration) * 100));
  }
  return 0;
}

function badgeClass(label: string): string {
  const upper = label.toUpperCase();
  if (upper.includes("HDR") || upper === "DV") return "kp-badge kp-badge--hdr";
  return "kp-badge";
}

/* ─── Self-Subscribing Lazy Card Components (zero whole-grid re-render) ─── */

interface LocalCardProps {
  video: LocalVideoItem;
  isRu: boolean;
  showRemaining?: boolean;
  onOpen: (path: string) => void;
}

function LocalMediaCard({ video, isRu, showRemaining = false, onOpen }: LocalCardProps) {
  const { ref, visible } = useLazyVisible<HTMLButtonElement>("260px");
  const { src } = useRemoteImage(visible ? video.path : null, "local");
  const parsed = useMemo(() => parseMediaFilename(video.name), [video.name]);
  const pct = getProgressPct(video);
  const durationLabel = formatDurationCompact(video.duration);
  const remainingLabel = showRemaining
    ? formatRemainingTime(video.position, video.duration, isRu)
    : "";
  const relDate = formatRelativeDate(video.modified_epoch_secs, isRu);
  const subParts = showRemaining
    ? [remainingLabel || `${Math.round(pct)}%`, parsed.episodeLabel ?? video.folder_name]
    : [parsed.episodeLabel, formatBytes(video.size_bytes), relDate].filter(Boolean);

  return (
    <button
      ref={ref}
      type="button"
      className="kp-media-card"
      onClick={() => onOpen(video.path)}
    >
      <div className="kp-media-card__thumb">
        {src ? (
          <img
            src={src}
            alt={parsed.title}
            className="kp-media-card__img"
            loading="lazy"
          />
        ) : (
          <div className="kp-media-card__placeholder">
            <Film size={24} strokeWidth={1.6} aria-hidden="true" />
          </div>
        )}
        <span className="kp-media-card__play" aria-hidden="true">
          <Play size={16} fill="currentColor" strokeWidth={1.5} />
        </span>
        {parsed.badges.length > 0 && (
          <span className="kp-media-card__badges">
            {parsed.badges.slice(0, 2).map((badge) => (
              <span key={badge} className={badgeClass(badge)}>
                {badge}
              </span>
            ))}
          </span>
        )}
        {durationLabel && (
          <span className="kp-media-card__duration">{durationLabel}</span>
        )}
        {pct > 0 && !video.completed && (
          <div className="kp-progress" aria-hidden="true">
            <div className="kp-progress__fill" style={{ width: `${pct}%` }} />
          </div>
        )}
      </div>
      <div className="kp-media-card__meta">
        <span className="kp-media-card__title" title={video.name}>
          {parsed.title}
        </span>
        <span className="kp-media-card__sub">{subParts.join(" · ")}</span>
      </div>
    </button>
  );
}

interface TelegramCardProps {
  video: TelegramVideoItem;
  isRu: boolean;
  onOpen: (video: TelegramVideoItem) => void;
}

function TelegramMediaCard({ video, isRu, onOpen }: TelegramCardProps) {
  const { ref, visible } = useLazyVisible<HTMLButtonElement>("260px");
  const { src } = useRemoteImage(
    visible ? (video.thumbnail_id ?? null) : null,
    "telegram",
  );
  const parsed = useMemo(() => parseMediaFilename(video.name), [video.name]);
  const durationLabel = formatDurationCompact(video.duration);
  const relDate = formatRelativeDate(video.date_added, isRu);
  const subParts = [parsed.episodeLabel, formatBytes(video.size_bytes), relDate].filter(
    Boolean,
  );

  return (
    <button
      ref={ref}
      type="button"
      className="kp-media-card"
      onClick={() => onOpen(video)}
    >
      <div className="kp-media-card__thumb">
        {src ? (
          <img
            src={src}
            alt={parsed.title}
            className="kp-media-card__img"
            loading="lazy"
          />
        ) : (
          <div className="kp-media-card__placeholder">
            <TelegramMonoIcon size={24} />
          </div>
        )}
        <span className="kp-media-card__play" aria-hidden="true">
          <Play size={16} fill="currentColor" strokeWidth={1.5} />
        </span>
        {parsed.badges.length > 0 && (
          <span className="kp-media-card__badges">
            {parsed.badges.slice(0, 2).map((badge) => (
              <span key={badge} className={badgeClass(badge)}>
                {badge}
              </span>
            ))}
          </span>
        )}
        {durationLabel && (
          <span className="kp-media-card__duration">{durationLabel}</span>
        )}
      </div>
      <div className="kp-media-card__meta">
        <span className="kp-media-card__title" title={video.name}>
          {parsed.title}
        </span>
        <span className="kp-media-card__sub">{subParts.join(" · ")}</span>
      </div>
    </button>
  );
}

interface ExplorePosterProps {
  item: ExploreItem;
  isRu: boolean;
  onOpen: (item: ExploreItem) => void;
}

function ExplorePosterCard({ item, isRu, onOpen }: ExplorePosterProps) {
  const { ref, visible } = useLazyVisible<HTMLButtonElement>("260px");
  const { src } = useRemoteImage(
    visible ? (item.poster_url ?? null) : null,
    "explore",
  );
  const typeLabel =
    item.media_type === "tv"
      ? isRu
        ? "Сериал"
        : "Series"
      : isRu
        ? "Фильм"
        : "Movie";

  return (
    <button
      ref={ref}
      type="button"
      className="kp-poster-card"
      onClick={() => onOpen(item)}
    >
      <div className="kp-poster-card__media">
        {src ? (
          <img
            src={src}
            alt={item.title}
            className="kp-poster-card__img"
            loading="lazy"
          />
        ) : (
          <div className="kp-media-card__placeholder">
            <Film size={24} strokeWidth={1.5} aria-hidden="true" />
          </div>
        )}
        {typeof item.rating === "number" && item.rating > 0 && (
          <span className="kp-poster-card__rating">
            <Star size={10} fill="currentColor" strokeWidth={1.5} aria-hidden="true" />
            {item.rating.toFixed(1)}
          </span>
        )}
      </div>
      <span className="kp-poster-card__title" title={item.title}>
        {item.title}
      </span>
      <span className="kp-poster-card__sub">
        {[item.year, typeLabel].filter(Boolean).join(" · ")}
      </span>
    </button>
  );
}

/* ─── Scrollable Horizontal Rail Wrapper with Fade + Hover Chevrons ─── */

function ScrollRail({ children }: { children: ReactNode }) {
  const railRef = useRef<HTMLDivElement | null>(null);
  const [fade, setFade] = useState<"none" | "left" | "right" | "both">("none");

  const updateFade = useCallback(() => {
    const el = railRef.current;
    if (!el) return;
    const max = el.scrollWidth - el.clientWidth;
    if (max <= 4) {
      setFade("none");
      return;
    }
    const hasLeft = el.scrollLeft > 8;
    const hasRight = max - el.scrollLeft > 8;
    if (hasLeft && hasRight) setFade("both");
    else if (hasRight) setFade("right");
    else if (hasLeft) setFade("left");
    else setFade("none");
  }, []);

  useEffect(() => {
    updateFade();
    const el = railRef.current;
    if (!el) return;
    const onResize = () => updateFade();
    window.addEventListener("resize", onResize);
    const raf = window.requestAnimationFrame(updateFade);
    return () => {
      window.removeEventListener("resize", onResize);
      window.cancelAnimationFrame(raf);
    };
  }, [children, updateFade]);

  const scrollByDir = (dir: -1 | 1) => {
    const el = railRef.current;
    if (!el) return;
    const delta = Math.max(260, el.clientWidth * 0.78) * dir;
    el.scrollBy({ left: delta, behavior: "smooth" });
  };

  return (
    <div className="kp-rail-wrap">
      {(fade === "left" || fade === "both") && (
        <button
          type="button"
          className="kp-rail-chevron kp-rail-chevron--left"
          aria-label="Scroll left"
          onClick={() => scrollByDir(-1)}
        >
          <ChevronLeft size={16} strokeWidth={2} aria-hidden="true" />
        </button>
      )}
      <div
        ref={railRef}
        className="kp-rail"
        data-scroll-fade={fade === "none" ? undefined : fade}
        onScroll={updateFade}
      >
        {children}
      </div>
      {(fade === "right" || fade === "both") && (
        <button
          type="button"
          className="kp-rail-chevron kp-rail-chevron--right"
          aria-label="Scroll right"
          onClick={() => scrollByDir(1)}
        >
          <ChevronRight size={16} strokeWidth={2} aria-hidden="true" />
        </button>
      )}
    </div>
  );
}

/* ─── Home View ────────────────────────────────────────────────────── */

export function HomeView({
  videos,
  isScanning,
  defaultSet,
  onOpenFile,
  onAddFolder,
  onNavigate,
  onSetDefault,
  exploreItems = [],
  exploreLoading = false,
  telegramLinked = false,
  telegramVideos = [],
  onOpenExploreItem,
  onOpenTelegramVideo,
  onAmbientChange,
}: HomeViewProps) {
  const { locale } = useTranslation();
  const isRu = locale === "ru";

  const [slideIndex, setSlideIndex] = useState(0);
  const [heroPaused, setHeroPaused] = useState(false);

  const continueWatching = useMemo(() => {
    return videos
      .filter((v) => v.position > 5 && !v.completed)
      .sort((a, b) => b.modified_epoch_secs - a.modified_epoch_secs)
      .slice(0, 10);
  }, [videos]);

  const recentVideos = useMemo(() => {
    return [...videos]
      .sort((a, b) => b.modified_epoch_secs - a.modified_epoch_secs)
      .slice(0, 8);
  }, [videos]);

  const trendingExplore = useMemo(() => exploreItems.slice(0, 8), [exploreItems]);
  const latestTelegram = useMemo(() => telegramVideos.slice(0, 10), [telegramVideos]);

  // Spotlight carousel: Continue Watching #1 first, then top Explore Trending items.
  const slides = useMemo<SpotlightSlide[]>(() => {
    const out: SpotlightSlide[] = [];
    if (continueWatching.length > 0) {
      out.push({
        kind: "local",
        key: `cw-${continueWatching[0].path}`,
        video: continueWatching[0],
      });
    }
    for (const item of exploreItems.slice(0, 4)) {
      out.push({
        kind: "explore",
        key: `tr-${item.source}-${item.id}`,
        item,
      });
    }
    return out;
  }, [continueWatching, exploreItems]);

  const safeSlideIndex = slides.length > 0 ? slideIndex % slides.length : 0;
  const activeSlide = slides[safeSlideIndex] ?? null;

  // Fetch active spotlight image (local thumb or explore backdrop/poster).
  const activeImageUrl =
    activeSlide?.kind === "local"
      ? activeSlide.video.path
      : activeSlide?.kind === "explore"
        ? (activeSlide.item.backdrop_url ?? activeSlide.item.poster_url ?? null)
        : null;
  const activeImageKind = activeSlide?.kind === "local" ? "local" : "explore";
  const { src: activeHeroSrc } = useRemoteImage(activeImageUrl, activeImageKind);

  // Sync ambient top glow to active spotlight artwork (reset to default when neutral).
  useEffect(() => {
    if (!onAmbientChange || !activeHeroSrc) return;
    let cancelled = false;
    void extractAmbientRgb(activeHeroSrc).then((rgb) => {
      if (!cancelled) {
        onAmbientChange(rgb);
      }
    });
    return () => {
      cancelled = true;
    };
  }, [activeHeroSrc, onAmbientChange]);

  // Auto-advance spotlight carousel (paused on hover/focus or reduced motion).
  useEffect(() => {
    if (slides.length <= 1 || heroPaused) return;
    if (
      typeof window !== "undefined" &&
      window.matchMedia?.("(prefers-reduced-motion: reduce)").matches
    ) {
      return;
    }
    const timer = window.setInterval(() => {
      setSlideIndex((prev) => (prev + 1) % slides.length);
    }, 7500);
    return () => window.clearInterval(timer);
  }, [heroPaused, slides.length]);

  const handleOpenExplore = useCallback(
    (item: ExploreItem) => {
      if (onOpenExploreItem) {
        onOpenExploreItem(item);
      } else {
        onNavigate("explore");
      }
    },
    [onNavigate, onOpenExploreItem],
  );

  const handleOpenTelegram = useCallback(
    (video: TelegramVideoItem) => {
      if (onOpenTelegramVideo) {
        onOpenTelegramVideo(video);
      } else {
        onNavigate("telegram");
      }
    },
    [onNavigate, onOpenTelegramVideo],
  );

  const renderHeroBody = () => {
    if (!activeSlide) {
      return (
        <div className="kp-spotlight__copy">
          <span className="kp-spotlight__eyebrow">Krypton Player</span>
          <h1 className="kp-spotlight__title">
            {isRu ? "Кинотеатр без компромиссов" : "Cinema, effortless."}
          </h1>
          <p className="kp-spotlight__desc">
            {isRu
              ? "Аппаратное воспроизведение libmpv, локальная библиотека, Telegram Cloud и каталог Explore в одном окне."
              : "Hardware-accelerated libmpv playback, local library indexing, Telegram Cloud streaming, and Explore discovery."}
          </p>
          <div className="kp-spotlight__actions">
            <button
              type="button"
              className="kp-btn kp-btn--primary"
              onClick={() => onOpenFile()}
            >
              <Play size={14} fill="currentColor" strokeWidth={1.6} aria-hidden="true" />
              <span>{isRu ? "Открыть файл" : "Open File"}</span>
            </button>
            <button
              type="button"
              className="kp-btn kp-btn--secondary"
              onClick={() => onNavigate("explore")}
            >
              <span>{isRu ? "Открыть Explore" : "Browse Explore"}</span>
            </button>
          </div>
        </div>
      );
    }

    if (activeSlide.kind === "local") {
      const video = activeSlide.video;
      const parsed = parseMediaFilename(video.name);
      const pct = getProgressPct(video);
      const remaining = formatRemainingTime(video.position, video.duration, isRu);
      return (
        <div className="kp-spotlight__copy">
          <span className="kp-spotlight__eyebrow">
            <Clock size={12} strokeWidth={2.2} aria-hidden="true" />
            <span>{isRu ? "Продолжить просмотр" : "Continue Watching"}</span>
          </span>
          <h1 className="kp-spotlight__title">{parsed.title}</h1>
          <div className="kp-spotlight__meta">
            {parsed.episodeLabel && <span className="kp-badge">{parsed.episodeLabel}</span>}
            {parsed.badges.slice(0, 2).map((badge) => (
              <span key={badge} className={badgeClass(badge)}>
                {badge}
              </span>
            ))}
            {remaining && <span>{remaining}</span>}
            <span>·</span>
            <span>{video.folder_name}</span>
          </div>
          <div className="kp-spotlight__progress" aria-hidden="true">
            <div
              className="kp-spotlight__progress-fill"
              style={{ width: `${pct}%` }}
            />
          </div>
          <div className="kp-spotlight__actions">
            <button
              type="button"
              className="kp-btn kp-btn--primary"
              onClick={() => onOpenFile(video.path)}
            >
              <Play size={14} fill="currentColor" strokeWidth={1.6} aria-hidden="true" />
              <span>{isRu ? "Продолжить" : "Resume"}</span>
            </button>
            <button
              type="button"
              className="kp-btn kp-btn--secondary"
              onClick={() => onNavigate("local")}
            >
              <span>{isRu ? "Библиотека" : "Local Videos"}</span>
            </button>
          </div>
        </div>
      );
    }

    const item = activeSlide.item;
    const typeLabel =
      item.media_type === "tv"
        ? isRu
          ? "Сериал"
          : "Series"
        : isRu
          ? "Фильм"
          : "Movie";
    return (
      <div className="kp-spotlight__copy">
        <span className="kp-spotlight__eyebrow">
          <span>{isRu ? "В тренде" : "Trending Now"}</span>
          <span>·</span>
          <span>{typeLabel}</span>
        </span>
        <h1 className="kp-spotlight__title">{item.title}</h1>
        <div className="kp-spotlight__meta">
          {typeof item.rating === "number" && item.rating > 0 && (
            <span className="kp-badge kp-badge--imdb">
              <Star size={10} fill="currentColor" strokeWidth={1.5} aria-hidden="true" />
              {item.rating.toFixed(1)}
            </span>
          )}
          {item.year && <span>{item.year}</span>}
          {item.source && <span>· {item.source.toUpperCase()}</span>}
        </div>
        {item.overview && <p className="kp-spotlight__desc">{item.overview}</p>}
        <div className="kp-spotlight__actions">
          <button
            type="button"
            className="kp-btn kp-btn--primary"
            onClick={() => handleOpenExplore(item)}
          >
            <Info size={14} strokeWidth={2} aria-hidden="true" />
            <span>{isRu ? "Подробнее" : "Details"}</span>
          </button>
          <button
            type="button"
            className="kp-btn kp-btn--secondary"
            onClick={() => onNavigate("explore")}
          >
            <span>{isRu ? "Весь каталог" : "Explore All"}</span>
          </button>
        </div>
      </div>
    );
  };

  return (
    <div className="kp-view kp-view--hero">
      {/* Compact Spotlight Hero Carousel (bleeds cleanly behind titlebar) */}
      <section
        className="kp-spotlight"
        onMouseEnter={() => setHeroPaused(true)}
        onMouseLeave={() => setHeroPaused(false)}
        onFocusCapture={() => setHeroPaused(true)}
        onBlurCapture={() => setHeroPaused(false)}
      >
        <div className="kp-spotlight__media" aria-hidden="true">
          {activeHeroSrc ? (
            <img
              key={activeSlide?.key ?? "hero"}
              src={activeHeroSrc}
              alt=""
              className="kp-spotlight__img"
            />
          ) : (
            <div className="kp-spotlight__fallback" />
          )}
        </div>
        <div className="kp-spotlight__scrim" aria-hidden="true" />

        <div className="kp-spotlight__body">
          {renderHeroBody()}

          {slides.length > 1 && (
            <div className="kp-spotlight__controls">
              <button
                type="button"
                className="kp-spotlight__arrow"
                aria-label={isRu ? "Предыдущий слайд" : "Previous spotlight"}
                onClick={() =>
                  setSlideIndex((prev) => (prev - 1 + slides.length) % slides.length)
                }
              >
                <ChevronLeft size={15} strokeWidth={2} aria-hidden="true" />
              </button>
              <div className="kp-spotlight__dots" role="tablist" aria-label="Spotlight slides">
                {slides.map((slide, idx) => (
                  <button
                    key={slide.key}
                    type="button"
                    role="tab"
                    aria-selected={idx === safeSlideIndex}
                    aria-label={`Slide ${idx + 1}`}
                    className={`kp-spotlight__dot ${idx === safeSlideIndex ? "kp-spotlight__dot--active" : ""}`}
                    onClick={() => setSlideIndex(idx)}
                  />
                ))}
              </div>
              <button
                type="button"
                className="kp-spotlight__arrow"
                aria-label={isRu ? "Следующий слайд" : "Next spotlight"}
                onClick={() => setSlideIndex((prev) => (prev + 1) % slides.length)}
              >
                <ChevronRight size={15} strokeWidth={2} aria-hidden="true" />
              </button>
            </div>
          )}
        </div>
      </section>

      <div className="kp-view__inner">
        {/* Continue Watching Horizontal 16:9 Rail */}
        {continueWatching.length > 0 && (
          <section className="kp-section">
            <div className="kp-section-head">
              <div className="kp-section-title-group">
                <h2 className="kp-section-title">
                  {isRu ? "Продолжить просмотр" : "Continue Watching"}
                </h2>
                <span className="kp-count">{continueWatching.length}</span>
              </div>
            </div>
            <ScrollRail>
              {continueWatching.map((video) => (
                <LocalMediaCard
                  key={video.path}
                  video={video}
                  isRu={isRu}
                  showRemaining
                  onOpen={(p) => onOpenFile(p)}
                />
              ))}
            </ScrollRail>
          </section>
        )}

        {/* Slim 40px Quick Utility Strip */}
        <section
          className="kp-quick-strip"
          aria-label={isRu ? "Быстрые действия" : "Quick actions"}
        >
          <button
            type="button"
            className="kp-quick-pill"
            onClick={() => onOpenFile()}
          >
            <FolderOpen size={14} strokeWidth={2} aria-hidden="true" />
            <span>{isRu ? "Открыть файл" : "Open File"}</span>
          </button>

          <button
            type="button"
            className="kp-quick-pill"
            onClick={() => (onAddFolder ? onAddFolder() : onNavigate("local"))}
          >
            <FolderPlus size={14} strokeWidth={2} aria-hidden="true" />
            <span>{isRu ? "Добавить папку" : "Add Folder"}</span>
          </button>

          <button
            type="button"
            className="kp-quick-pill"
            onClick={() => onNavigate("telegram")}
          >
            <TelegramMonoIcon size={14} />
            <span>Telegram Cloud</span>
            {telegramLinked && (
              <>
                <span className="kp-quick-pill__dot" aria-hidden="true" />
                {telegramVideos.length > 0 && (
                  <span className="kp-quick-pill__meta">
                    {telegramVideos.length}
                  </span>
                )}
              </>
            )}
          </button>

          {!defaultSet && (
            <button
              type="button"
              className="kp-quick-pill"
              onClick={onSetDefault}
            >
              <Check size={14} strokeWidth={2.2} aria-hidden="true" />
              <span>{isRu ? "Сделать основным" : "Set Default"}</span>
            </button>
          )}
        </section>

        {/* Recently Added Local (16:9 grid, max 8) */}
        <section className="kp-section">
          <div className="kp-section-head">
            <div className="kp-section-title-group">
              <h2 className="kp-section-title">
                {isRu ? "Недавно добавленные" : "Recently Added Local"}
              </h2>
              <span className="kp-count">{videos.length}</span>
            </div>
            <button
              type="button"
              className="kp-btn kp-btn--ghost kp-btn--sm"
              onClick={() => onNavigate("local")}
            >
              <span>{isRu ? "Показать все" : "See All"}</span>
              <ArrowRight size={13} strokeWidth={2.2} aria-hidden="true" />
            </button>
          </div>

          {isScanning && recentVideos.length === 0 ? (
            <div className="kp-media-grid">
              {Array.from({ length: 4 }).map((_, i) => (
                <div key={i} className="kp-media-card" style={{ cursor: "default" }}>
                  <div className="kp-media-card__thumb kp-skeleton" />
                  <div
                    className="kp-skeleton"
                    style={{ height: 13, width: "68%", borderRadius: 6 }}
                  />
                  <div
                    className="kp-skeleton"
                    style={{ height: 11, width: "44%", borderRadius: 6 }}
                  />
                </div>
              ))}
            </div>
          ) : recentVideos.length === 0 ? (
            <div className="kp-empty">
              <div className="kp-empty__icon">
                <Film size={20} strokeWidth={1.7} aria-hidden="true" />
              </div>
              <h3 className="kp-empty__title">
                {isRu ? "Библиотека пока пуста" : "No local videos indexed yet"}
              </h3>
              <p className="kp-empty__desc">
                {isRu
                  ? "Добавьте папку с фильмами или откройте любой видеофайл напрямую."
                  : "Add a media folder or open any MKV, MP4, MOV, or WebM directly."}
              </p>
              <div style={{ display: "flex", gap: 8, marginTop: 4 }}>
                <button
                  type="button"
                  className="kp-btn kp-btn--primary kp-btn--sm"
                  onClick={() => onOpenFile()}
                >
                  {isRu ? "Открыть файл" : "Open File"}
                </button>
                <button
                  type="button"
                  className="kp-btn kp-btn--secondary kp-btn--sm"
                  onClick={() => (onAddFolder ? onAddFolder() : onNavigate("local"))}
                >
                  {isRu ? "Добавить папку" : "Add Folder"}
                </button>
              </div>
            </div>
          ) : (
            <div className="kp-media-grid">
              {recentVideos.map((video) => (
                <LocalMediaCard
                  key={video.path}
                  video={video}
                  isRu={isRu}
                  onOpen={(p) => onOpenFile(p)}
                />
              ))}
            </div>
          )}
        </section>

        {/* Telegram Cloud Latest Rail (only when linked and populated) */}
        {telegramLinked && latestTelegram.length > 0 && (
          <section className="kp-section">
            <div className="kp-section-head">
              <div className="kp-section-title-group">
                <h2 className="kp-section-title">
                  {isRu ? "Свежее в Telegram Cloud" : "Telegram Cloud Latest"}
                </h2>
                <span className="kp-count">{telegramVideos.length}</span>
              </div>
              <button
                type="button"
                className="kp-btn kp-btn--ghost kp-btn--sm"
                onClick={() => onNavigate("telegram")}
              >
                <span>{isRu ? "Показать все" : "See All"}</span>
                <ArrowRight size={13} strokeWidth={2.2} aria-hidden="true" />
              </button>
            </div>
            <ScrollRail>
              {latestTelegram.map((video) => (
                <TelegramMediaCard
                  key={video.file_id}
                  video={video}
                  isRu={isRu}
                  onOpen={handleOpenTelegram}
                />
              ))}
            </ScrollRail>
          </section>
        )}

        {/* Trending on Explore 2:3 Poster Rail */}
        {(trendingExplore.length > 0 || exploreLoading) && (
          <section className="kp-section">
            <div className="kp-section-head">
              <div className="kp-section-title-group">
                <h2 className="kp-section-title">
                  {isRu ? "В тренде на Explore" : "Trending on Explore"}
                </h2>
              </div>
              <button
                type="button"
                className="kp-btn kp-btn--ghost kp-btn--sm"
                onClick={() => onNavigate("explore")}
              >
                <span>{isRu ? "Показать все" : "See All"}</span>
                <ArrowRight size={13} strokeWidth={2.2} aria-hidden="true" />
              </button>
            </div>

            {exploreLoading && trendingExplore.length === 0 ? (
              <ScrollRail>
                {Array.from({ length: 6 }).map((_, i) => (
                  <div key={i} className="kp-poster-card" style={{ cursor: "default" }}>
                    <div className="kp-poster-card__media kp-skeleton" />
                    <div
                      className="kp-skeleton"
                      style={{ height: 12, width: "78%", borderRadius: 6 }}
                    />
                  </div>
                ))}
              </ScrollRail>
            ) : (
              <ScrollRail>
                {trendingExplore.map((item) => (
                  <ExplorePosterCard
                    key={`${item.source}-${item.id}`}
                    item={item}
                    isRu={isRu}
                    onOpen={handleOpenExplore}
                  />
                ))}
              </ScrollRail>
            )}
          </section>
        )}
      </div>
    </div>
  );
}
