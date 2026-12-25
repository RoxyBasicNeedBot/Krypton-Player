import { useEffect, useMemo } from "react";
import {
  ArrowRight,
  Check,
  Clock,
  Film,
  FolderOpen,
  Play,
} from "lucide-react";
import { useTranslation } from "../../i18n/LanguageContext";
import { KryptonLogoMark, TelegramMonoIcon } from "../common/KryptonBrandIcons";
import {
  formatBytes,
  formatDurationCompact,
  formatRelativeDate,
  formatVideoTitle,
  type HubTab,
  type LocalVideoItem,
} from "../../types/hub";

interface HomeViewProps {
  videos: LocalVideoItem[];
  isScanning: boolean;
  defaultSet: boolean;
  thumbnails: Record<string, string | null>;
  onRequestThumbnails: (paths: string[]) => void;
  onOpenFile: (path?: string) => void;
  onNavigate: (tab: HubTab) => void;
  onSetDefault: () => void;
}

function getProgressPct(video: LocalVideoItem): number {
  if (video.played_pct > 0) return Math.min(100, Math.max(0, video.played_pct));
  if (video.duration > 0 && video.position > 0) {
    return Math.min(100, Math.max(0, (video.position / video.duration) * 100));
  }
  return 0;
}

export function HomeView({
  videos,
  isScanning,
  defaultSet,
  thumbnails,
  onRequestThumbnails,
  onOpenFile,
  onNavigate,
  onSetDefault,
}: HomeViewProps) {
  const { locale } = useTranslation();
  const isRu = locale === "ru";

  const continueWatching = useMemo(() => {
    return videos
      .filter((v) => v.position > 5 && !v.completed)
      .sort((a, b) => b.modified_epoch_secs - a.modified_epoch_secs)
      .slice(0, 10);
  }, [videos]);

  const recentVideos = useMemo(() => {
    return [...videos]
      .sort((a, b) => b.modified_epoch_secs - a.modified_epoch_secs)
      .slice(0, 12);
  }, [videos]);

  useEffect(() => {
    const needed = new Set<string>();
    for (const v of continueWatching) needed.add(v.path);
    for (const v of recentVideos) needed.add(v.path);
    if (needed.size > 0) {
      onRequestThumbnails(Array.from(needed));
    }
  }, [continueWatching, onRequestThumbnails, recentVideos]);

  return (
    <div className="kp-view">
      <section className="kp-home-hero">
        <div className="kp-home-hero__left">
          <div className="kp-home-hero__mark">
            <KryptonLogoMark size={36} emblemOnly />
          </div>
          <div>
            <h1 className="kp-home-hero__title">Krypton Player</h1>
            <p className="kp-home-hero__subtitle">
              {isRu
                ? `${videos.length} видео в библиотеке · Аппаратный рендер libmpv`
                : `${videos.length} indexed videos · Hardware-accelerated libmpv`}
            </p>
          </div>
        </div>

        <button
          type="button"
          className="kp-btn kp-btn--primary"
          onClick={() => onOpenFile()}
        >
          <Play size={14} strokeWidth={2.2} aria-hidden="true" />
          <span>{isRu ? "Открыть видео" : "Open File"}</span>
        </button>
      </section>

      <section className="kp-bento" aria-label={isRu ? "Быстрые действия" : "Quick Actions"}>
        <button
          type="button"
          className="kp-bento-card"
          onClick={() => onOpenFile()}
        >
          <div className="kp-bento-card__icon">
            <Play size={17} strokeWidth={2} aria-hidden="true" />
          </div>
          <div>
            <div className="kp-bento-card__title">
              {isRu ? "Открыть файл" : "Open File"}
            </div>
            <div className="kp-bento-card__desc">
              {isRu ? "Любой MKV, MP4, MOV или WebM" : "Play any MKV, MP4, MOV, or WebM"}
            </div>
          </div>
        </button>

        <button
          type="button"
          className="kp-bento-card"
          onClick={() => onNavigate("local")}
        >
          <div className="kp-bento-card__icon">
            <FolderOpen size={17} strokeWidth={1.9} aria-hidden="true" />
          </div>
          <div>
            <div className="kp-bento-card__title">
              {isRu ? "Локальные видео" : "Local Videos"}
            </div>
            <div className="kp-bento-card__desc" style={{ fontVariantNumeric: "tabular-nums" }}>
              {isScanning
                ? isRu
                  ? "Сканирование…"
                  : "Scanning…"
                : isRu
                  ? `${videos.length} файлов готово`
                  : `${videos.length} files indexed`}
            </div>
          </div>
        </button>

        <button
          type="button"
          className="kp-bento-card"
          onClick={() => onNavigate("telegram")}
        >
          <div className="kp-bento-card__icon">
            <TelegramMonoIcon size={17} />
          </div>
          <div>
            <div className="kp-bento-card__title">
              {isRu ? "Облако Telegram" : "Telegram Cloud"}
            </div>
            <div className="kp-bento-card__desc">
              {isRu ? "Потоковый просмотр и каналы" : "Stream saved videos & channels"}
            </div>
          </div>
        </button>

        <button
          type="button"
          className="kp-bento-card"
          onClick={onSetDefault}
        >
          <div className="kp-bento-card__icon">
            <Check size={17} strokeWidth={2.2} aria-hidden="true" />
          </div>
          <div>
            <div className="kp-bento-card__title">
              {defaultSet
                ? isRu
                  ? "Настройки открыты"
                  : "Default Apps Opened"
                : isRu
                  ? "По умолчанию"
                  : "Set Default"}
            </div>
            <div className="kp-bento-card__desc">
              {isRu ? "Ассоциации файлов Windows" : "Register Windows video types"}
            </div>
          </div>
        </button>
      </section>

      {continueWatching.length > 0 && (
        <section style={{ display: "flex", flexDirection: "column", gap: 12 }}>
          <div className="kp-section-head">
            <div className="kp-section-title-group">
              <Clock size={16} strokeWidth={2} style={{ color: "rgba(255,255,255,0.62)" }} aria-hidden="true" />
              <h2 className="kp-section-title">
                {isRu ? "Продолжить просмотр" : "Continue Watching"}
              </h2>
              <span className="kp-count">{continueWatching.length}</span>
            </div>
          </div>

          <div className="kp-shelf">
            {continueWatching.map((video) => {
              const thumb = thumbnails[video.path];
              const pct = getProgressPct(video);
              const durationLabel = formatDurationCompact(video.duration);
              return (
                <button
                  key={video.path}
                  type="button"
                  className="kp-video-card"
                  onClick={() => onOpenFile(video.path)}
                >
                  <div className="kp-video-card__thumb">
                    {thumb ? (
                      <img
                        src={thumb}
                        alt={formatVideoTitle(video.name)}
                        className="kp-video-card__img"
                      />
                    ) : (
                      <div className="kp-video-card__placeholder">
                        <Film size={26} strokeWidth={1.6} aria-hidden="true" />
                      </div>
                    )}
                    <span className="kp-video-card__play" aria-hidden="true">
                      <Play size={16} fill="currentColor" strokeWidth={1.5} />
                    </span>
                    <span className="kp-video-card__badge-tl">{video.extension || "VID"}</span>
                    {durationLabel && (
                      <span className="kp-video-card__badge-br">{durationLabel}</span>
                    )}
                    <div className="kp-progress" aria-hidden="true">
                      <div className="kp-progress__fill" style={{ width: `${pct}%` }} />
                    </div>
                  </div>
                  <div className="kp-video-card__meta">
                    <span className="kp-video-card__title" title={video.name}>
                      {formatVideoTitle(video.name)}
                    </span>
                    <span className="kp-video-card__sub">
                      <span>{Math.round(pct)}%</span>
                      <span>·</span>
                      <span>{video.folder_name}</span>
                    </span>
                  </div>
                </button>
              );
            })}
          </div>
        </section>
      )}

      <section style={{ display: "flex", flexDirection: "column", gap: 12 }}>
        <div className="kp-section-head">
          <div className="kp-section-title-group">
            <h2 className="kp-section-title">
              {isRu ? "Недавние локальные видео" : "Recent Local Videos"}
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

        {recentVideos.length === 0 ? (
          <div className="kp-empty">
            <div className="kp-empty__icon">
              <Film size={22} strokeWidth={1.7} aria-hidden="true" />
            </div>
            <h3 className="kp-empty__title">
              {isScanning
                ? isRu
                  ? "Ищем видеофайлы…"
                  : "Scanning for local videos…"
                : isRu
                  ? "Библиотека пока пуста"
                  : "No local videos found yet"}
            </h3>
            <p className="kp-empty__desc">
              {isRu
                ? "Добавьте папку с фильмами в разделе «Локальные видео» или откройте файл напрямую."
                : "Add a folder inside Local Videos or open any video file directly."}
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
                onClick={() => onNavigate("local")}
              >
                {isRu ? "Локальные видео" : "Local Videos"}
              </button>
            </div>
          </div>
        ) : (
          <div className="kp-video-grid">
            {recentVideos.map((video) => {
              const thumb = thumbnails[video.path];
              const pct = getProgressPct(video);
              const durationLabel = formatDurationCompact(video.duration);
              const relDate = formatRelativeDate(video.modified_epoch_secs, isRu);
              return (
                <button
                  key={video.path}
                  type="button"
                  className="kp-video-card"
                  onClick={() => onOpenFile(video.path)}
                >
                  <div className="kp-video-card__thumb">
                    {thumb ? (
                      <img
                        src={thumb}
                        alt={formatVideoTitle(video.name)}
                        className="kp-video-card__img"
                      />
                    ) : (
                      <div className="kp-video-card__placeholder">
                        <Film size={24} strokeWidth={1.6} aria-hidden="true" />
                      </div>
                    )}
                    <span className="kp-video-card__play" aria-hidden="true">
                      <Play size={16} fill="currentColor" strokeWidth={1.5} />
                    </span>
                    <span className="kp-video-card__badge-tl">{video.extension || "VID"}</span>
                    {durationLabel && (
                      <span className="kp-video-card__badge-br">{durationLabel}</span>
                    )}
                    {pct > 0 && (
                      <div className="kp-progress" aria-hidden="true">
                        <div className="kp-progress__fill" style={{ width: `${pct}%` }} />
                      </div>
                    )}
                  </div>
                  <div className="kp-video-card__meta">
                    <span className="kp-video-card__title" title={video.name}>
                      {formatVideoTitle(video.name)}
                    </span>
                    <span className="kp-video-card__sub">
                      <span>{formatBytes(video.size_bytes)}</span>
                      {relDate && (
                        <>
                          <span>·</span>
                          <span>{relDate}</span>
                        </>
                      )}
                    </span>
                  </div>
                </button>
              );
            })}
          </div>
        )}
      </section>
    </div>
  );
}
