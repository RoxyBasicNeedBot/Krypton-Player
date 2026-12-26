import { useCallback, useEffect, useMemo, useState } from "react";
import { invoke } from "@tauri-apps/api/core";
import { openUrl } from "@tauri-apps/plugin-opener";
import {
  AlertCircle,
  Check,
  ChevronDown,
  Copy,
  ExternalLink,
  Eye,
  EyeOff,
  Loader2,
  LogOut,
  Play,
  Plus,
  RefreshCw,
  Trash2,
  User,
  Video,
  X,
} from "lucide-react";
import { useTranslation } from "../../i18n/LanguageContext";
import {
  KryptonObsidianBadge,
  TelegramMonoIcon,
} from "../common/KryptonBrandIcons";
import {
  extractErrorMessage,
  formatBytes,
  formatDurationCompact,
  type TelegramChannelItem,
  type TelegramProfile,
  type TelegramStatus,
  type TelegramVideoItem,
} from "../../types/hub";
import {
  formatRelativeDate,
  parseMediaFilename,
  useLazyVisible,
  useRemoteImage,
} from "../../utils/hubMedia";

const BOT_URL = "https://t.me/kryptonplayerbot";
const TWENTY_MB = 20 * 1024 * 1024;

type CloudTab = "cloud" | "channels";
type CloudFilter =
  | "all"
  | "uhd"
  | "fhd"
  | "movies"
  | "series"
  | "large"
  | "recent";
type CloudSort = "newest" | "name" | "largest" | "duration";

interface TelegramCloudViewProps {
  searchQuery: string;
  onOpenFile: (path?: string) => void;
}

function parseDateEpoch(raw?: string | null): number {
  if (!raw) return 0;
  const trimmed = raw.trim();
  if (/^\d+$/.test(trimmed)) {
    const n = Number(trimmed);
    return n > 1e12 ? n : n * 1000;
  }
  const ms = Date.parse(trimmed);
  return Number.isFinite(ms) ? ms : 0;
}

interface TgCardProps {
  video: TelegramVideoItem;
  allowDelete: boolean;
  isPlaying: boolean;
  isConfirming: boolean;
  isRu: boolean;
  onPlay: (v: TelegramVideoItem) => void;
  onAskDelete: (dbId: string | null) => void;
  onConfirmDelete: (dbId: string) => void;
}

