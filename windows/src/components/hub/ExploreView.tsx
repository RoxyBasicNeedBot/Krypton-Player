import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { invoke } from "@tauri-apps/api/core";
import {
  AlertCircle,
  Calendar,
  Film,
  Loader2,
  RefreshCw,
  Search,
  Star,
  X,
} from "lucide-react";
import { useTranslation } from "../../i18n/LanguageContext";
import {
  extractErrorMessage,
  formatRuntimeLabel,
  type ExploreCategory,
  type ExploreDetail,
  type ExploreItem,
} from "../../types/hub";

interface ExploreViewProps {
  searchQuery: string;
}

const CATEGORIES: ReadonlyArray<{
  id: ExploreCategory;
  en: string;
  ru: string;
}> = [
  { id: "trending", en: "Trending", ru: "В тренде" },
  { id: "movies", en: "Movies", ru: "Фильмы" },
  { id: "series", en: "Series", ru: "Сериалы" },
  { id: "kdrama", en: "K-Dramas", ru: "Дорамы" },
  { id: "top_rated", en: "Top Rated", ru: "Топ рейтинга" },
  { id: "action", en: "Action", ru: "Боевики" },
  { id: "comedy", en: "Comedy", ru: "Комедии" },
  { id: "scifi", en: "Sci-Fi", ru: "Фантастика" },
];

