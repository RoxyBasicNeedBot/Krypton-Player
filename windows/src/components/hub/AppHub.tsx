import { useCallback, useEffect, useRef, useState } from "react";
import { invoke } from "@tauri-apps/api/core";
import { open } from "@tauri-apps/plugin-dialog";
import {
  Check,
  Compass,
  Film,
  FolderOpen,
  Home,
  PanelLeft,
  RotateCcw,
  Search,
  Settings,
  X,
} from "lucide-react";
import { useTranslation } from "../../i18n/LanguageContext";
import { KryptonLogoMark, TelegramMonoIcon } from "../common/KryptonBrandIcons";
import { HomeView } from "./HomeView";
import { LocalVideosView } from "./LocalVideosView";
import { ExploreView } from "./ExploreView";
import { TelegramCloudView } from "./TelegramCloudView";
import type {
  HubTab,
  LibraryFolderInfo,
  LocalLibrarySnapshot,
  LocalVideoItem,
} from "../../types/hub";

interface AppHubProps {
  onOpenFile: (path?: string) => void;
  onOpenSettings: () => void;
  onReplayOnboarding: () => void;
}

const THUMB_BATCH_SIZE = 4;

export function AppHub({
  onOpenFile,
  onOpenSettings,
  onReplayOnboarding,
}: AppHubProps) {
  const { locale } = useTranslation();
  const isRu = locale === "ru";

  const [activeTab, setActiveTab] = useState<HubTab>("home");
  const [sidebarCollapsed, setSidebarCollapsed] = useState(false);
  const [searchQuery, setSearchQuery] = useState("");
  const [defaultSet, setDefaultSet] = useState(false);

  const [folders, setFolders] = useState<LibraryFolderInfo[]>([]);
  const [videos, setVideos] = useState<LocalVideoItem[]>([]);
  const [isScanning, setIsScanning] = useState(false);

  // Local FFmpeg thumbnail cache (keyed by absolute path).
  const [thumbnails, setThumbnails] = useState<Record<string, string | null>>(
    {},
  );
  const knownThumbPathsRef = useRef<Set<string>>(new Set());
  const thumbQueueRef = useRef<string[]>([]);
  const thumbWorkersRef = useRef(0);
  const mountedRef = useRef(true);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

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

  useEffect(() => {
    void scanLibrary();
  }, [scanLibrary]);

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
    } catch (err) {
      console.error("Failed to register file associations:", err);
    }
    try {
      await invoke("open_default_apps_settings");
    } catch (err) {
      console.error("Failed to open Windows Default Apps:", err);
    }
  }, [locale]);

  const searchPlaceholder =
    activeTab === "explore"
      ? isRu
        ? "Поиск фильмов и сериалов..."
        : "Search movies & series..."
      : activeTab === "telegram"
        ? isRu
          ? "Поиск в Telegram Cloud..."
          : "Search Telegram Cloud..."
        : isRu
          ? "Поиск локальных видео..."
          : "Search local videos...";

  return (
    <div
      className="kp-hub"
      onClick={(e) => e.stopPropagation()}
      onContextMenu={(e) => e.stopPropagation()}
    >
      <aside
        className={`kp-sidebar ${sidebarCollapsed ? "kp-sidebar--collapsed" : ""}`}
        aria-label={isRu ? "Навигация" : "Navigation"}
      >
        <div className="kp-sidebar__brand">
          <KryptonLogoMark size={24} emblemOnly />
          <span className="kp-sidebar__brand-name">Krypton Player</span>
        </div>

        <nav className="kp-sidebar__nav">
          <button
            type="button"
            className={`kp-sidebar__item ${activeTab === "home" ? "kp-sidebar__item--active" : ""}`}
            title={isRu ? "Главная" : "Home"}
            onClick={() => setActiveTab("home")}
          >
            <Home size={16} strokeWidth={1.9} aria-hidden="true" />
            <span className="kp-sidebar__label">
              {isRu ? "Главная" : "Home"}
            </span>
          </button>
          <button
            type="button"
            className={`kp-sidebar__item ${activeTab === "local" ? "kp-sidebar__item--active" : ""}`}
            title={isRu ? "Видео" : "Local Videos"}
            onClick={() => setActiveTab("local")}
          >
            <Film size={16} strokeWidth={1.9} aria-hidden="true" />
            <span className="kp-sidebar__label">
              {isRu ? "Видео" : "Local Videos"}
            </span>
          </button>
          <button
            type="button"
            className={`kp-sidebar__item ${activeTab === "explore" ? "kp-sidebar__item--active" : ""}`}
            title={isRu ? "Обзор" : "Explore"}
            onClick={() => setActiveTab("explore")}
          >
            <Compass size={16} strokeWidth={1.9} aria-hidden="true" />
            <span className="kp-sidebar__label">
              {isRu ? "Обзор" : "Explore"}
            </span>
          </button>
          <button
            type="button"
            className={`kp-sidebar__item ${activeTab === "telegram" ? "kp-sidebar__item--active" : ""}`}
            title="Telegram Cloud"
            onClick={() => setActiveTab("telegram")}
          >
            <TelegramMonoIcon size={16} />
            <span className="kp-sidebar__label">Telegram Cloud</span>
          </button>
        </nav>

        <div className="kp-sidebar__footer">
          <button
            type="button"
            className="kp-sidebar__item"
            title={isRu ? "По умолчанию" : "Set Default"}
            onClick={() => void handleSetDefault()}
          >
            <Check size={15} strokeWidth={2} aria-hidden="true" />
            <span className="kp-sidebar__label">
              {defaultSet
                ? isRu
                  ? "Открыты настройки"
                  : "Settings Opened"
                : isRu
                  ? "По умолчанию"
                  : "Set Default"}
            </span>
          </button>
          <button
            type="button"
            className="kp-sidebar__item"
            title={isRu ? "Настройки" : "Settings"}
            onClick={onOpenSettings}
          >
            <Settings size={15} strokeWidth={1.9} aria-hidden="true" />
            <span className="kp-sidebar__label">
              {isRu ? "Настройки" : "Settings"}
            </span>
          </button>
          <button
            type="button"
            className="kp-sidebar__item kp-sidebar__item--subtle"
            title={isRu ? "Повторить приветствие" : "Replay Intro"}
            onClick={onReplayOnboarding}
          >
            <RotateCcw size={13} strokeWidth={1.9} aria-hidden="true" />
            <span className="kp-sidebar__label">
              {isRu ? "Приветствие" : "Replay Intro"}
            </span>
          </button>
        </div>
      </aside>

      <div className="kp-main">
        <header className="kp-topbar">
          <div className="kp-topbar__left">
            <button
              type="button"
              className="kp-icon-btn kp-icon-btn--bordered"
              aria-label={isRu ? "Боковая панель" : "Toggle sidebar"}
              onClick={() => setSidebarCollapsed((v) => !v)}
            >
              <PanelLeft size={15} strokeWidth={1.9} aria-hidden="true" />
            </button>
          </div>

          <div className="kp-search-wrap">
            <Search
              size={14}
              strokeWidth={2}
              className="kp-search-icon"
              aria-hidden="true"
            />
            <input
              type="text"
              className="kp-search-input"
              value={searchQuery}
              onChange={(e) => {
                const value = e.target.value;
                setSearchQuery(value);
                if (activeTab === "home" && value.trim()) {
                  setActiveTab("local");
                }
              }}
              placeholder={searchPlaceholder}
              aria-label={searchPlaceholder}
            />
            {searchQuery && (
              <button
                type="button"
                className="kp-search-clear"
                aria-label={isRu ? "Очистить поиск" : "Clear search"}
                onClick={() => setSearchQuery("")}
              >
                <X size={13} strokeWidth={2} aria-hidden="true" />
              </button>
            )}
          </div>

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

        <main className="kp-hub__scroll">
          {activeTab === "home" && (
            <HomeView
              videos={videos}
              isScanning={isScanning}
              defaultSet={defaultSet}
              thumbnails={thumbnails}
              onRequestThumbnails={requestThumbnails}
              onOpenFile={onOpenFile}
              onNavigate={setActiveTab}
              onSetDefault={() => void handleSetDefault()}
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
            />
          )}
          {activeTab === "explore" && (
            <ExploreView searchQuery={searchQuery} />
          )}
          {activeTab === "telegram" && (
            <TelegramCloudView
              searchQuery={searchQuery}
              onOpenFile={onOpenFile}
            />
          )}
        </main>
      </div>
    </div>
  );
}
