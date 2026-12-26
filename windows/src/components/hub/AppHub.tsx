import {
  useCallback,
  useEffect,
  useRef,
  useState,
  type CSSProperties,
} from "react";
import { invoke } from "@tauri-apps/api/core";
import { open } from "@tauri-apps/plugin-dialog";
import {
  Check,
  Compass,
  Film,
  FolderOpen,
  Home,
  Menu,
  Search,
  Settings,
} from "lucide-react";
import { useTranslation } from "../../i18n/LanguageContext";
import {
  KryptonObsidianBadge,
  TelegramMonoIcon,
} from "../common/KryptonBrandIcons";
import { HomeView } from "./HomeView";
import { LocalVideosView } from "./LocalVideosView";
import { ExploreView } from "./ExploreView";
import { TelegramCloudView } from "./TelegramCloudView";
import { CommandPalette } from "./CommandPalette";
import {
  type AnimeMediaItem,
  type ExploreItem,
  type HubTab,
  type LibraryFolderInfo,
  type LocalLibrarySnapshot,
  type LocalVideoItem,
  type TelegramStatus,
  type TelegramVideoItem,
} from "../../types/hub";
import { dispatchOpenExploreTarget } from "../../utils/hubMedia";

export interface AppHubProps {
  onOpenFile: (path?: string) => void;
  onOpenSettings: () => void;
  onReplayOnboarding: () => void;
}

const DEFAULT_REGISTERED_KEY = "krypton-default-registered";
const DEFAULT_AMBIENT_RGB = "229, 57, 69";
const THUMB_BATCH_SIZE = 4;