export function ExploreView({ searchQuery }: ExploreViewProps) {
  const { locale } = useTranslation();
  const isRu = locale === "ru";

  const [category, setCategory] = useState<ExploreCategory>("trending");
  const [items, setItems] = useState<ExploreItem[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [debouncedQuery, setDebouncedQuery] = useState("");

  const feedReqIdRef = useRef(0);
  const detailReqIdRef = useRef(0);

  // Cache fetched remote image data URLs so CSP stays strict ('self' data: blob:).
  const imageCacheRef = useRef<Map<string, string | null>>(new Map());
  const inflightImagesRef = useRef<Set<string>>(new Set());
  const [imagesVersion, setImagesVersion] = useState(0);

  // Detail modal state
  const [activeItem, setActiveItem] = useState<ExploreItem | null>(null);
  const [detail, setDetail] = useState<ExploreDetail | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailError, setDetailError] = useState<string | null>(null);

  useEffect(() => {
    const trimmed = searchQuery.trim();
    const timer = window.setTimeout(() => {
      setDebouncedQuery(trimmed);
    }, 320);
    return () => window.clearTimeout(timer);
  }, [searchQuery]);

  const fetchFeed = useCallback(
    async (cat: ExploreCategory, query: string) => {
      const reqId = ++feedReqIdRef.current;
      setLoading(true);
      setError(null);
      try {
        const result = query
          ? await invoke<ExploreItem[]>("explore_search", { query })
          : await invoke<ExploreItem[]>("explore_get_feed", { category: cat });
        if (reqId !== feedReqIdRef.current) return;
        setItems(Array.isArray(result) ? result : []);
      } catch (err) {
        if (reqId !== feedReqIdRef.current) return;
        setError(
          extractErrorMessage(
            err,
            isRu
              ? "Не удалось загрузить каталог."
              : "Failed to load Explore catalog.",
          ),
        );
        setItems([]);
      } finally {
        if (reqId === feedReqIdRef.current) {
          setLoading(false);
        }
      }
    },
    [isRu],
  );

  useEffect(() => {
    void fetchFeed(category, debouncedQuery);
  }, [category, debouncedQuery, fetchFeed]);

  const ensureImage = useCallback((url?: string | null) => {
    if (!url) return;
    if (url.startsWith("data:")) {
      if (!imageCacheRef.current.has(url)) {
        imageCacheRef.current.set(url, url);
        setImagesVersion((v) => v + 1);
      }
      return;
    }
    if (imageCacheRef.current.has(url) || inflightImagesRef.current.has(url)) {
      return;
    }
    inflightImagesRef.current.add(url);
    invoke<string | null>("explore_fetch_image", { url })
      .then((dataUrl) => {
        imageCacheRef.current.set(url, dataUrl ?? null);
        setImagesVersion((v) => v + 1);
      })
      .catch(() => {
        imageCacheRef.current.set(url, null);
      })
      .finally(() => {
        inflightImagesRef.current.delete(url);
      });
  }, []);

  const featured = useMemo(() => {
    if (debouncedQuery || items.length === 0) return null;
    return items.find((item) => item.backdrop_url) ?? items[0];
  }, [debouncedQuery, items]);

  useEffect(() => {
    if (featured?.backdrop_url) {
      ensureImage(featured.backdrop_url);
    } else if (featured?.poster_url) {
      ensureImage(featured.poster_url);
    }
    // Load visible posters in modest batches without flooding IPC.
    let queued = 0;
    for (const item of items) {
      if (queued >= 28) break;
      if (
        item.poster_url &&
        !imageCacheRef.current.has(item.poster_url) &&
        !inflightImagesRef.current.has(item.poster_url)
      ) {
        ensureImage(item.poster_url);
        queued += 1;
      }
    }
  }, [ensureImage, featured, items]);

  const getCachedImage = (url?: string | null): string | null => {
    if (!url) return null;
    if (url.startsWith("data:")) return url;
    return imageCacheRef.current.get(url) ?? null;
  };

  // Trigger dependency read cleanly so cached images re-render.
  void imagesVersion;

  const openDetail = useCallback(
    async (item: ExploreItem) => {
      const reqId = ++detailReqIdRef.current;
      setActiveItem(item);
      setDetail(null);
      setDetailError(null);
      setDetailLoading(true);
      if (item.backdrop_url) ensureImage(item.backdrop_url);
      if (item.poster_url) ensureImage(item.poster_url);
      try {
        const result = await invoke<ExploreDetail>("explore_get_detail", {
          id: item.id,
          mediaType: item.media_type,
          source: item.source,
        });
        if (reqId !== detailReqIdRef.current) return;
        setDetail(result);
        if (result.backdrop_url) ensureImage(result.backdrop_url);
        if (result.poster_url) ensureImage(result.poster_url);
      } catch (err) {
        if (reqId !== detailReqIdRef.current) return;
        setDetailError(
          extractErrorMessage(
            err,
            isRu
              ? "Не удалось загрузить подробности."
              : "Failed to load title details.",
          ),
        );
      } finally {
        if (reqId === detailReqIdRef.current) {
          setDetailLoading(false);
        }
      }
    },
    [ensureImage, isRu],
  );

  const closeDetail = useCallback(() => {
    detailReqIdRef.current += 1;
    setActiveItem(null);
    setDetail(null);
    setDetailError(null);
    setDetailLoading(false);
  }, []);

  useEffect(() => {
    if (!activeItem) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === "Escape") closeDetail();
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [activeItem, closeDetail]);

  const featuredBg = featured
    ? getCachedImage(featured.backdrop_url) ?? getCachedImage(featured.poster_url)
    : null;

  return (
    <div className="kp-view">
      <div className="kp-section-head">
        <div className="kp-section-title-group">
          <h1 className="kp-page-title">
            {debouncedQuery
              ? isRu
                ? `Поиск: «${debouncedQuery}»`
                : `Results for "${debouncedQuery}"`
              : isRu
                ? "Обзор"
                : "Explore"}
          </h1>
          {!loading && items.length > 0 && (
            <span className="kp-count">{items.length}</span>
          )}
        </div>
        <div className="kp-toolbar">
          <button
            type="button"
            className="kp-btn kp-btn--secondary kp-btn--sm"
            onClick={() => void fetchFeed(category, debouncedQuery)}
            disabled={loading}
          >
            <RefreshCw
              size={13}
              strokeWidth={2}
              className={loading ? "kp-spin" : undefined}
              aria-hidden="true"
            />
            <span>{isRu ? "Обновить" : "Refresh"}</span>
          </button>
        </div>
      </div>

      {!debouncedQuery && (
        <div className="kp-pills-row" role="tablist" aria-label={isRu ? "Категории" : "Categories"}>
          {CATEGORIES.map((cat) => (
            <button
              key={cat.id}
              type="button"
              role="tab"
              aria-selected={category === cat.id}
              className={`kp-pill ${category === cat.id ? "kp-pill--active" : ""}`}
              onClick={() => setCategory(cat.id)}
            >
              {isRu ? cat.ru : cat.en}
            </button>
          ))}
        </div>
      )}

      {featured && (
        <section className="kp-explore-hero">
          {featuredBg && (
            <img
              src={featuredBg}
              alt=""
              className="kp-explore-hero__bg"
              aria-hidden="true"
            />
          )}
          <div className="kp-explore-hero__scrim" aria-hidden="true" />
          <div className="kp-explore-hero__content">
            <h2 className="kp-explore-hero__title">{featured.title}</h2>
            <div className="kp-explore-hero__meta">
              {featured.year && (
                <span className="kp-tag">
                  <Calendar size={11} strokeWidth={2} aria-hidden="true" />
                  <span>{featured.year}</span>
                </span>
              )}
              {typeof featured.rating === "number" && featured.rating > 0 && (
                <span className="kp-tag">
                  <Star size={11} strokeWidth={2} aria-hidden="true" />
                  <span>{featured.rating.toFixed(1)}</span>
                </span>
              )}
              <span className="kp-tag">
                {featured.media_type === "tv" || featured.media_type === "series"
                  ? isRu
                    ? "Сериал"
                    : "Series"
                  : isRu
                    ? "Фильм"
                    : "Movie"}
              </span>
            </div>
            {featured.overview && (
              <p className="kp-explore-hero__overview">{featured.overview}</p>
            )}
            <div>
              <button
                type="button"
                className="kp-btn kp-btn--primary"
                onClick={() => void openDetail(featured)}
              >
                <span>{isRu ? "Подробнее" : "Details"}</span>
              </button>
            </div>
          </div>
        </section>
      )}

      {error ? (
        <div className="kp-empty">
          <div className="kp-empty__icon">
            <AlertCircle size={22} strokeWidth={1.8} aria-hidden="true" />
          </div>
          <h3 className="kp-empty__title">
            {isRu ? "Ошибка загрузки" : "Unable to load catalog"}
          </h3>
          <p className="kp-empty__desc">{error}</p>
          <button
            type="button"
            className="kp-btn kp-btn--secondary"
            onClick={() => void fetchFeed(category, debouncedQuery)}
          >
            <RefreshCw size={14} strokeWidth={2} aria-hidden="true" />
            <span>{isRu ? "Повторить" : "Retry"}</span>
          </button>
        </div>
      ) : loading ? (
        <div className="kp-poster-grid">
          {Array.from({ length: 12 }).map((_, idx) => (
            <div key={idx} className="kp-poster-card">
              <div className="kp-poster-card__media kp-skeleton" />
              <div
                className="kp-skeleton"
                style={{ height: 12, width: "78%", borderRadius: 6 }}
              />
              <div
                className="kp-skeleton"
                style={{ height: 10, width: "42%", borderRadius: 6 }}
              />
            </div>
          ))}
        </div>
      ) : items.length === 0 ? (
        <div className="kp-empty">
          <div className="kp-empty__icon">
            {debouncedQuery ? (
              <Search size={22} strokeWidth={1.8} aria-hidden="true" />
            ) : (
              <Film size={22} strokeWidth={1.8} aria-hidden="true" />
            )}
          </div>
          <h3 className="kp-empty__title">
            {debouncedQuery
              ? isRu
                ? "Ничего не найдено"
                : "No titles found"
              : isRu
                ? "Каталог пуст"
                : "Nothing to show"}
          </h3>
          <p className="kp-empty__desc">
            {debouncedQuery
              ? isRu
                ? "Попробуйте другой поисковый запрос."
                : "Try a different search query."
              : isRu
                ? "Попробуйте обновить страницу или выбрать другую категорию."
                : "Try refreshing or picking another category."}
          </p>
        </div>
      ) : (
        <div className="kp-poster-grid">
          {items.map((item) => {
            const poster = getCachedImage(item.poster_url);
            return (
              <button
                key={`${item.source}-${item.id}`}
                type="button"
                className="kp-poster-card"
                onClick={() => void openDetail(item)}
              >
                <div className="kp-poster-card__media">
                  {poster ? (
                    <img
                      src={poster}
                      alt={item.title}
                      className="kp-poster-card__img"
                    />
                  ) : (
                    <div
                      className="kp-video-card__placeholder"
                      style={{ width: "100%", height: "100%" }}
                    >
                      <Film size={24} strokeWidth={1.5} aria-hidden="true" />
                    </div>
                  )}
                  {typeof item.rating === "number" && item.rating > 0 && (
                    <span className="kp-poster-card__rating">
                      <Star size={10} strokeWidth={2.2} aria-hidden="true" />
                      <span>{item.rating.toFixed(1)}</span>
                    </span>
                  )}
                </div>
                <div className="kp-poster-card__title">{item.title}</div>
                <div className="kp-poster-card__sub">
                  {[
                    item.year,
                    item.media_type === "tv" || item.media_type === "series"
                      ? isRu
                        ? "Сериал"
                        : "Series"
                      : isRu
                        ? "Фильм"
                        : "Movie",
                  ]
                    .filter(Boolean)
                    .join(" · ")}
                </div>
              </button>
            );
          })}
        </div>
      )}

      {activeItem && (
        <div
          className="kp-detail-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label={activeItem.title}
          onClick={closeDetail}
        >
          <div className="kp-detail-modal" onClick={(e) => e.stopPropagation()}>
            <div className="kp-detail-modal__hero">
              {(() => {
                const bg =
                  getCachedImage(detail?.backdrop_url ?? activeItem.backdrop_url) ??
                  getCachedImage(detail?.poster_url ?? activeItem.poster_url);
                return bg ? <img src={bg} alt="" aria-hidden="true" /> : null;
              })()}
              <div className="kp-detail-modal__scrim" aria-hidden="true" />
              <button
                type="button"
                className="kp-detail-modal__close"
                aria-label={isRu ? "Закрыть" : "Close"}
                onClick={closeDetail}
              >
                <X size={16} strokeWidth={2} aria-hidden="true" />
              </button>
            </div>
            <div className="kp-detail-modal__body">
              <div className="kp-detail-modal__poster">
                {(() => {
                  const poster = getCachedImage(
                    detail?.poster_url ?? activeItem.poster_url,
                  );
                  return poster ? (
                    <img src={poster} alt={activeItem.title} />
                  ) : (
                    <div
                      className="kp-video-card__placeholder"
                      style={{ width: "100%", height: "100%" }}
                    >
                      <Film size={24} strokeWidth={1.5} aria-hidden="true" />
                    </div>
                  );
                })()}
              </div>
              <div className="kp-detail-modal__info">
                <h2 className="kp-detail-modal__title">
                  {detail?.title ?? activeItem.title}
                </h2>
                {detail?.tagline && (
                  <p className="kp-detail-modal__tagline">{detail.tagline}</p>
                )}
                <div className="kp-detail-modal__chips">
                  {(detail?.year ?? activeItem.year) && (
                    <span className="kp-tag">
                      {detail?.year ?? activeItem.year}
                    </span>
                  )}
                  {detail?.runtime && (
                    <span className="kp-tag">
                      {formatRuntimeLabel(detail.runtime, isRu)}
                    </span>
                  )}
                  {typeof (detail?.rating ?? activeItem.rating) === "number" &&
                    (detail?.rating ?? activeItem.rating ?? 0) > 0 && (
                      <span className="kp-tag">
                        <Star size={11} strokeWidth={2} aria-hidden="true" />
                        <span>
                          {(detail?.rating ?? activeItem.rating ?? 0).toFixed(1)}
                        </span>
                      </span>
                    )}
                  {(detail?.genres ?? []).slice(0, 4).map((genre) => (
                    <span key={genre} className="kp-tag">
                      {genre}
                    </span>
                  ))}
                </div>
                {detailLoading && (
                  <div
                    style={{
                      display: "inline-flex",
                      alignItems: "center",
                      gap: 8,
                      color: "rgba(255,255,255,0.62)",
                      fontSize: 12.5,
                    }}
                  >
                    <Loader2 size={14} className="kp-spin" aria-hidden="true" />
                    <span>
                      {isRu ? "Загрузка деталей..." : "Loading details..."}
                    </span>
                  </div>
                )}
                {detailError && (
                  <p
                    style={{
                      margin: 0,
                      fontSize: 12.5,
                      color: "rgba(255,140,136,0.92)",
                    }}
                  >
                    {detailError}
                  </p>
                )}
                {(detail?.overview ?? activeItem.overview) && (
                  <p className="kp-detail-modal__overview">
                    {detail?.overview ?? activeItem.overview}
                  </p>
                )}
                {detail?.cast && detail.cast.length > 0 && (
                  <p className="kp-detail-modal__cast">
                    <strong style={{ color: "#ffffff" }}>
                      {isRu ? "В ролях: " : "Cast: "}
                    </strong>
                    {detail.cast.slice(0, 8).join(", ")}
                  </p>
                )}
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