function TelegramVideoCard({
  video,
  allowDelete,
  isPlaying,
  isConfirming,
  isRu,
  onPlay,
  onAskDelete,
  onConfirmDelete,
}: TgCardProps) {
  const { ref, visible } = useLazyVisible<HTMLElement>("280px");
  const { src: thumb } = useRemoteImage(
    visible ? video.thumbnail_id : null,
    "telegram",
  );
  const meta = useMemo(() => parseMediaFilename(video.name), [video.name]);
  const durationLabel = formatDurationCompact(video.duration);
  const relDate = formatRelativeDate(video.date_added, isRu);
  const isLarge = video.size_bytes > TWENTY_MB;

  return (
    <article
      ref={ref}
      className={`kp-media-card ${isConfirming ? "kp-media-card--menu-open" : ""}`}
      style={{ position: "relative" }}
    >
      <div className="kp-media-card__thumb">
        <button
          type="button"
          onClick={() => onPlay(video)}
          aria-label={meta.title}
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
          {thumb ? (
            <img
              src={thumb}
              alt={meta.title}
              decoding="async"
              className="kp-media-card__img"
            />
          ) : (
            <div className="kp-media-card__placeholder">
              <Video size={26} strokeWidth={1.5} aria-hidden="true" />
            </div>
          )}
          <span className="kp-media-card__play" aria-hidden="true">
            {isPlaying ? (
              <Loader2 size={16} className="kp-spin" />
            ) : (
              <Play size={16} fill="currentColor" strokeWidth={1.5} />
            )}
          </span>
        </button>

        {meta.badges.length > 0 && (
          <div className="kp-media-card__badges" style={{ pointerEvents: "none" }}>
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

        {allowDelete && video.db_id && (
          <div
            className="kp-popover-anchor"
            style={{ position: "absolute", top: 8, right: 8, zIndex: 3 }}
          >
            {isConfirming ? (
              <div
                style={{
                  display: "inline-flex",
                  alignItems: "center",
                  gap: 4,
                  padding: "3px 4px 3px 8px",
                  borderRadius: "var(--kp-r-pill)",
                  background: "rgba(22, 21, 26, 0.96)",
                  border: "1px solid rgba(248, 113, 113, 0.42)",
                  fontSize: 11,
                }}
              >
                <span style={{ color: "var(--kp-text-1)" }}>
                  {isRu ? "Удалить?" : "Delete?"}
                </span>
                <button
                  type="button"
                  className="kp-btn kp-btn--ghost kp-btn--sm"
                  style={{ height: 22, padding: "0 7px", fontSize: 11 }}
                  onClick={() => onAskDelete(null)}
                >
                  {isRu ? "Нет" : "Cancel"}
                </button>
                <button
                  type="button"
                  className="kp-btn kp-btn--danger kp-btn--sm"
                  style={{ height: 22, padding: "0 8px", fontSize: 11 }}
                  onClick={() => onConfirmDelete(video.db_id!)}
                >
                  {isRu ? "Да" : "Delete"}
                </button>
              </div>
            ) : (
              <button
                type="button"
                className="kp-icon-btn"
                style={{
                  width: 28,
                  height: 28,
                  background: "rgba(15, 14, 18, 0.84)",
                  borderColor: "rgba(255, 255, 255, 0.14)",
                }}
                aria-label={isRu ? "Удалить видео" : "Delete video"}
                onClick={() => onAskDelete(video.db_id ?? null)}
              >
                <Trash2 size={13} strokeWidth={1.9} aria-hidden="true" />
              </button>
            )}
          </div>
        )}

        {durationLabel && (
          <span
            className="kp-media-card__duration"
            style={{ pointerEvents: "none" }}
          >
            {durationLabel}
          </span>
        )}
      </div>

      <button
        type="button"
        onClick={() => onPlay(video)}
        style={{
          padding: 0,
          border: "none",
          background: "transparent",
          textAlign: "left",
          cursor: "pointer",
          color: "inherit",
        }}
      >
        <div className="kp-media-card__meta">
          <span className="kp-media-card__title" title={video.name}>
            {meta.title}
          </span>
          <span className="kp-media-card__sub">
            {meta.year && <span>{meta.year}</span>}
            {meta.episodeLabel && <span>{meta.episodeLabel}</span>}
            <span>{formatBytes(video.size_bytes)}</span>
            {relDate && <span>· {relDate}</span>}
            {isLarge && (
              <span
                title={
                  isRu
                    ? "Прямой поток MTProto 2.0 (>20 МБ)"
                    : "Direct MTProto 2.0 streaming (>20 MB)"
                }
                style={{ color: "var(--kp-status-watch)" }}
              >
                · MTProto
              </span>
            )}
          </span>
        </div>
      </button>
    </article>
  );
}

interface FeaturedHeroProps {
  video: TelegramVideoItem;
  isPlaying: boolean;
  isConfirming: boolean;
  isRu: boolean;
  onPlay: (v: TelegramVideoItem) => void;
  onAskDelete: (dbId: string | null) => void;
  onConfirmDelete: (dbId: string) => void;
}

function TelegramFeaturedHero({
  video,
  isPlaying,
  isConfirming,
  isRu,
  onPlay,
  onAskDelete,
  onConfirmDelete,
}: FeaturedHeroProps) {
  const { src: thumb } = useRemoteImage(video.thumbnail_id, "telegram");
  const meta = useMemo(() => parseMediaFilename(video.name), [video.name]);
  const isLarge = video.size_bytes > TWENTY_MB;
  const duration = formatDurationCompact(video.duration);
  const relDate = formatRelativeDate(video.date_added, isRu);

  return (
    <section className="kp-tg-hero">
      {thumb && (
        <img
          src={thumb}
          alt=""
          aria-hidden="true"
          className="kp-tg-hero__bg"
          style={{
            transform: "scale(1.12)",
            filter: "blur(22px) brightness(0.45)",
          }}
        />
      )}
      <div className="kp-tg-hero__scrim" aria-hidden="true" />

      <div className="kp-tg-hero__content" style={{ flex: "1 1 auto" }}>
        <div
          style={{
            display: "flex",
            alignItems: "center",
            gap: 6,
            flexWrap: "wrap",
          }}
        >
          <span className="kp-badge">
            {isRu ? "ПОСЛЕДНЕЕ В ОБЛАКЕ" : "LATEST IN CLOUD"}
          </span>
          {meta.badges.map((badge) => (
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
          {isLarge && (
            <span
              className="kp-badge"
              style={{
                color: "var(--kp-status-watch)",
                borderColor: "rgba(47, 209, 147, 0.36)",
                background: "rgba(47, 209, 147, 0.12)",
              }}
            >
              MTProto
            </span>
          )}
        </div>
        <h2
          style={{
            margin: "4px 0 0",
            fontSize: "clamp(20px, 2.2vw, 26px)",
            fontWeight: 700,
            letterSpacing: "-0.02em",
            color: "var(--kp-text-1)",
            overflow: "hidden",
            textOverflow: "ellipsis",
            whiteSpace: "nowrap",
          }}
          title={video.name}
        >
          {meta.title}
        </h2>
        <div
          style={{
            display: "flex",
            alignItems: "center",
            gap: 8,
            fontSize: 12.5,
            color: "var(--kp-text-2)",
          }}
        >
          <span>{formatBytes(video.size_bytes)}</span>
          {duration && <span>· {duration}</span>}
          {relDate && <span>· {relDate}</span>}
        </div>
        <div
          style={{
            display: "flex",
            alignItems: "center",
            gap: 8,
            marginTop: 8,
          }}
        >
          <button
            type="button"
            className="kp-btn kp-btn--primary kp-btn--sm"
            disabled={isPlaying}
            onClick={() => onPlay(video)}
          >
            {isPlaying ? (
              <Loader2 size={13} className="kp-spin" aria-hidden="true" />
            ) : (
              <Play size={13} fill="currentColor" aria-hidden="true" />
            )}
            <span>{isRu ? "Смотреть" : "Stream Now"}</span>
          </button>
          {video.db_id && (
            isConfirming ? (
              <div style={{ display: "inline-flex", gap: 6 }}>
                <button
                  type="button"
                  className="kp-btn kp-btn--danger kp-btn--sm"
                  onClick={() => onConfirmDelete(video.db_id!)}
                >
                  <Check size={12} aria-hidden="true" />
                  <span>{isRu ? "Удалить" : "Confirm Delete"}</span>
                </button>
                <button
                  type="button"
                  className="kp-btn kp-btn--ghost kp-btn--sm"
                  onClick={() => onAskDelete(null)}
                >
                  {isRu ? "Отмена" : "Cancel"}
                </button>
              </div>
            ) : (
              <button
                type="button"
                className="kp-icon-btn kp-icon-btn--bordered"
                aria-label={isRu ? "Удалить видео" : "Delete video"}
                onClick={() => onAskDelete(video.db_id ?? null)}
              >
                <Trash2 size={14} strokeWidth={1.8} aria-hidden="true" />
              </button>
            )
          )}
        </div>
      </div>

      {thumb && (
        <div
          className="kp-tg-hero__preview"
          style={{
            position: "relative",
            zIndex: 1,
            width: 244,
            aspectRatio: "16 / 9",
            borderRadius: "var(--kp-r-md)",
            overflow: "hidden",
            border: "1px solid var(--kp-border-hover)",
            boxShadow: "0 16px 40px rgba(0,0,0,0.55)",
            flexShrink: 0,
            cursor: "pointer",
          }}
          onClick={() => onPlay(video)}
        >
          <img
            src={thumb}
            alt={meta.title}
            decoding="async"
            style={{ width: "100%", height: "100%", objectFit: "cover" }}
          />
        </div>
      )}
    </section>
  );
}

export function TelegramCloudView({
  searchQuery,
  onOpenFile,
}: TelegramCloudViewProps) {
  const { locale } = useTranslation();
  const isRu = locale === "ru";

  const [status, setStatus] = useState<TelegramStatus | null>(null);
  const [statusLoading, setStatusLoading] = useState(true);

  // Unlinked state
  const [token, setToken] = useState("");
  const [showToken, setShowToken] = useState(false);
  const [linking, setLinking] = useState(false);
  const [linkError, setLinkError] = useState<string | null>(null);

  // Linked state
  const [tab, setTab] = useState<CloudTab>("cloud");
  const [filter, setFilter] = useState<CloudFilter>("all");
  const [sort, setSort] = useState<CloudSort>("newest");
  const [sortOpen, setSortOpen] = useState(false);
  const [profileMenuOpen, setProfileMenuOpen] = useState(false);

  const [videos, setVideos] = useState<TelegramVideoItem[]>([]);
  const [videosLoading, setVideosLoading] = useState(false);
  const [videosError, setVideosError] = useState<string | null>(null);

  const [channels, setChannels] = useState<TelegramChannelItem[]>([]);
  const [channelsLoading, setChannelsLoading] = useState(false);
  const [selectedChannelId, setSelectedChannelId] = useState<string | null>(null);
  const [channelVideos, setChannelVideos] = useState<TelegramVideoItem[]>([]);
  const [channelVideosLoading, setChannelVideosLoading] = useState(false);
  const [channelError, setChannelError] = useState<string | null>(null);

  const [showAddChannel, setShowAddChannel] = useState(false);
  const [newChannelUsername, setNewChannelUsername] = useState("");
  const [addingChannel, setAddingChannel] = useState(false);

  const [playingFileId, setPlayingFileId] = useState<string | null>(null);
  const [confirmDeleteId, setConfirmDeleteId] = useState<string | null>(null);
  const [confirmRemoveChannelId, setConfirmRemoveChannelId] = useState<string | null>(null);
  const [refreshingChannelId, setRefreshingChannelId] = useState<string | null>(null);

  const { src: profileAvatarUrl } = useRemoteImage(
    status?.linked ? status.profile?.profile_photo : null,
    "telegram",
  );

  useEffect(() => {
    if (!sortOpen && !profileMenuOpen && !confirmDeleteId && !confirmRemoveChannelId) return;
    const onPointerDown = (e: MouseEvent) => {
      const target = e.target as HTMLElement | null;
      if (target?.closest(".kp-popover-anchor")) return;
      setSortOpen(false);
      setProfileMenuOpen(false);
      setConfirmDeleteId(null);
    };
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        setSortOpen(false);
        setProfileMenuOpen(false);
        setConfirmDeleteId(null);
        setConfirmRemoveChannelId(null);
      }
    };
    window.addEventListener("mousedown", onPointerDown);
    window.addEventListener("keydown", onKeyDown);
    return () => {
      window.removeEventListener("mousedown", onPointerDown);
      window.removeEventListener("keydown", onKeyDown);
    };
  }, [confirmDeleteId, confirmRemoveChannelId, profileMenuOpen, sortOpen]);

  const loadStatus = useCallback(async () => {
    setStatusLoading(true);
    try {
      const result = await invoke<TelegramStatus>("telegram_get_status");
      setStatus(result);
    } catch {
      setStatus({ backend_configured: false, linked: false, profile: null });
    } finally {
      setStatusLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadStatus();
  }, [loadStatus]);

  const loadCloudVideos = useCallback(async () => {
    setVideosLoading(true);
    setVideosError(null);
    try {
      const result = await invoke<TelegramVideoItem[]>("telegram_list_videos");
      setVideos(Array.isArray(result) ? result : []);
    } catch (err) {
      setVideosError(
        extractErrorMessage(
          err,
          isRu
            ? "Не удалось загрузить видео из облака."
            : "Failed to load cloud videos.",
        ),
      );
    } finally {
      setVideosLoading(false);
    }
  }, [isRu]);

  const loadChannels = useCallback(async () => {
    setChannelsLoading(true);
    setChannelError(null);
    try {
      const result = await invoke<TelegramChannelItem[]>(
        "telegram_list_channels",
      );
      const list = Array.isArray(result) ? result : [];
      setChannels(list);
      setSelectedChannelId((prev) =>
        prev && list.some((c) => c.id === prev) ? prev : list[0]?.id ?? null,
      );
    } catch (err) {
      setChannelError(
        extractErrorMessage(
          err,
          isRu
            ? "Не удалось загрузить список каналов."
            : "Failed to load channels.",
        ),
      );
    } finally {
      setChannelsLoading(false);
    }
  }, [isRu]);

  const loadChannelVideos = useCallback(
    async (channelId: string, query: string) => {
      setChannelVideosLoading(true);
      setChannelError(null);
      try {
        const result = await invoke<TelegramVideoItem[]>(
          "telegram_list_channel_videos",
          {
            channelId,
            skip: 0,
            limit: 60,
            query: query.trim() || null,
          },
        );
        setChannelVideos(Array.isArray(result) ? result : []);
      } catch (err) {
        setChannelError(
          extractErrorMessage(
            err,
            isRu
              ? "Не удалось загрузить видео канала."
              : "Failed to load channel videos.",
          ),
        );
      } finally {
        setChannelVideosLoading(false);
      }
    },
    [isRu],
  );

  useEffect(() => {
    if (!status?.linked) return;
    void loadCloudVideos();
    void loadChannels();
  }, [loadChannels, loadCloudVideos, status?.linked]);

  useEffect(() => {
    if (!status?.linked || tab !== "channels" || !selectedChannelId) return;
    const timer = window.setTimeout(() => {
      void loadChannelVideos(selectedChannelId, searchQuery);
    }, 240);
    return () => window.clearTimeout(timer);
  }, [loadChannelVideos, searchQuery, selectedChannelId, status?.linked, tab]);

  const handlePasteToken = useCallback(async () => {
    try {
      const text = await navigator.clipboard.readText();
      if (text) {
        setToken(text.trim());
        setLinkError(null);
      }
    } catch {
      // Clipboard API may be unavailable; leave manual input active.
    }
  }, []);

  const handleLinkSubmit = useCallback(async () => {
    const raw = token.trim();
    if (!raw) {
      setLinkError(
        isRu ? "Введите код подключения." : "Enter your linking code.",
      );
      return;
    }
    setLinking(true);
    setLinkError(null);
    try {
      const profile = await invoke<TelegramProfile>("telegram_link_token", {
        rawToken: raw,
      });
      setStatus({ backend_configured: true, linked: true, profile });
      setToken("");
    } catch (err) {
      setLinkError(
        extractErrorMessage(
          err,
          isRu
            ? "Не удалось подключить аккаунт Telegram."
            : "Failed to link Telegram account.",
        ),
      );
    } finally {
      setLinking(false);
    }
  }, [isRu, token]);

  const handleDisconnect = useCallback(async () => {
    setProfileMenuOpen(false);
    try {
      await invoke("telegram_disconnect");
    } catch {
      // Clear local UI state regardless.
    }
    setVideos([]);
    setChannels([]);
    setChannelVideos([]);
    setSelectedChannelId(null);
    setStatus((prev) => ({
      backend_configured: prev?.backend_configured ?? false,
      linked: false,
      profile: null,
    }));
  }, []);

  const handlePlayVideo = useCallback(
    async (video: TelegramVideoItem) => {
      setPlayingFileId(video.file_id);
      setVideosError(null);
      setChannelError(null);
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
      } catch (err) {
        const msg = extractErrorMessage(
          err,
          isRu
            ? "Не удалось запустить поток видео."
            : "Failed to start video stream.",
        );
        if (tab === "cloud") setVideosError(msg);
        else setChannelError(msg);
      } finally {
        setPlayingFileId(null);
      }
    },
    [isRu, onOpenFile, tab],
  );

  const handleDeleteVideo = useCallback(
    async (dbId: string) => {
      try {
        await invoke("telegram_delete_video", { dbId });
        setVideos((prev) => prev.filter((v) => v.db_id !== dbId));
        setConfirmDeleteId(null);
      } catch (err) {
        setVideosError(
          extractErrorMessage(
            err,
            isRu ? "Не удалось удалить видео." : "Failed to delete video.",
          ),
        );
      }
    },
    [isRu],
  );

  const handleAddChannel = useCallback(async () => {
    const username = newChannelUsername.trim();
    if (!username) return;
    setAddingChannel(true);
    setChannelError(null);
    try {
      const added = await invoke<TelegramChannelItem>("telegram_add_channel", {
        username,
      });
      setChannels((prev) => [added, ...prev.filter((c) => c.id !== added.id)]);
      setSelectedChannelId(added.id);
      setNewChannelUsername("");
      setShowAddChannel(false);
    } catch (err) {
      setChannelError(
        extractErrorMessage(
          err,
          isRu ? "Не удалось добавить канал." : "Failed to add channel.",
        ),
      );
    } finally {
      setAddingChannel(false);
    }
  }, [isRu, newChannelUsername]);

  const handleRefreshChannel = useCallback(
    async (channelId: string) => {
      setRefreshingChannelId(channelId);
      setChannelError(null);
      try {
        await invoke("telegram_refresh_channel", { channelId });
        await loadChannelVideos(channelId, searchQuery);
      } catch (err) {
        setChannelError(
          extractErrorMessage(
            err,
            isRu ? "Не удалось обновить канал." : "Failed to refresh channel.",
          ),
        );
      } finally {
        setRefreshingChannelId(null);
      }
    },
    [isRu, loadChannelVideos, searchQuery],
  );

  const handleRemoveChannel = useCallback(
    async (channelId: string) => {
      try {
        await invoke("telegram_remove_channel", { channelId });
        setChannels((prev) => {
          const next = prev.filter((c) => c.id !== channelId);
          setSelectedChannelId((cur) =>
            cur === channelId ? next[0]?.id ?? null : cur,
          );
          return next;
        });
        setConfirmRemoveChannelId(null);
      } catch (err) {
        setChannelError(
          extractErrorMessage(
            err,
            isRu ? "Не удалось удалить канал." : "Failed to remove channel.",
          ),
        );
      }
    },
    [isRu],
  );

  const applyFilterAndSort = useCallback(
    (source: TelegramVideoItem[], applyQuery: boolean) => {
      const q = searchQuery.trim().toLowerCase();
      const nowMs = Date.now();
      let list = source.filter((video) => {
        if (applyQuery && q && !video.name.toLowerCase().includes(q)) {
          return false;
        }
        if (filter === "all") return true;
        const meta = parseMediaFilename(video.name);
        if (filter === "uhd") return meta.resolution === "4K";
        if (filter === "fhd") return meta.resolution === "1080p";
        if (filter === "movies") return meta.categoryHint === "movie";
        if (filter === "series") {
          return meta.categoryHint === "series" || meta.categoryHint === "anime";
        }
        if (filter === "large") return video.size_bytes > TWENTY_MB;
        if (filter === "recent") {
          const ms = parseDateEpoch(video.date_added);
          return ms > 0 && nowMs - ms <= 7 * 86400 * 1000;
        }
        return true;
      });
      list = [...list];
      switch (sort) {
        case "name":
          list.sort((a, b) =>
            parseMediaFilename(a.name).title.localeCompare(
              parseMediaFilename(b.name).title,
              isRu ? "ru" : "en",
            ),
          );
          break;
        case "largest":
          list.sort((a, b) => b.size_bytes - a.size_bytes);
          break;
        case "duration":
          list.sort((a, b) => b.duration - a.duration);
          break;
        case "newest":
        default:
          list.sort(
            (a, b) => parseDateEpoch(b.date_added) - parseDateEpoch(a.date_added),
          );
          break;
      }
      return list;
    },
    [filter, isRu, searchQuery, sort],
  );

  const featuredCloudVideo = useMemo(() => {
    if (videos.length === 0) return null;
    const uhd = videos.find(
      (v) => parseMediaFilename(v.name).resolution === "4K",
    );
    return uhd ?? videos[0];
  }, [videos]);

  const visibleCloudVideos = useMemo(
    () => applyFilterAndSort(videos, true),
    [applyFilterAndSort, videos],
  );
  const visibleChannelVideos = useMemo(
    () => applyFilterAndSort(channelVideos, false),
    [applyFilterAndSort, channelVideos],
  );

  const showFeatured =
    tab === "cloud" &&
    filter === "all" &&
    !searchQuery.trim() &&
    featuredCloudVideo !== null;

  const gridCloudVideos = showFeatured
    ? visibleCloudVideos.filter(
        (v) => v.file_id !== featuredCloudVideo.file_id,
      )
    : visibleCloudVideos;

  if (statusLoading) {
    return (
      <div className="kp-view">
        <div className="kp-empty">
          <Loader2 size={22} className="kp-spin" aria-hidden="true" />
          <p className="kp-empty__desc">
            {isRu ? "Проверка подключения..." : "Checking Telegram session..."}
          </p>
        </div>
      </div>
    );
  }

  /* ── Unlinked State: Unified Calm Device-Token Connect Card ── */
  if (!status?.linked) {
    return (
      <div className="kp-view">
        <section className="kp-tg-unlinked">
          <div
            style={{
              display: "flex",
              alignItems: "center",
              justifyContent: "center",
              gap: 14,
            }}
            aria-hidden="true"
          >
            <KryptonObsidianBadge size={48} />
            <div style={{ display: "inline-flex", gap: 5, opacity: 0.55 }}>
              <span
                style={{
                  width: 4,
                  height: 4,
                  borderRadius: "50%",
                  background: "var(--kp-text-2)",
                }}
              />
              <span
                style={{
                  width: 6,
                  height: 6,
                  borderRadius: "50%",
                  background: "var(--kp-text-1)",
                  marginTop: -1,
                }}
              />
              <span
                style={{
                  width: 4,
                  height: 4,
                  borderRadius: "50%",
                  background: "var(--kp-text-2)",
                }}
              />
            </div>
            <div
              style={{
                width: 48,
                height: 48,
                borderRadius: 14,
                background: "var(--kp-surface-2)",
                border: "1px solid var(--kp-border)",
                display: "flex",
                alignItems: "center",
                justifyContent: "center",
                color: "var(--kp-text-1)",
              }}
            >
              <TelegramMonoIcon size={28} />
            </div>
          </div>

          <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
            <h1 className="kp-page-title" style={{ fontSize: 22 }}>
              {isRu ? "Подключить Telegram Cloud" : "Connect Telegram Cloud"}
            </h1>
            <p className="kp-empty__desc">
              {isRu
                ? "Смотрите сохранённые видео и каналы прямо в libmpv."
                : "Stream saved videos and channels straight into libmpv."}
            </p>
          </div>

          {!status?.backend_configured ? (
            <div
              style={{
                width: "100%",
                padding: "12px 14px",
                borderRadius: "var(--kp-r-md)",
                border: "1px solid var(--kp-border)",
                background: "var(--kp-canvas)",
                display: "flex",
                alignItems: "flex-start",
                gap: 10,
                textAlign: "left",
                fontSize: 12.5,
                color: "var(--kp-text-2)",
              }}
            >
              <AlertCircle
                size={16}
                style={{ flexShrink: 0, marginTop: 1 }}
                aria-hidden="true"
              />
              <span>
                {isRu
                  ? "Сервер Telegram Cloud не настроен в этой сборке (отсутствует ARCH_API_URL). Локальные видео и Обзор доступны без подключения."
                  : "Telegram Cloud backend is not configured in this build (ARCH_API_URL is unset). Local Videos and Explore remain available."}
              </span>
            </div>
          ) : (
            <>
              <div
                style={{
                  width: "100%",
                  display: "flex",
                  flexDirection: "column",
                  gap: 10,
                  textAlign: "left",
                  fontSize: 12.5,
                  color: "var(--kp-text-2)",
                }}
              >
                {[
                  isRu
                    ? "Откройте @kryptonplayerbot и перешлите ему видео."
                    : "Open @kryptonplayerbot and forward your videos.",
                  isRu
                    ? "Отправьте /token, чтобы получить одноразовый код."
                    : "Send /token to receive your linking code.",
                  isRu
                    ? "Вставьте код ниже и подключите устройство."
                    : "Paste the code below to pair this device.",
                ].map((step, i) => (
                  <div
                    key={i}
                    style={{
                      display: "flex",
                      alignItems: "center",
                      gap: 10,
                    }}
                  >
                    <span
                      style={{
                        width: 20,
                        height: 20,
                        borderRadius: "50%",
                        background: "rgba(255,255,255,0.08)",
                        border: "1px solid var(--kp-border)",
                        color: "var(--kp-text-1)",
                        fontSize: 11,
                        fontWeight: 600,
                        display: "inline-flex",
                        alignItems: "center",
                        justifyContent: "center",
                        flexShrink: 0,
                      }}
                    >
                      {i + 1}
                    </span>
                    <span>{step}</span>
                  </div>
                ))}
                <button
                  type="button"
                  className="kp-btn kp-btn--ghost kp-btn--sm"
                  style={{ alignSelf: "flex-start", marginLeft: 24, padding: "0 10px" }}
                  onClick={() => void openUrl(BOT_URL)}
                >
                  <ExternalLink size={12} strokeWidth={2} aria-hidden="true" />
                  <span>@kryptonplayerbot</span>
                </button>
              </div>

              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  void handleLinkSubmit();
                }}
                style={{
                  width: "100%",
                  display: "flex",
                  flexDirection: "column",
                  gap: 10,
                }}
              >
                <div style={{ position: "relative", width: "100%" }}>
                  <input
                    type={showToken ? "text" : "password"}
                    className="kp-tg-token-input"
                    style={{
                      paddingRight: 112,
                      fontFamily: "var(--font-mono, Consolas, monospace)",
                    }}
                    value={token}
                    onChange={(e) => {
                      setToken(e.target.value);
                      setLinkError(null);
                    }}
                    placeholder="ARCH-XXXX"
                    autoComplete="off"
                    spellCheck={false}
                  />
                  <div
                    style={{
                      position: "absolute",
                      right: 6,
                      top: "50%",
                      transform: "translateY(-50%)",
                      display: "inline-flex",
                      alignItems: "center",
                      gap: 4,
                    }}
                  >
                    <button
                      type="button"
                      className="kp-icon-btn"
                      style={{ width: 28, height: 28 }}
                      aria-label={showToken ? "Hide code" : "Show code"}
                      onClick={() => setShowToken((v) => !v)}
                    >
                      {showToken ? (
                        <EyeOff size={14} strokeWidth={2} aria-hidden="true" />
                      ) : (
                        <Eye size={14} strokeWidth={2} aria-hidden="true" />
                      )}
                    </button>
                    <button
                      type="button"
                      className="kp-pill"
                      style={{ height: 26, padding: "0 10px", fontSize: 11 }}
                      onClick={() => void handlePasteToken()}
                    >
                      <Copy size={11} strokeWidth={2} aria-hidden="true" />
                      <span>{isRu ? "Вст." : "Paste"}</span>
                    </button>
                  </div>
                </div>

                {linkError && (
                  <div
                    role="alert"
                    style={{
                      display: "flex",
                      alignItems: "center",
                      gap: 8,
                      padding: "9px 12px",
                      borderRadius: "var(--kp-r-md)",
                      background: "rgba(248, 113, 113, 0.1)",
                      border: "1px solid rgba(248, 113, 113, 0.32)",
                      color: "var(--kp-danger)",
                      fontSize: 12,
                      textAlign: "left",
                    }}
                  >
                    <AlertCircle size={14} style={{ flexShrink: 0 }} aria-hidden="true" />
                    <span>{linkError}</span>
                  </div>
                )}

                <button
                  type="submit"
                  className="kp-btn kp-btn--primary kp-tg-token-btn"
                  disabled={linking}
                >
                  {linking ? (
                    <Loader2 size={14} className="kp-spin" aria-hidden="true" />
                  ) : (
                    <TelegramMonoIcon size={14} />
                  )}
                  <span>
                    {linking
                      ? isRu
                        ? "Подключение..."
                        : "Connecting..."
                      : isRu
                        ? "Подключить по токену"
                        : "Connect with Token"}
                  </span>
                </button>
              </form>

              <p
                style={{
                  margin: 0,
                  fontSize: 11.5,
                  color: "var(--kp-text-3)",
                }}
              >
                {isRu
                  ? "Вход только по токену · Без номера телефона и пароля"
                  : "Token-only pairing · No phone number or password required."}
              </p>
            </>
          )}
        </section>
      </div>
    );
  }

  /* ── Linked State ── */
  const profileName =
    status.profile?.first_name ||
    (status.profile?.username ? `@${status.profile.username}` : "Telegram");
  const selectedChannel =
    channels.find((c) => c.id === selectedChannelId) ?? null;

  const filterPills: ReadonlyArray<{ id: CloudFilter; label: string }> = [
    { id: "all", label: isRu ? "Все" : "All" },
    { id: "uhd", label: "4K" },
    { id: "fhd", label: "1080p" },
    { id: "movies", label: isRu ? "Фильмы" : "Movies" },
    { id: "series", label: isRu ? "Сериалы" : "Series" },
    { id: "large", label: "> 20 MB" },
    { id: "recent", label: isRu ? "Недавние" : "Recent" },
  ];

  const sortLabels: Record<CloudSort, string> = {
    newest: isRu ? "Сначала новые" : "Newest",
    name: isRu ? "Имя А–Я" : "Name A–Z",
    largest: isRu ? "Размер" : "Largest",
    duration: isRu ? "Длительность" : "Duration",
  };

  return (
    <div className="kp-view">
      {/* Compact Single-Row Cloud Header */}
      <div className="kp-section-head">
        <div className="kp-tg-tabs" role="tablist">
          <button
            type="button"
            role="tab"
            aria-selected={tab === "cloud"}
            className={`kp-tg-tab ${tab === "cloud" ? "kp-tg-tab--active" : ""}`}
            onClick={() => setTab("cloud")}
          >
            {isRu ? "Моё облако" : "My Cloud"}{" "}
            <span className="kp-count" style={{ marginLeft: 4 }}>
              {videos.length}
            </span>
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={tab === "channels"}
            className={`kp-tg-tab ${tab === "channels" ? "kp-tg-tab--active" : ""}`}
            onClick={() => setTab("channels")}
          >
            {isRu ? "Каналы" : "Channels"}{" "}
            <span className="kp-count" style={{ marginLeft: 4 }}>
              {channels.length}
            </span>
          </button>
        </div>

        <div className="kp-toolbar">
          {tab === "channels" && (
            <button
              type="button"
              className="kp-btn kp-btn--secondary kp-btn--sm"
              onClick={() => setShowAddChannel((v) => !v)}
            >
              <Plus size={13} strokeWidth={2.2} aria-hidden="true" />
              <span>{isRu ? "Добавить канал" : "Add Channel"}</span>
            </button>
          )}

          <div className="kp-popover-anchor">
            <button
              type="button"
              className="kp-pill"
              style={{ paddingLeft: 6, height: 34 }}
              aria-expanded={profileMenuOpen}
              onClick={() => setProfileMenuOpen((v) => !v)}
            >
              <span
                className="kp-tg-avatar"
                style={{ width: 22, height: 22, border: "none" }}
              >
                {profileAvatarUrl ? (
                  <img src={profileAvatarUrl} alt="" />
                ) : (
                  <User size={12} strokeWidth={2} aria-hidden="true" />
                )}
              </span>
              <span style={{ color: "var(--kp-text-1)" }}>{profileName}</span>
              <ChevronDown size={12} strokeWidth={2} aria-hidden="true" />
            </button>
            {profileMenuOpen && (
              <div className="kp-popover" role="menu">
                <button
                  type="button"
                  role="menuitem"
                  className="kp-popover__item"
                  onClick={() => {
                    setProfileMenuOpen(false);
                    if (tab === "cloud") void loadCloudVideos();
                    else void loadChannels();
                  }}
                >
                  <span>{isRu ? "Синхронизировать" : "Sync Now"}</span>
                  <RefreshCw size={12} aria-hidden="true" />
                </button>
                <button
                  type="button"
                  role="menuitem"
                  className="kp-popover__item"
                  onClick={() => {
                    setProfileMenuOpen(false);
                    void openUrl(BOT_URL);
                  }}
                >
                  <span>@kryptonplayerbot</span>
                  <ExternalLink size={12} aria-hidden="true" />
                </button>
                <button
                  type="button"
                  role="menuitem"
                  className="kp-popover__item kp-popover__item--danger"
                  onClick={() => void handleDisconnect()}
                >
                  <span>{isRu ? "Отключить" : "Disconnect"}</span>
                  <LogOut size={12} aria-hidden="true" />
                </button>
              </div>
            )}
          </div>
        </div>
      </div>

      {/* Add Channel Inline Bar */}
      {tab === "channels" && showAddChannel && (
        <form
          className="kp-inline-form"
          onSubmit={(e) => {
            e.preventDefault();
            void handleAddChannel();
          }}
        >
          <input
            type="text"
            className="kp-inline-input"
            value={newChannelUsername}
            onChange={(e) => setNewChannelUsername(e.target.value)}
            placeholder={isRu ? "@username канала" : "@channel_username"}
            autoComplete="off"
            spellCheck={false}
          />
          <button
            type="submit"
            className="kp-btn kp-btn--primary kp-btn--sm"
            style={{ height: 36 }}
            disabled={addingChannel}
          >
            {addingChannel && (
              <Loader2 size={12} className="kp-spin" aria-hidden="true" />
            )}
            <span>{isRu ? "Добавить" : "Add"}</span>
          </button>
          <button
            type="button"
            className="kp-btn kp-btn--ghost kp-btn--sm"
            style={{ height: 36 }}
            onClick={() => setShowAddChannel(false)}
          >
            {isRu ? "Отмена" : "Cancel"}
          </button>
        </form>
      )}

      {/* Channel Pills Strip */}
      {tab === "channels" && channels.length > 0 && (
        <div
          style={{
            display: "flex",
            alignItems: "center",
            justifyContent: "space-between",
            gap: 12,
            flexWrap: "wrap",
          }}
        >
          <div className="kp-pills-row" style={{ flex: "1 1 auto", minWidth: 0 }}>
            {channels.map((ch) => {
              const title = ch.title || ch.username || ch.id;
              const initial = title.trim().charAt(0).toUpperCase() || "#";
              const active = selectedChannelId === ch.id;
              return (
                <button
                  key={ch.id}
                  type="button"
                  className={`kp-channel-chip ${active ? "kp-channel-chip--active" : ""}`}
                  style={{ paddingLeft: 5 }}
                  onClick={() => setSelectedChannelId(ch.id)}
                >
                  <span
                    style={{
                      width: 22,
                      height: 22,
                      borderRadius: "50%",
                      background: active
                        ? "rgba(229, 57, 69, 0.28)"
                        : "rgba(255,255,255,0.1)",
                      display: "inline-flex",
                      alignItems: "center",
                      justifyContent: "center",
                      fontSize: 10.5,
                      fontWeight: 700,
                      flexShrink: 0,
                    }}
                  >
                    {initial}
                  </span>
                  <span>{title}</span>
                  <span style={{ opacity: 0.65 }}>{ch.video_count}</span>
                </button>
              );
            })}
          </div>

          {selectedChannel && (
            <div style={{ display: "inline-flex", alignItems: "center", gap: 6 }}>
              {selectedChannel.username && (
                <span className="kp-count">@{selectedChannel.username}</span>
              )}
              <button
                type="button"
                className="kp-btn kp-btn--secondary kp-btn--sm"
                disabled={refreshingChannelId === selectedChannel.id}
                onClick={() => void handleRefreshChannel(selectedChannel.id)}
              >
                <RefreshCw
                  size={12}
                  className={
                    refreshingChannelId === selectedChannel.id
                      ? "kp-spin"
                      : undefined
                  }
                  aria-hidden="true"
                />
                <span>{isRu ? "Синхр." : "Sync"}</span>
              </button>
              {confirmRemoveChannelId === selectedChannel.id ? (
                <>
                  <button
                    type="button"
                    className="kp-btn kp-btn--danger kp-btn--sm"
                    onClick={() => void handleRemoveChannel(selectedChannel.id)}
                  >
                    <Check size={12} aria-hidden="true" />
                    <span>{isRu ? "Удалить" : "Remove"}</span>
                  </button>
                  <button
                    type="button"
                    className="kp-icon-btn"
                    style={{ width: 28, height: 28 }}
                    aria-label={isRu ? "Отмена" : "Cancel"}
                    onClick={() => setConfirmRemoveChannelId(null)}
                  >
                    <X size={13} aria-hidden="true" />
                  </button>
                </>
              ) : (
                <button
                  type="button"
                  className="kp-btn kp-btn--ghost kp-btn--sm"
                  onClick={() => setConfirmRemoveChannelId(selectedChannel.id)}
                >
                  <Trash2 size={12} aria-hidden="true" />
                  <span>{isRu ? "Убрать" : "Remove"}</span>
                </button>
              )}
            </div>
          )}
        </div>
      )}

      {/* Featured Latest / 4K Hero Strip (My Cloud only) */}
      {showFeatured && featuredCloudVideo && (
        <TelegramFeaturedHero
          video={featuredCloudVideo}
          isPlaying={playingFileId === featuredCloudVideo.file_id}
          isConfirming={
            Boolean(featuredCloudVideo.db_id) &&
            confirmDeleteId === featuredCloudVideo.db_id
          }
          isRu={isRu}
          onPlay={(v) => void handlePlayVideo(v)}
          onAskDelete={setConfirmDeleteId}
          onConfirmDelete={(id) => void handleDeleteVideo(id)}
        />
      )}

      {/* Error banner */}
      {(tab === "cloud" ? videosError : channelError) && (
        <div
          role="alert"
          style={{
            display: "flex",
            alignItems: "center",
            gap: 8,
            padding: "10px 14px",
            borderRadius: "var(--kp-r-md)",
            background: "rgba(248, 113, 113, 0.1)",
            border: "1px solid rgba(248, 113, 113, 0.32)",
            color: "var(--kp-danger)",
            fontSize: 12.5,
          }}
        >
          <AlertCircle size={15} style={{ flexShrink: 0 }} aria-hidden="true" />
          <span>{tab === "cloud" ? videosError : channelError}</span>
        </div>
      )}

      {/* Filter Pills + Sort Popover */}
      <div
        style={{
          display: "flex",
          alignItems: "center",
          justifyContent: "space-between",
          gap: 12,
        }}
      >
        <div className="kp-pills-row" style={{ flex: "1 1 auto", minWidth: 0 }}>
          {filterPills.map((pill) => (
            <button
              key={pill.id}
              type="button"
              className={`kp-pill ${filter === pill.id ? "kp-pill--active" : ""}`}
              onClick={() => setFilter(pill.id)}
            >
              {pill.label}
            </button>
          ))}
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
              {(Object.keys(sortLabels) as CloudSort[]).map((mode) => (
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

      {/* Grids */}
      {tab === "cloud" ? (
        videosLoading ? (
          <div className="kp-media-grid">
            {Array.from({ length: 8 }).map((_, idx) => (
              <div key={idx} className="kp-media-card">
                <div className="kp-media-card__thumb kp-skeleton" />
                <div
                  className="kp-skeleton"
                  style={{ height: 12, width: "74%", borderRadius: 6 }}
                />
              </div>
            ))}
          </div>
        ) : visibleCloudVideos.length === 0 ? (
          <div className="kp-empty">
            <div className="kp-empty__icon">
              <TelegramMonoIcon size={22} />
            </div>
            <h3 className="kp-empty__title">
              {searchQuery.trim() || filter !== "all"
                ? isRu
                  ? "Ничего не найдено"
                  : "No matching cloud videos"
                : isRu
                  ? "В облаке пока нет видео"
                  : "No videos in your cloud yet"}
            </h3>
            <p className="kp-empty__desc">
              {searchQuery.trim() || filter !== "all"
                ? isRu
                  ? "Попробуйте сбросить фильтр."
                  : "Try clearing the active filter or search."
                : isRu
                  ? "Перешлите любое видео боту @kryptonplayerbot и нажмите «Синхронизировать»."
                  : "Forward any video to @kryptonplayerbot and sync your cloud."}
            </p>
            {filter !== "all" ? (
              <button
                type="button"
                className="kp-btn kp-btn--secondary kp-btn--sm"
                onClick={() => setFilter("all")}
              >
                <span>{isRu ? "Сбросить фильтр" : "Reset Filter"}</span>
              </button>
            ) : (
              <button
                type="button"
                className="kp-btn kp-btn--secondary kp-btn--sm"
                onClick={() => void openUrl(BOT_URL)}
              >
                <ExternalLink size={13} aria-hidden="true" />
                <span>@kryptonplayerbot</span>
              </button>
            )}
          </div>
        ) : (
          <div className="kp-media-grid">
            {gridCloudVideos.map((v) => (
              <TelegramVideoCard
                key={`${v.file_id}-${v.db_id ?? "c"}`}
                video={v}
                allowDelete
                isPlaying={playingFileId === v.file_id}
                isConfirming={Boolean(v.db_id) && confirmDeleteId === v.db_id}
                isRu={isRu}
                onPlay={(vid) => void handlePlayVideo(vid)}
                onAskDelete={setConfirmDeleteId}
                onConfirmDelete={(id) => void handleDeleteVideo(id)}
              />
            ))}
          </div>
        )
      ) : channelsLoading || channelVideosLoading ? (
        <div className="kp-media-grid">
          {Array.from({ length: 6 }).map((_, idx) => (
            <div key={idx} className="kp-media-card">
              <div className="kp-media-card__thumb kp-skeleton" />
              <div
                className="kp-skeleton"
                style={{ height: 12, width: "68%", borderRadius: 6 }}
              />
            </div>
          ))}
        </div>
      ) : channels.length === 0 ? (
        <div className="kp-empty">
          <div className="kp-empty__icon">
            <Plus size={22} strokeWidth={1.8} aria-hidden="true" />
          </div>
          <h3 className="kp-empty__title">
            {isRu ? "Нет подключённых каналов" : "No channels linked yet"}
          </h3>
          <p className="kp-empty__desc">
            {isRu
              ? "Добавьте Telegram-канал по @username для просмотра и потокового воспроизведения."
              : "Add a Telegram channel by @username to browse and stream its videos."}
          </p>
          <button
            type="button"
            className="kp-btn kp-btn--primary kp-btn--sm"
            onClick={() => setShowAddChannel(true)}
          >
            <Plus size={13} aria-hidden="true" />
            <span>{isRu ? "Добавить канал" : "Add Channel"}</span>
          </button>
        </div>
      ) : visibleChannelVideos.length === 0 ? (
        <div className="kp-empty">
          <div className="kp-empty__icon">
            <Video size={22} strokeWidth={1.8} aria-hidden="true" />
          </div>
          <h3 className="kp-empty__title">
            {isRu ? "Видео не найдены" : "No videos found"}
          </h3>
          <p className="kp-empty__desc">
            {isRu
              ? "Синхронизируйте канал или измените фильтр."
              : "Sync the channel or adjust your filter."}
          </p>
        </div>
      ) : (
        <div className="kp-media-grid">
          {visibleChannelVideos.map((v) => (
            <TelegramVideoCard
              key={`${v.file_id}-${v.channel_id ?? "ch"}`}
              video={v}
              allowDelete={false}
              isPlaying={playingFileId === v.file_id}
              isConfirming={false}
              isRu={isRu}
              onPlay={(vid) => void handlePlayVideo(vid)}
              onAskDelete={() => {}}
              onConfirmDelete={() => {}}
            />
          ))}
        </div>
      )}
    </div>
  );
}
