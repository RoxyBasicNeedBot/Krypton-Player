import {
  useCallback,
  useEffect,
  useMemo,
  useRef,
  useState,
  type FormEvent,
} from "react";
import { invoke } from "@tauri-apps/api/core";
import { openUrl } from "@tauri-apps/plugin-opener";
import {
  AlertCircle,
  Check,
  Copy,
  ExternalLink,
  Eye,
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
import { KryptonLogoMark, TelegramMonoIcon } from "../common/KryptonBrandIcons";
import {
  extractErrorMessage,
  formatBytes,
  formatDurationCompact,
  type TelegramChannelItem,
  type TelegramProfile,
  type TelegramStatus,
  type TelegramVideoItem,
} from "../../types/hub";

const BOT_URL = "https://t.me/kryptonplayerbot";

type CloudTab = "cloud" | "channels";

interface TelegramCloudViewProps {
  searchQuery: string;
  onOpenFile: (path?: string) => void;
}

export function TelegramCloudView({
  searchQuery,
  onOpenFile,
}: TelegramCloudViewProps) {
  const { locale } = useTranslation();
  const isRu = locale === "ru";

  const [status, setStatus] = useState<TelegramStatus | null>(null);
  const [statusLoading, setStatusLoading] = useState(true);

  // Unlinked pairing state
  const [token, setToken] = useState("");
  const [showToken, setShowToken] = useState(false);
  const [linking, setLinking] = useState(false);
  const [linkError, setLinkError] = useState<string | null>(null);

  // Linked state
  const [tab, setTab] = useState<CloudTab>("cloud");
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
  const [confirmRemoveChannelId, setConfirmRemoveChannelId] = useState<
    string | null
  >(null);
  const [refreshingChannelId, setRefreshingChannelId] = useState<string | null>(
    null,
  );
  const [profileAvatarUrl, setProfileAvatarUrl] = useState<string | null>(null);

  const thumbCacheRef = useRef<Map<string, string | null>>(new Map());
  const inflightThumbsRef = useRef<Set<string>>(new Set());
  const [thumbsVersion, setThumbsVersion] = useState(0);

  const ensureThumb = useCallback((idOrUrl?: string | null) => {
    if (!idOrUrl) return;
    if (idOrUrl.startsWith("data:")) {
      if (!thumbCacheRef.current.has(idOrUrl)) {
        thumbCacheRef.current.set(idOrUrl, idOrUrl);
        setThumbsVersion((v) => v + 1);
      }
      return;
    }
    if (
      thumbCacheRef.current.has(idOrUrl) ||
      inflightThumbsRef.current.has(idOrUrl)
    ) {
      return;
    }
    inflightThumbsRef.current.add(idOrUrl);
    invoke<string | null>("telegram_fetch_thumbnail", { idOrUrl })
      .then((dataUrl) => {
        thumbCacheRef.current.set(idOrUrl, dataUrl ?? null);
        setThumbsVersion((v) => v + 1);
      })
      .catch(() => {
        thumbCacheRef.current.set(idOrUrl, null);
      })
      .finally(() => {
        inflightThumbsRef.current.delete(idOrUrl);
      });
  }, []);

  void thumbsVersion;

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

  useEffect(() => {
    const raw = status?.profile?.profile_photo?.trim();
    if (!raw) {
      setProfileAvatarUrl(null);
      return;
    }
    if (raw.toLowerCase().startsWith("data:image/")) {
      setProfileAvatarUrl(raw);
      return;
    }
    let active = true;
    invoke<string | null>("telegram_fetch_thumbnail", { idOrUrl: raw })
      .then((res) => {
        if (active) setProfileAvatarUrl(res ?? null);
      })
      .catch(() => {
        if (active) setProfileAvatarUrl(null);
      });
    return () => {
      active = false;
    };
  }, [status?.profile?.profile_photo]);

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
    if (!status?.linked || tab !== "channels" || !selectedChannelId) {
      return;
    }
    const timer = window.setTimeout(() => {
      void loadChannelVideos(selectedChannelId, searchQuery);
    }, 240);
    return () => window.clearTimeout(timer);
  }, [loadChannelVideos, searchQuery, selectedChannelId, status?.linked, tab]);

  const activeVideos = tab === "cloud" ? videos : channelVideos;

  useEffect(() => {
    let queued = 0;
    for (const v of activeVideos) {
      if (queued >= 24) break;
      if (
        v.thumbnail_id &&
        !thumbCacheRef.current.has(v.thumbnail_id) &&
        !inflightThumbsRef.current.has(v.thumbnail_id)
      ) {
        ensureThumb(v.thumbnail_id);
        queued += 1;
      }
    }
  }, [activeVideos, ensureThumb]);

  const filteredCloudVideos = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    if (!q) return videos;
    return videos.filter((v) => v.name.toLowerCase().includes(q));
  }, [searchQuery, videos]);

  const handlePasteToken = useCallback(async () => {
    try {
      const text = await navigator.clipboard.readText();
      if (text) {
        setToken(text.trim());
        setLinkError(null);
      }
    } catch {
      // Clipboard API may be denied; leave manual input available.
    }
  }, []);

  const handleLinkSubmit = useCallback(
    async (e?: FormEvent) => {
      e?.preventDefault();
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
    },
    [isRu, token],
  );

  const handleDisconnect = useCallback(async () => {
    try {
      await invoke("telegram_disconnect");
    } catch {
      // Clear local UI state regardless.
    }
    thumbCacheRef.current.clear();
    setVideos([]);
    setChannels([]);
    setChannelVideos([]);
    setSelectedChannelId(null);
    setProfileAvatarUrl(null);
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

  const handleAddChannel = useCallback(
    async (e: FormEvent) => {
      e.preventDefault();
      const username = newChannelUsername.trim();
      if (!username) return;
      setAddingChannel(true);
      setChannelError(null);
      try {
        const added = await invoke<TelegramChannelItem>(
          "telegram_add_channel",
          { username },
        );
        setChannels((prev) => [
          added,
          ...prev.filter((c) => c.id !== added.id),
        ]);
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
    },
    [isRu, newChannelUsername],
  );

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

  if (!status?.linked) {
    return (
      <div className="kp-view">
        <section className="kp-tg-unlinked">
          <div className="kp-onb__pair-hero" aria-hidden="true">
            <div className="kp-onb__pair-node">
              <KryptonLogoMark size={30} emblemOnly />
            </div>
            <div className="kp-onb__pair-dots">
              <span className="kp-onb__pair-dot" />
              <span className="kp-onb__pair-dot kp-onb__pair-dot--mid" />
              <span className="kp-onb__pair-dot" />
            </div>
            <div className="kp-onb__pair-node">
              <TelegramMonoIcon size={26} />
            </div>
          </div>

          <div>
            <h1 className="kp-page-title" style={{ marginBottom: 6 }}>
              {isRu ? "Telegram Cloud" : "Telegram Cloud"}
            </h1>
            <p className="kp-empty__desc" style={{ margin: "0 auto" }}>
              {isRu
                ? "Смотрите видео из вашего Telegram-облака и подключённых каналов напрямую в libmpv через токен."
                : "Stream videos directly from your Telegram Cloud and linked channels into libmpv using a linking token."}
            </p>
          </div>

          {!status?.backend_configured ? (
            <div
              className="kp-onb__notice"
              style={{ width: "100%", textAlign: "left" }}
            >
              <AlertCircle size={16} aria-hidden="true" />
              <span>
                {isRu
                  ? "Сервер Telegram Cloud не настроен в этой сборке (отсутствует ARCH_API_URL). Вы можете использовать локальную медиатеку и Обзор."
                  : "Telegram backend is not configured in this build (ARCH_API_URL is unset). You can continue using Local Videos and Explore."}
              </span>
            </div>
          ) : (
            <>
              <div className="kp-onb__guide" style={{ width: "100%" }}>
                <div className="kp-onb__guide-row">
                  <span className="kp-onb__guide-num">1</span>
                  <span>
                    {isRu
                      ? "Откройте @kryptonplayerbot и перешлите ему видео."
                      : "Open @kryptonplayerbot and forward your videos."}
                  </span>
                </div>
                <div className="kp-onb__guide-row">
                  <span className="kp-onb__guide-num">2</span>
                  <span>
                    {isRu
                      ? "Отправьте команду /token, чтобы получить код."
                      : "Send /token to receive your linking code."}
                  </span>
                </div>
                <div className="kp-onb__guide-row">
                  <span className="kp-onb__guide-num">3</span>
                  <span>
                    {isRu
                      ? "Вставьте код ниже — пароль и номер телефона не нужны."
                      : "Paste the code below — no phone number or OTP required."}
                  </span>
                </div>
                <button
                  type="button"
                  className="kp-btn kp-btn--secondary kp-btn--sm"
                  style={{ alignSelf: "flex-start", marginTop: 4 }}
                  onClick={() => void openUrl(BOT_URL)}
                >
                  <ExternalLink size={13} strokeWidth={2} aria-hidden="true" />
                  <span>
                    {isRu
                      ? "Открыть @kryptonplayerbot"
                      : "Open @kryptonplayerbot"}
                  </span>
                </button>
              </div>

              <form
                onSubmit={(e) => void handleLinkSubmit(e)}
                style={{
                  width: "100%",
                  display: "flex",
                  flexDirection: "column",
                  gap: 10,
                }}
              >
                <div className="kp-onb__token-row">
                  <input
                    type={showToken ? "text" : "password"}
                    className="kp-inline-input"
                    value={token}
                    onChange={(e) => {
                      setToken(e.target.value);
                      setLinkError(null);
                    }}
                    placeholder={
                      isRu ? "Код (например, ARCH-XXXX)" : "Code (e.g. ARCH-XXXX)"
                    }
                    autoComplete="off"
                    spellCheck={false}
                  />
                  <button
                    type="button"
                    className="kp-btn kp-btn--secondary kp-btn--sm"
                    onClick={() => void handlePasteToken()}
                  >
                    <Copy size={13} strokeWidth={2} aria-hidden="true" />
                    <span>{isRu ? "Вставить" : "Paste"}</span>
                  </button>
                  <button
                    type="button"
                    className="kp-icon-btn kp-icon-btn--bordered"
                    aria-label={showToken ? "Hide code" : "Show code"}
                    onClick={() => setShowToken((v) => !v)}
                  >
                    <Eye size={14} strokeWidth={2} aria-hidden="true" />
                  </button>
                </div>

                {linkError && (
                  <div className="kp-onb__notice kp-onb__notice--error" role="alert">
                    <AlertCircle size={14} aria-hidden="true" />
                    <span>{linkError}</span>
                  </div>
                )}

                <button
                  type="submit"
                  className="kp-btn kp-btn--primary"
                  disabled={linking}
                  style={{ width: "100%" }}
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
                        ? "Подключить Telegram Cloud"
                        : "Connect Telegram Cloud"}
                  </span>
                </button>
              </form>
            </>
          )}
        </section>
      </div>
    );
  }

  const profileName =
    status.profile?.first_name ||
    (status.profile?.username ? `@${status.profile.username}` : "Telegram");
  const selectedChannel =
    channels.find((c) => c.id === selectedChannelId) ?? null;

  const renderVideoCard = (video: TelegramVideoItem, allowDelete: boolean) => {
    const thumb = video.thumbnail_id
      ? thumbCacheRef.current.get(video.thumbnail_id) ?? null
      : null;
    const isPlaying = playingFileId === video.file_id;
    const isConfirming = allowDelete && video.db_id && confirmDeleteId === video.db_id;

    return (
      <div
        key={`${video.file_id}-${video.db_id ?? "ch"}`}
        className="kp-video-card"
        role="button"
        tabIndex={0}
        onClick={() => void handlePlayVideo(video)}
        onKeyDown={(e) => {
          if (e.key === "Enter" || e.key === " ") {
            e.preventDefault();
            void handlePlayVideo(video);
          }
        }}
      >
        <div className="kp-video-card__thumb">
          {thumb ? (
            <img src={thumb} alt={video.name} className="kp-video-card__img" />
          ) : (
            <div className="kp-video-card__placeholder">
              <Video size={26} strokeWidth={1.5} aria-hidden="true" />
            </div>
          )}
          <div className="kp-video-card__play" aria-hidden="true">
            {isPlaying ? (
              <Loader2 size={16} className="kp-spin" />
            ) : (
              <Play size={16} fill="currentColor" strokeWidth={1.5} />
            )}
          </div>
          {video.duration > 0 && (
            <span className="kp-video-card__badge-br">
              {formatDurationCompact(video.duration)}
            </span>
          )}
        </div>
        <div className="kp-video-card__meta">
          <div className="kp-video-card__title" title={video.name}>
            {video.name}
          </div>
          <div className="kp-video-card__sub">
            <span>{formatBytes(video.size_bytes)}</span>
            {video.date_added && (
              <>
                <span>·</span>
                <span>{video.date_added.slice(0, 10)}</span>
              </>
            )}
          </div>
        </div>
        {allowDelete && video.db_id && (
          <div
            className="kp-video-card__actions-row"
            onClick={(e) => e.stopPropagation()}
            onKeyDown={(e) => e.stopPropagation()}
          >
            <button
              type="button"
              className="kp-btn kp-btn--secondary kp-btn--sm"
              disabled={isPlaying}
              onClick={() => void handlePlayVideo(video)}
            >
              {isPlaying ? (
                <Loader2 size={12} className="kp-spin" aria-hidden="true" />
              ) : (
                <Play size={12} fill="currentColor" aria-hidden="true" />
              )}
              <span>{isRu ? "Смотреть" : "Play"}</span>
            </button>
            {isConfirming ? (
              <div style={{ display: "inline-flex", gap: 4 }}>
                <button
                  type="button"
                  className="kp-btn kp-btn--danger kp-btn--sm"
                  onClick={() => void handleDeleteVideo(video.db_id!)}
                >
                  <Check size={12} aria-hidden="true" />
                  <span>{isRu ? "Удалить" : "Delete"}</span>
                </button>
                <button
                  type="button"
                  className="kp-icon-btn"
                  aria-label={isRu ? "Отмена" : "Cancel"}
                  onClick={() => setConfirmDeleteId(null)}
                >
                  <X size={13} aria-hidden="true" />
                </button>
              </div>
            ) : (
              <button
                type="button"
                className="kp-icon-btn"
                aria-label={isRu ? "Удалить видео" : "Delete video"}
                onClick={() => setConfirmDeleteId(video.db_id ?? null)}
              >
                <Trash2 size={14} strokeWidth={1.8} aria-hidden="true" />
              </button>
            )}
          </div>
        )}
      </div>
    );
  };

  return (
    <div className="kp-view">
      <section className="kp-tg-profile">
        <div className="kp-tg-profile__left">
          <div className="kp-tg-avatar">
            {profileAvatarUrl ? (
              <img src={profileAvatarUrl} alt={profileName} />
            ) : (
              <User size={22} strokeWidth={1.8} aria-hidden="true" />
            )}
          </div>
          <div>
            <div className="kp-tg-name">{profileName}</div>
            <div className="kp-tg-handle">
              {status.profile?.username
                ? `@${status.profile.username}`
                : `ID ${status.profile?.user_id ?? ""}`}
            </div>
          </div>
        </div>
        <div className="kp-toolbar">
          <button
            type="button"
            className="kp-btn kp-btn--secondary kp-btn--sm"
            onClick={() => {
              if (tab === "cloud") void loadCloudVideos();
              else void loadChannels();
            }}
          >
            <RefreshCw
              size={13}
              strokeWidth={2}
              className={
                videosLoading || channelsLoading || channelVideosLoading
                  ? "kp-spin"
                  : undefined
              }
              aria-hidden="true"
            />
            <span>{isRu ? "Обновить" : "Refresh"}</span>
          </button>
          <button
            type="button"
            className="kp-btn kp-btn--ghost kp-btn--sm"
            onClick={() => void handleDisconnect()}
          >
            <LogOut size={13} strokeWidth={2} aria-hidden="true" />
            <span>{isRu ? "Отключить" : "Disconnect"}</span>
          </button>
        </div>
      </section>

      <div className="kp-section-head">
        <div className="kp-segmented" role="tablist">
          <button
            type="button"
            role="tab"
            aria-selected={tab === "cloud"}
            className={`kp-segmented__btn ${tab === "cloud" ? "kp-segmented__btn--active" : ""}`}
            onClick={() => setTab("cloud")}
          >
            <span>{isRu ? "Моё облако" : "My Cloud"}</span>
            <span className="kp-count">{videos.length}</span>
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={tab === "channels"}
            className={`kp-segmented__btn ${tab === "channels" ? "kp-segmented__btn--active" : ""}`}
            onClick={() => setTab("channels")}
          >
            <span>{isRu ? "Каналы" : "Channels"}</span>
            <span className="kp-count">{channels.length}</span>
          </button>
        </div>

        {tab === "channels" && (
          <button
            type="button"
            className="kp-btn kp-btn--primary kp-btn--sm"
            onClick={() => setShowAddChannel((v) => !v)}
          >
            <Plus size={14} strokeWidth={2.2} aria-hidden="true" />
            <span>{isRu ? "Добавить канал" : "Add Channel"}</span>
          </button>
        )}
      </div>

      {tab === "cloud" ? (
        <>
          {videosError && (
            <div className="kp-onb__notice kp-onb__notice--error" role="alert">
              <AlertCircle size={14} aria-hidden="true" />
              <span>{videosError}</span>
            </div>
          )}
          {videosLoading ? (
            <div className="kp-video-grid">
              {Array.from({ length: 8 }).map((_, idx) => (
                <div key={idx} className="kp-video-card">
                  <div className="kp-video-card__thumb kp-skeleton" />
                  <div
                    className="kp-skeleton"
                    style={{ height: 12, width: "75%", borderRadius: 6 }}
                  />
                </div>
              ))}
            </div>
          ) : filteredCloudVideos.length === 0 ? (
            <div className="kp-empty">
              <div className="kp-empty__icon">
                <TelegramMonoIcon size={22} />
              </div>
              <h3 className="kp-empty__title">
                {searchQuery.trim()
                  ? isRu
                    ? "Ничего не найдено"
                    : "No matching cloud videos"
                  : isRu
                    ? "В облаке пока нет видео"
                    : "No videos in your cloud yet"}
              </h3>
              <p className="kp-empty__desc">
                {isRu
                  ? "Перешлите любое видео боту @kryptonplayerbot и нажмите «Обновить»."
                  : "Forward any video to @kryptonplayerbot and hit Refresh."}
              </p>
              <button
                type="button"
                className="kp-btn kp-btn--secondary kp-btn--sm"
                onClick={() => void openUrl(BOT_URL)}
              >
                <ExternalLink size={13} aria-hidden="true" />
                <span>@kryptonplayerbot</span>
              </button>
            </div>
          ) : (
            <div className="kp-video-grid">
              {filteredCloudVideos.map((v) => renderVideoCard(v, true))}
            </div>
          )}
        </>
      ) : (
        <>
          {showAddChannel && (
            <form
              className="kp-inline-form"
              onSubmit={(e) => void handleAddChannel(e)}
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
                onClick={() => setShowAddChannel(false)}
              >
                {isRu ? "Отмена" : "Cancel"}
              </button>
            </form>
          )}

          {channelError && (
            <div className="kp-onb__notice kp-onb__notice--error" role="alert">
              <AlertCircle size={14} aria-hidden="true" />
              <span>{channelError}</span>
            </div>
          )}

          {channels.length > 0 && (
            <div className="kp-pills-row">
              {channels.map((ch) => (
                <button
                  key={ch.id}
                  type="button"
                  className={`kp-channel-chip ${selectedChannelId === ch.id ? "kp-channel-chip--active" : ""}`}
                  onClick={() => setSelectedChannelId(ch.id)}
                >
                  <span>{ch.title || ch.username || ch.id}</span>
                  <span style={{ opacity: 0.7 }}>{ch.video_count}</span>
                </button>
              ))}
            </div>
          )}

          {selectedChannel && (
            <div
              className="kp-section-head"
              style={{ marginTop: -6, marginBottom: -6 }}
            >
              <div className="kp-section-title-group">
                <h2 className="kp-section-title">{selectedChannel.title}</h2>
                {selectedChannel.username && (
                  <span className="kp-count">@{selectedChannel.username}</span>
                )}
              </div>
              <div className="kp-toolbar">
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
                      onClick={() =>
                        void handleRemoveChannel(selectedChannel.id)
                      }
                    >
                      <Check size={12} aria-hidden="true" />
                      <span>{isRu ? "Удалить" : "Remove"}</span>
                    </button>
                    <button
                      type="button"
                      className="kp-icon-btn"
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
                    onClick={() =>
                      setConfirmRemoveChannelId(selectedChannel.id)
                    }
                  >
                    <Trash2 size={12} aria-hidden="true" />
                    <span>{isRu ? "Убрать" : "Remove"}</span>
                  </button>
                )}
              </div>
            </div>
          )}

          {channelsLoading || channelVideosLoading ? (
            <div className="kp-video-grid">
              {Array.from({ length: 6 }).map((_, idx) => (
                <div key={idx} className="kp-video-card">
                  <div className="kp-video-card__thumb kp-skeleton" />
                  <div
                    className="kp-skeleton"
                    style={{ height: 12, width: "70%", borderRadius: 6 }}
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
                  ? "Добавьте публичный или доступный боту Telegram-канал по @username."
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
          ) : channelVideos.length === 0 ? (
            <div className="kp-empty">
              <div className="kp-empty__icon">
                <Video size={22} strokeWidth={1.8} aria-hidden="true" />
              </div>
              <h3 className="kp-empty__title">
                {isRu ? "Видео не найдены" : "No videos found"}
              </h3>
              <p className="kp-empty__desc">
                {isRu
                  ? "Синхронизируйте канал или измените фильтр поиска."
                  : "Sync the channel or adjust your search query."}
              </p>
            </div>
          ) : (
            <div className="kp-video-grid">
              {channelVideos.map((v) => renderVideoCard(v, false))}
            </div>
          )}
        </>
      )}
    </div>
  );
}
