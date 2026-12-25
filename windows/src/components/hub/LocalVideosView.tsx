import { useEffect, useMemo, useState } from "react";
import {
  ChevronLeft,
  Film,
  Folder,
  FolderOpen,
  LayoutGrid,
  ListVideo,
  Play,
  Plus,
  RefreshCw,
} from "lucide-react";
import { useTranslation } from "../../i18n/LanguageContext";
import {
  formatBytes,
  formatDurationCompact,
  formatRelativeDate,
  formatVideoTitle,
  type LibraryFolderInfo,
  type LocalVideoItem,
} from "../../types/hub";

type LocalMode = "folders" | "all";
type LayoutMode = "grid" | "list";
type SortMode = "newest" | "name" | "largest" | "duration";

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
}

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
}: LocalVideosViewProps) {
  const { locale } = useTranslation();
  const isRu = locale === "ru";

  const [mode, setMode] = useState<LocalMode>("all");
  const [layout, setLayout] = useState<LayoutMode>("grid");
  const [sort, setSort] = useState<SortMode>("newest");
  const [selectedFolder, setSelectedFolder] = useState<string | null>(null);

  const query = searchQuery.trim().toLowerCase();

  const filteredFolders = useMemo(() => {
    if (!query) return folders;
    return folders.filter((f) => f.name.toLowerCase().includes(query));
  }, [folders, query]);

  const filteredVideos = useMemo(() => {
    let list = videos;
    if (selectedFolder) {
      list = list.filter((v) => isVideoInFolder(v.folder_path, selectedFolder));
    }
    if (query) {
      list = list.filter(
        (v) =>
          v.name.toLowerCase().includes(query) ||
          v.folder_name.toLowerCase().includes(query),
      );
    }
    const sorted = [...list];
    switch (sort) {
      case "name":
        sorted.sort((a, b) => a.name.localeCompare(b.name, isRu ? "ru" : "en"));
        break;
      case "largest":
        sorted.sort((a, b) => b.size_bytes - a.size_bytes);
        break;
      case "duration":
        sorted.sort((a, b) => b.duration - a.duration);
        break;
      case "newest":
      default:
        sorted.sort((a, b) => b.modified_epoch_secs - a.modified_epoch_secs);
        break;
    }
    return sorted;
  }, [isRu, query, selectedFolder, sort, videos]);

  const showingFolderList = mode === "folders" && !selectedFolder && !query;

  useEffect(() => {
    if (showingFolderList || filteredVideos.length === 0) return;
    onRequestThumbnails(filteredVideos.slice(0, 60).map((v) => v.path));
  }, [filteredVideos, onRequestThumbnails, showingFolderList]);

  const activeFolderInfo = useMemo(() => {
    if (!selectedFolder) return null;
    return folders.find((f) => f.path === selectedFolder) ?? null;
  }, [folders, selectedFolder]);

  return (
    <div className="kp-view">
      <div className="kp-section-head">
        <div className="kp-section-title-group">
          {selectedFolder && (
            <button
              type="button"
              className="kp-breadcrumb__btn"
              onClick={() => setSelectedFolder(null)}
            >
              <ChevronLeft size={15} strokeWidth={2.2} aria-hidden="true" />
              <span>{isRu ? "Папки" : "Folders"}</span>
            </button>
          )}
          <h1 className="kp-page-title">
            {activeFolderInfo
              ? activeFolderInfo.name
              : isRu
                ? "Локальные видео"
                : "Local Videos"}
          </h1>
          <span className="kp-count">
            {showingFolderList ? filteredFolders.length : filteredVideos.length}
          </span>
        </div>

        <div className="kp-toolbar">
          <div className="kp-segmented" role="tablist">
            <button
              type="button"
              role="tab"
              aria-selected={mode === "folders"}
              className={`kp-segmented__btn ${
                mode === "folders" ? "kp-segmented__btn--active" : ""
              }`}
              onClick={() => {
                setMode("folders");
                setSelectedFolder(null);
              }}
            >
              <Folder size={13} strokeWidth={2} aria-hidden="true" />
              <span>{isRu ? "Папки" : "Folders"}</span>
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={mode === "all"}
              className={`kp-segmented__btn ${
                mode === "all" ? "kp-segmented__btn--active" : ""
              }`}
              onClick={() => {
                setMode("all");
                setSelectedFolder(null);
              }}
            >
              <Film size={13} strokeWidth={2} aria-hidden="true" />
              <span>{isRu ? "Все видео" : "All Videos"}</span>
            </button>
          </div>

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

          {!showingFolderList && (
            <select
              className="kp-select"
              value={sort}
              aria-label={isRu ? "Сортировка" : "Sort"}
              onChange={(e) => setSort(e.target.value as SortMode)}
            >
              <option value="newest">{isRu ? "Сначала новые" : "Newest"}</option>
              <option value="name">{isRu ? "По имени А–Я" : "Name A–Z"}</option>
              <option value="largest">{isRu ? "Крупнейшие" : "Largest"}</option>
              <option value="duration">{isRu ? "По длительности" : "Duration"}</option>
            </select>
          )}

          <button
            type="button"
            className="kp-icon-btn kp-icon-btn--bordered"
            title={isRu ? "Обновить" : "Refresh"}
            aria-label={isRu ? "Обновить" : "Refresh"}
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

      {showingFolderList ? (
        filteredFolders.length === 0 ? (
          <div className="kp-empty">
            <div className="kp-empty__icon">
              <FolderOpen size={22} strokeWidth={1.7} aria-hidden="true" />
            </div>
            <h3 className="kp-empty__title">
              {isScanning
                ? isRu
                  ? "Сканирование папок…"
                  : "Scanning folders…"
                : isRu
                  ? "Нет добавленных папок с видео"
                  : "No video folders yet"}
            </h3>
            <p className="kp-empty__desc">
              {isRu
                ? "Добавьте папку с компьютера или откройте отдельный файл."
                : "Add a folder from your computer or open a standalone file."}
            </p>
            <div style={{ display: "flex", gap: 8, marginTop: 4 }}>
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
            </div>
          </div>
        ) : (
          <div className="kp-folder-grid">
            {filteredFolders.map((folder) => (
              <button
                key={folder.path}
                type="button"
                className="kp-folder-card"
                title={folder.path}
                onClick={() => setSelectedFolder(folder.path)}
              >
                <div className="kp-folder-card__icon">
                  <Folder size={20} strokeWidth={1.8} aria-hidden="true" />
                </div>
                <div>
                  <div className="kp-folder-card__name">{folder.name}</div>
                  <div className="kp-folder-card__count">
                    {isRu
                      ? `${folder.video_count} видео`
                      : `${folder.video_count} ${folder.video_count === 1 ? "video" : "videos"}`}
                  </div>
                </div>
              </button>
            ))}
          </div>
        )
      ) : filteredVideos.length === 0 ? (
        <div className="kp-empty">
          <div className="kp-empty__icon">
            <Film size={22} strokeWidth={1.7} aria-hidden="true" />
          </div>
          <h3 className="kp-empty__title">
            {isScanning
              ? isRu
                ? "Сканирование локальных видео…"
                : "Scanning local videos…"
              : query
                ? isRu
                  ? "По запросу ничего не найдено"
                  : "No matching videos"
                : isRu
                  ? "Видеофайлы не найдены"
                  : "No videos found"}
          </h3>
          <p className="kp-empty__desc">
            {query
              ? isRu
                ? "Попробуйте другое название или очистите строку поиска."
                : "Try another filename or clear the search query."
              : isRu
                ? "Добавьте папку с видеофайлами или откройте файл напрямую."
                : "Add a folder containing video files or open a file directly."}
          </p>
          {!query && (
            <div style={{ display: "flex", gap: 8, marginTop: 4 }}>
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
            </div>
          )}
        </div>
      ) : layout === "grid" ? (
        <div className="kp-video-grid">
          {filteredVideos.map((video) => {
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
      ) : (
        <div className="kp-list">
          {filteredVideos.map((video) => {
            const thumb = thumbnails[video.path];
            const pct = getProgressPct(video);
            const durationLabel = formatDurationCompact(video.duration) || "—";
            const relDate = formatRelativeDate(video.modified_epoch_secs, isRu) || "—";
            return (
              <button
                key={video.path}
                type="button"
                className="kp-list-row"
                onClick={() => onOpenFile(video.path)}
              >
                <div className="kp-list-row__thumb">
                  {thumb ? (
                    <img
                      src={thumb}
                      alt={formatVideoTitle(video.name)}
                      className="kp-video-card__img"
                    />
                  ) : (
                    <Film size={16} strokeWidth={1.6} style={{ color: "rgba(255,255,255,0.28)" }} aria-hidden="true" />
                  )}
                  {pct > 0 && (
                    <div className="kp-progress" aria-hidden="true">
                      <div className="kp-progress__fill" style={{ width: `${pct}%` }} />
                    </div>
                  )}
                </div>
                <div className="kp-list-row__main">
                  <span className="kp-list-row__title" title={video.name}>
                    {formatVideoTitle(video.name)}
                  </span>
                  <span className="kp-list-row__folder">
                    {video.folder_name} · {video.extension.toUpperCase()}
                  </span>
                </div>
                <span className="kp-list-row__cell">{formatBytes(video.size_bytes)}</span>
                <span className="kp-list-row__cell">{durationLabel}</span>
                <span className="kp-list-row__cell kp-list-row__date">{relDate}</span>
              </button>
            );
          })}
        </div>
      )}
    </div>
  );
}