function isEditableElement(target: EventTarget | null): boolean {
  if (!(target instanceof HTMLElement)) return false;
  const tag = target.tagName;
  if (tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT") return true;
  return target.isContentEditable;
}

export function AppHub({ onOpenFile, onOpenSettings }: AppHubProps) {
  const { locale } = useTranslation();
  const isRu = locale === "ru";

  const [activeTab, setActiveTab] = useState<HubTab>("home");
  const [sidebarCollapsed, setSidebarCollapsed] = useState<boolean>(true);
  const [commandOpen, setCommandOpen] = useState(false);
  const [searchQuery, setSearchQuery] = useState("");
  const [scrolled, setScrolled] = useState(false);
  const [ambientRgb, setAmbientRgb] = useState(DEFAULT_AMBIENT_RGB);
  const [defaultSet, setDefaultSet] = useState<boolean>(() => {
    try {
      return window.localStorage.getItem(DEFAULT_REGISTERED_KEY) === "1";
    } catch {
      return false;
    }
  });

  // Shared library state (Local, Telegram Cloud, Explore Trending)
  const [folders, setFolders] = useState<LibraryFolderInfo[]>([]);
  const [videos, setVideos] = useState<LocalVideoItem[]>([]);
  const [isScanning, setIsScanning] = useState(false);

  const [telegramLinked, setTelegramLinked] = useState(false);
  const [telegramVideos, setTelegramVideos] = useState<TelegramVideoItem[]>([]);

  const [exploreTrending, setExploreTrending] = useState<ExploreItem[]>([]);
  const [exploreLoading, setExploreLoading] = useState(false);

  // Legacy local thumbnail cache kept for LocalVideosView compatibility.
  const [thumbnails, setThumbnails] = useState<Record<string, string | null>>(
    {},
  );
  const knownThumbPathsRef = useRef<Set<string>>(new Set());
  const thumbQueueRef = useRef<string[]>([]);
  const thumbWorkersRef = useRef(0);
  const mountedRef = useRef(true);
  const scrollRef = useRef<HTMLElement | null>(null);
  const manualCollapseRef = useRef(false);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  // Keep Trakt-style collapsed rail by default; collapse expanded drawer on narrow windows.
  useEffect(() => {
    const onResize = () => {
      if (window.innerWidth < 980) {
        setSidebarCollapsed(true);
      }
    };
    window.addEventListener("resize", onResize);
    return () => window.removeEventListener("resize", onResize);
  }, []);

  // Reset scroll offset and header solidification when changing primary tabs.
  useEffect(() => {
    const el = scrollRef.current;
    if (el) el.scrollTop = 0;
    setScrolled(false);
    if (activeTab !== "home" && activeTab !== "explore") {
      setAmbientRgb(DEFAULT_AMBIENT_RGB);
    }
  }, [activeTab]);

  // Global hub keyboard shortcuts: Ctrl+K / Cmd+K / '/' (Command Palette), Ctrl+B (Sidebar).
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      const mod = e.ctrlKey || e.metaKey;
      const key = e.key.toLowerCase();
      if (mod && key === "k") {
        e.preventDefault();
        setCommandOpen((v) => !v);
        return;
      }
      if (mod && key === "b") {
        e.preventDefault();
        manualCollapseRef.current = true;
        setSidebarCollapsed((v) => !v);
        return;
      }
      if (
        !mod &&
        !e.altKey &&
        e.key === "/" &&
        !commandOpen &&
        !isEditableElement(e.target)
      ) {
        e.preventDefault();
        setCommandOpen(true);
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [commandOpen]);

  const pumpThumbnailQueue = useCallback(() => {
    while (
      thumbWorkersRef.current < THUMB_BATCH_SIZE &&
      thumbQueueRef.current.length > 0
    ) {
      const nextPath = thumbQueueRef.current.shift()!;
      thumbWorkersRef.current += 1;
      invoke<string | null>("get_local_video_thumbnail", { path: nextPath })
        .then((dataUrl) => {
          if (!mountedRef.current) return;
          setThumbnails((prev) => ({ ...prev, [nextPath]: dataUrl ?? null }));
        })
        .catch(() => {
          if (!mountedRef.current) return;
          setThumbnails((prev) => ({ ...prev, [nextPath]: null }));
        })
        .finally(() => {
          thumbWorkersRef.current -= 1;
          if (mountedRef.current) pumpThumbnailQueue();
        });
    }
  }, []);

  const requestThumbnails = useCallback(
    (paths: string[]) => {
      let added = false;
      for (const path of paths) {
        if (!knownThumbPathsRef.current.has(path)) {
          knownThumbPathsRef.current.add(path);
          thumbQueueRef.current.push(path);
          added = true;
        }
      }
      if (added) pumpThumbnailQueue();
    },
    [pumpThumbnailQueue],
  );

  const scanLibrary = useCallback(async () => {
    setIsScanning(true);
    try {
      const snapshot = await invoke<LocalLibrarySnapshot>("scan_local_videos", {
        customFolders: null,
      });
      if (!mountedRef.current) return;
      setFolders(Array.isArray(snapshot.folders) ? snapshot.folders : []);
      setVideos(Array.isArray(snapshot.videos) ? snapshot.videos : []);
    } catch (err) {
      console.error("Failed to scan local library:", err);
    } finally {
      if (mountedRef.current) setIsScanning(false);
    }
  }, []);

  const refreshTelegramSummary = useCallback(async () => {
    try {
      const status = await invoke<TelegramStatus>("telegram_get_status");
      if (!mountedRef.current) return;
      const linked = Boolean(status?.linked);
      setTelegramLinked(linked);
      if (linked) {
        const list = await invoke<TelegramVideoItem[]>("telegram_list_videos");
        if (!mountedRef.current) return;
        setTelegramVideos(Array.isArray(list) ? list : []);
      } else {
        setTelegramVideos([]);
      }
    } catch {
      if (mountedRef.current) {
        setTelegramLinked(false);
        setTelegramVideos([]);
      }
    }
  }, []);

  const fetchExploreTrending = useCallback(async () => {
    setExploreLoading(true);
    try {
      const list = await invoke<ExploreItem[]>("explore_get_feed", {
        category: "trending",
      });
      if (!mountedRef.current) return;
      setExploreTrending(Array.isArray(list) ? list : []);
    } catch {
      if (mountedRef.current) setExploreTrending([]);
    } finally {
      if (mountedRef.current) setExploreLoading(false);
    }
  }, []);

  useEffect(() => {
    void scanLibrary();
    void refreshTelegramSummary();
    void fetchExploreTrending();
  }, [fetchExploreTrending, refreshTelegramSummary, scanLibrary]);

  const handleAddFolder = useCallback(async () => {
    try {
      const picked = await open({ directory: true, multiple: false });
      if (typeof picked !== "string" || !picked.trim()) return;
      await invoke<string[]>("add_library_folder", { path: picked });
      await scanLibrary();
    } catch (err) {
      console.error("Failed to add library folder:", err);
    }
  }, [scanLibrary]);

  const handleSetDefault = useCallback(async () => {
    try {
      await invoke("register_file_associations", { locale });
      setDefaultSet(true);
      try {
        window.localStorage.setItem(DEFAULT_REGISTERED_KEY, "1");
      } catch {
        // Ignore storage errors.
      }
    } catch (err) {
      console.error("Failed to register file associations:", err);
    }
    try {
      await invoke("open_default_apps_settings");
    } catch (err) {
      console.error("Failed to open Windows Default Apps:", err);
    }
  }, [locale]);

  const handleOpenTelegramVideo = useCallback(
    async (video: TelegramVideoItem) => {
      try {
        const streamUrl = await invoke<string>("telegram_prepare_stream", {
          fileId: video.file_id,
          fileName: video.name,
          sizeBytes: video.size_bytes,
          mimeType: video.mime_type ?? null,
          messageId: video.message_id ?? null,
          channelUsername: video.channel_username ?? null,
        });
        if (streamUrl) {
          onOpenFile(streamUrl);
        }
      } catch (err) {
        console.error("Failed to prepare Telegram stream:", err);
        handleNavigate("telegram");
      }
    },
    [onOpenFile],
  );

  const handleOpenExploreItem = useCallback((item: ExploreItem) => {
    setSearchQuery("");
    dispatchOpenExploreTarget({ kind: "explore", item });
    setActiveTab("explore");
  }, []);

  const handleOpenExploreAnime = useCallback((item: AnimeMediaItem) => {
    setSearchQuery("");
    dispatchOpenExploreTarget({ kind: "anime", item });
    setActiveTab("explore");
  }, []);

  const handleNavigate = useCallback((tab: HubTab) => {
    setSearchQuery("");
    setActiveTab(tab);
    if (typeof window !== "undefined" && window.innerWidth < 980) {
      setSidebarCollapsed(true);
    }
  }, []);

  const handleAmbientChange = useCallback((rgb: string | null) => {
    setAmbientRgb(rgb ?? DEFAULT_AMBIENT_RGB);
  }, []);

  const handleToggleSidebar = useCallback(() => {
    manualCollapseRef.current = true;
    setSidebarCollapsed((v) => !v);
  }, []);

  const activeTitle =
    activeTab === "home"
      ? isRu
        ? "Главная"
        : "Home"
      : activeTab === "local"
        ? isRu
          ? "Локальные видео"
          : "Local Videos"
        : activeTab === "explore"
          ? isRu
            ? "Обзор"
            : "Explore"
          : "Telegram Cloud";

  const hubStyle = {
    "--kp-ambient-rgb": ambientRgb,
  } as CSSProperties;

  return (
    <div
      className="kp-hub"
      style={hubStyle}
      onClick={(e) => e.stopPropagation()}
      onContextMenu={(e) => e.stopPropagation()}
    >
      <div className="kp-ambient-glow" aria-hidden="true" />

      {!sidebarCollapsed && (
        <div
          className="kp-sidebar-backdrop"
          aria-hidden="true"
          onClick={() => setSidebarCollapsed(true)}
        />
      )}

      {/* Trakt-Web-Style Left Rail: 3-line Menu Top, Centered Pill Capsule Mid, Actions Bottom */}
      <aside
        className={`kp-sidebar ${sidebarCollapsed ? "kp-sidebar--collapsed" : ""}`}
        aria-label={isRu ? "Навигация" : "Navigation"}
      >
        <div className="kp-sidebar__brand">
          <button
            type="button"
            className="kp-sidebar__toggle"
            title={isRu ? "Боковая панель (Ctrl+B)" : "Toggle sidebar (Ctrl+B)"}
            aria-label={isRu ? "Боковая панель" : "Toggle sidebar"}
            aria-expanded={!sidebarCollapsed}
            onClick={handleToggleSidebar}
          >
            <Menu size={20} strokeWidth={1.9} aria-hidden="true" />
          </button>
          {!sidebarCollapsed && (
            <div className="kp-sidebar__brand-id">
              <KryptonObsidianBadge size={24} />
              <span className="kp-sidebar__brand-name">Krypton</span>
            </div>
          )}
        </div>

        <nav className="kp-sidebar__nav">
          <button
            type="button"
            className={`kp-sidebar__item ${activeTab === "home" ? "kp-sidebar__item--active" : ""}`}
            title={isRu ? "Главная" : "Home"}
            aria-current={activeTab === "home" ? "page" : undefined}
            onClick={() => handleNavigate("home")}
          >
            <Home size={19} strokeWidth={1.85} aria-hidden="true" />
            <span className="kp-sidebar__label">
              {isRu ? "Главная" : "Home"}
            </span>
          </button>

          <button
            type="button"
            className={`kp-sidebar__item ${activeTab === "local" ? "kp-sidebar__item--active" : ""}`}
            title={isRu ? "Локальные видео" : "Local Videos"}
            aria-current={activeTab === "local" ? "page" : undefined}
            onClick={() => handleNavigate("local")}
          >
            <Film size={19} strokeWidth={1.85} aria-hidden="true" />
            <span className="kp-sidebar__label">
              {isRu ? "Локальные видео" : "Local Videos"}
            </span>
            {videos.length > 0 && (
              <span className="kp-sidebar__count">{videos.length}</span>
            )}
          </button>

          <button
            type="button"
            className={`kp-sidebar__item ${activeTab === "explore" ? "kp-sidebar__item--active" : ""}`}
            title={isRu ? "Обзор" : "Explore"}
            aria-current={activeTab === "explore" ? "page" : undefined}
            onClick={() => handleNavigate("explore")}
          >
            <Compass size={19} strokeWidth={1.85} aria-hidden="true" />
            <span className="kp-sidebar__label">
              {isRu ? "Обзор" : "Explore"}
            </span>
          </button>

          <button
            type="button"
            className={`kp-sidebar__item ${activeTab === "telegram" ? "kp-sidebar__item--active" : ""}`}
            title="Telegram Cloud"
            aria-current={activeTab === "telegram" ? "page" : undefined}
            onClick={() => handleNavigate("telegram")}
          >
            <TelegramMonoIcon size={19} />
            <span className="kp-sidebar__label">Telegram Cloud</span>
            {telegramLinked && telegramVideos.length > 0 ? (
              <span className="kp-sidebar__count">{telegramVideos.length}</span>
            ) : telegramLinked ? (
              <span className="kp-sidebar__dot" aria-hidden="true" />
            ) : null}
          </button>
        </nav>

        <div className="kp-sidebar__footer">
          {!defaultSet && (
            <button
              type="button"
              className="kp-sidebar__item"
              title={isRu ? "Сделать основным" : "Set Default"}
              onClick={() => void handleSetDefault()}
            >
              <Check size={17} strokeWidth={2} aria-hidden="true" />
              <span className="kp-sidebar__label">
                {isRu ? "По умолчанию" : "Set Default"}
              </span>
            </button>
          )}
          <button
            type="button"
            className="kp-sidebar__item"
            title={isRu ? "Настройки" : "Settings"}
            onClick={onOpenSettings}
          >
            <Settings size={17} strokeWidth={1.9} aria-hidden="true" />
            <span className="kp-sidebar__label">
              {isRu ? "Настройки" : "Settings"}
            </span>
          </button>
        </div>
      </aside>

      {/* Main Content Stage (scrolls behind transparent titlebar & topbar) */}
      <div className="kp-main">
        <header
          className={`kp-topbar ${scrolled ? "kp-topbar--solid" : ""}`}
        >
          <div className="kp-topbar__left">
            <span className="kp-topbar__crumb">{activeTitle}</span>
          </div>

          <button
            type="button"
            className="kp-search-trigger"
            onClick={() => setCommandOpen(true)}
            aria-label={isRu ? "Поиск по всему плееру" : "Search everything"}
          >
            <Search size={14} strokeWidth={2} aria-hidden="true" />
            <span className="kp-search-trigger__label">
              {isRu ? "Поиск по всему плееру…" : "Search everything…"}
            </span>
            <span className="kp-kbd">Ctrl K</span>
          </button>

          <div className="kp-topbar__right">
            <button
              type="button"
              className="kp-btn kp-btn--primary kp-btn--sm"
              onClick={() => onOpenFile()}
            >
              <FolderOpen size={14} strokeWidth={2} aria-hidden="true" />
              <span>{isRu ? "Открыть файл" : "Open File"}</span>
            </button>
          </div>
        </header>

        <main
          ref={scrollRef}
          className="kp-hub__scroll"
          onScroll={(e) => {
            const next = e.currentTarget.scrollTop > 24;
            setScrolled((prev) => (prev === next ? prev : next));
          }}
        >
          {activeTab === "home" && (
            <HomeView
              videos={videos}
              isScanning={isScanning}
              defaultSet={defaultSet}
              onOpenFile={onOpenFile}
              onAddFolder={() => void handleAddFolder()}
              onNavigate={handleNavigate}
              onSetDefault={() => void handleSetDefault()}
              exploreItems={exploreTrending}
              exploreLoading={exploreLoading}
              telegramLinked={telegramLinked}
              telegramVideos={telegramVideos}
              onOpenExploreItem={handleOpenExploreItem}
              onOpenTelegramVideo={(v) => void handleOpenTelegramVideo(v)}
              onAmbientChange={handleAmbientChange}
            />
          )}
          {activeTab === "local" && (
            <LocalVideosView
              folders={folders}
              videos={videos}
              isScanning={isScanning}
              searchQuery={searchQuery}
              thumbnails={thumbnails}
              onRequestThumbnails={requestThumbnails}
              onRefresh={() => void scanLibrary()}
              onAddFolder={() => void handleAddFolder()}
              onOpenFile={onOpenFile}
              onSearchExplore={(q) => {
                setSearchQuery(q);
                setActiveTab("explore");
              }}
            />
          )}
          {activeTab === "explore" && (
            <ExploreView
              searchQuery={searchQuery}
              onClearSearch={() => setSearchQuery("")}
              onOpenFile={onOpenFile}
              localVideos={videos}
              telegramVideos={telegramVideos}
              onAmbientChange={handleAmbientChange}
            />
          )}
          {activeTab === "telegram" && (
            <TelegramCloudView
              searchQuery={searchQuery}
              onOpenFile={onOpenFile}
            />
          )}
        </main>
      </div>

      <CommandPalette
        open={commandOpen}
        onClose={() => setCommandOpen(false)}
        localVideos={videos}
        telegramVideos={telegramVideos}
        onOpenLocalVideo={(path) => onOpenFile(path)}
        onOpenTelegramVideo={(video) => void handleOpenTelegramVideo(video)}
        onOpenExploreItem={handleOpenExploreItem}
        onOpenExploreAnime={handleOpenExploreAnime}
        onOpenFile={() => onOpenFile()}
        onAddFolder={() => void handleAddFolder()}
        onSyncTelegram={() => {
          void refreshTelegramSummary();
          handleNavigate("telegram");
        }}
        onOpenSettings={onOpenSettings}
        onToggleSidebar={handleToggleSidebar}
        onNavigate={handleNavigate}
      />
    </div>
  );
}
