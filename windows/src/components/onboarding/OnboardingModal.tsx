import { useCallback, useEffect, useState, type KeyboardEvent } from "react";
import { invoke } from "@tauri-apps/api/core";
import { open } from "@tauri-apps/plugin-dialog";
import { openUrl } from "@tauri-apps/plugin-opener";
import {
  AlertCircle,
  ArrowRight,
  Check,
  CheckCircle2,
  ChevronLeft,
  Copy,
  ExternalLink,
  Eye,
  Folder,
  FolderOpen,
  HardDrive,
  Link2,
  Loader2,
  Plus,
  Sparkles,
  X,
} from "lucide-react";
import { useTranslation } from "../../i18n/LanguageContext";
import { KryptonLogoMark, TelegramMonoIcon } from "../common/KryptonBrandIcons";
import {
  extractErrorMessage,
  formatFolderBasename,
  type OnboardingState,
  type TelegramProfile,
  type TelegramStatus,
} from "../../types/hub";

const BOT_URL = "https://t.me/kryptonplayerbot";

interface OnboardingModalProps {
  initialState?: OnboardingState | null;
  onComplete: (state: OnboardingState) => void;
}

export function OnboardingModal({ initialState, onComplete }: OnboardingModalProps) {
  const { locale } = useTranslation();
  const isRu = locale === "ru";

  const [step, setStep] = useState<1 | 2 | 3>(1);
  const [scanDefaults, setScanDefaults] = useState<boolean>(
    initialState?.library_scan_defaults ?? true,
  );
  const [defaultFolders, setDefaultFolders] = useState<string[]>(
    initialState?.default_folders ?? [],
  );
  const [customFolders, setCustomFolders] = useState<string[]>(
    initialState?.library_video_folders ?? [],
  );
  const [defaultApplied, setDefaultApplied] = useState(false);
  const [settingDefault, setSettingDefault] = useState(false);
  const [finishing, setFinishing] = useState(false);

  // Telegram pairing state
  const [tgStatus, setTgStatus] = useState<TelegramStatus | null>(null);
  const [tgLoadingStatus, setTgLoadingStatus] = useState(false);
  const [token, setToken] = useState("");
  const [showToken, setShowToken] = useState(false);
  const [linking, setLinking] = useState(false);
  const [tgError, setTgError] = useState<string | null>(null);

  useEffect(() => {
    if (initialState) {
      setScanDefaults(initialState.library_scan_defaults);
      setDefaultFolders(initialState.default_folders);
      setCustomFolders(initialState.library_video_folders);
      return;
    }
    let active = true;
    invoke<OnboardingState>("get_onboarding_state")
      .then((state) => {
        if (!active) return;
        setScanDefaults(state.library_scan_defaults);
        setDefaultFolders(state.default_folders);
        setCustomFolders(state.library_video_folders);
      })
      .catch(() => {});
    return () => {
      active = false;
    };
  }, [initialState]);

  useEffect(() => {
    if (step !== 3 || tgStatus !== null) return;
    let active = true;
    setTgLoadingStatus(true);
    invoke<TelegramStatus>("telegram_get_status")
      .then((status) => {
        if (active) setTgStatus(status);
      })
      .catch(() => {
        if (active) {
          setTgStatus({ backend_configured: false, linked: false, profile: null });
        }
      })
      .finally(() => {
        if (active) setTgLoadingStatus(false);
      });
    return () => {
      active = false;
    };
  }, [step, tgStatus]);

  const handleSetDefaultPlayer = useCallback(async () => {
    setSettingDefault(true);
    try {
      await invoke("register_file_associations", { locale });
    } catch (err) {
      console.error("Failed to register file associations:", err);
    }
    try {
      await invoke("open_default_apps_settings");
      setDefaultApplied(true);
    } catch (err) {
      console.error("Failed to open Windows Default Apps:", err);
    } finally {
      setSettingDefault(false);
    }
  }, [locale]);

  const handleAddFolder = useCallback(async () => {
    try {
      const selected = await open({ directory: true, multiple: false });
      if (typeof selected === "string" && selected.trim()) {
        const path = selected.trim();
        setCustomFolders((prev) => (prev.includes(path) ? prev : [...prev, path]));
      }
    } catch (err) {
      console.error("Failed to pick folder:", err);
    }
  }, []);

  const handleRemoveFolder = useCallback((path: string) => {
    setCustomFolders((prev) => prev.filter((item) => item !== path));
  }, []);

  const handleOpenBot = useCallback(async () => {
    try {
      await openUrl(BOT_URL);
    } catch (err) {
      console.error("Failed to open Telegram bot URL:", err);
    }
  }, []);

  const handlePasteToken = useCallback(async () => {
    setTgError(null);
    try {
      const text = await navigator.clipboard.readText();
      if (text && text.trim()) {
        setToken(text.trim());
      }
    } catch {
      setTgError(
        isRu
          ? "Не удалось прочитать буфер обмена. Вставьте токен вручную (Ctrl+V)."
          : "Could not read clipboard. Paste the token manually (Ctrl+V).",
      );
    }
  }, [isRu]);

  const handleLinkTelegram = useCallback(async () => {
    const trimmed = token.trim();
    if (!trimmed) {
      setTgError(isRu ? "Введите токен подключения из бота." : "Enter the pairing token from the bot.");
      return;
    }
    setLinking(true);
    setTgError(null);
    try {
      const profile = await invoke<TelegramProfile>("telegram_link_token", {
        rawToken: trimmed,
      });
      setTgStatus({ backend_configured: true, linked: true, profile });
      setToken("");
    } catch (err) {
      setTgError(
        extractErrorMessage(
          err,
          isRu ? "Не удалось привязать аккаунт Telegram." : "Failed to link Telegram account.",
        ),
      );
    } finally {
      setLinking(false);
    }
  }, [isRu, token]);

  const handleFinish = useCallback(async () => {
    if (finishing) return;
    setFinishing(true);
    try {
      const state = await invoke<OnboardingState>("complete_onboarding", {
        folders: customFolders,
        scanDefaults,
      });
      onComplete(state);
    } catch (err) {
      console.error("Failed to complete onboarding:", err);
      onComplete({
        onboarding_completed: true,
        library_video_folders: customFolders,
        library_scan_defaults: scanDefaults,
        default_folders: defaultFolders,
      });
    } finally {
      setFinishing(false);
    }
  }, [customFolders, defaultFolders, finishing, onComplete, scanDefaults]);

  const handleInputKeyDown = useCallback(
    (e: KeyboardEvent<HTMLInputElement>) => {
      e.stopPropagation();
      if (e.key === "Enter" && token.trim() && !linking) {
        e.preventDefault();
        void handleLinkTelegram();
      }
    },
    [handleLinkTelegram, linking, token],
  );

  const steps: Array<{ id: 1 | 2 | 3; label: string }> = [
    { id: 1, label: "1/3" },
    { id: 2, label: "2/3" },
    { id: 3, label: "3/3" },
  ];

  return (
    <div
      className="kp-onb"
      role="dialog"
      aria-modal="true"
      aria-label={isRu ? "Начальная настройка Krypton Player" : "Krypton Player Setup"}
      onClick={(e) => e.stopPropagation()}
      onAuxClick={(e) => e.stopPropagation()}
      onWheel={(e) => e.stopPropagation()}
    >
      <div className="kp-onb__panel">
        <div className="kp-onb__top">
          <div className="kp-onb__steps" role="tablist" aria-label={isRu ? "Шаги" : "Steps"}>
            {steps.map((item) => (
              <button
                key={item.id}
                type="button"
                role="tab"
                aria-selected={step === item.id}
                className={`kp-onb__step-pill ${
                  step === item.id
                    ? "kp-onb__step-pill--active"
                    : step > item.id
                      ? "kp-onb__step-pill--done"
                      : ""
                }`}
                onClick={() => setStep(item.id)}
              >
                {item.label}
              </button>
            ))}
          </div>

          <button
            type="button"
            className="kp-onb__skip"
            disabled={finishing}
            onClick={() => void handleFinish()}
          >
            {isRu ? "Пропустить" : "Skip"}
          </button>
        </div>

        {step === 1 && (
          <div key="step-1" className="kp-onb__body">
            <div className="kp-onb__logo-ring">
              <KryptonLogoMark size={64} emblemOnly />
            </div>

            <div>
              <h1 className="kp-onb__title">
                {isRu ? "Добро пожаловать в Krypton Player" : "Welcome to Krypton Player"}
              </h1>
            </div>

            <p className="kp-onb__subtitle">
              {isRu
                ? "Минималистичный монохромный видеоплеер с аппаратным декодированием libmpv, локальной медиатекой и облаком Telegram."
                : "A calm monochrome video player built on libmpv hardware playback, a smart local library, and optional Telegram Cloud."}
            </p>

            <div className="kp-onb__features">
              <span className="kp-onb__feature-pill">
                <Sparkles size={13} strokeWidth={2} aria-hidden="true" />
                <span>4K HDR · libmpv</span>
              </span>
              <span className="kp-onb__feature-pill">
                <FolderOpen size={13} strokeWidth={2} aria-hidden="true" />
                <span>{isRu ? "Локальная медиатека" : "Local Library"}</span>
              </span>
              <span className="kp-onb__feature-pill">
                <TelegramMonoIcon size={13} />
                <span>{isRu ? "Облако Telegram" : "Telegram Cloud"}</span>
              </span>
            </div>

            <div className="kp-onb__default-card">
              <div className="kp-onb__default-text">
                <span className="kp-onb__default-title">
                  {isRu ? "Сделать плеером по умолчанию" : "Set Default Player"}
                </span>
                <span className="kp-onb__default-desc">
                  {isRu
                    ? "Открывайте MKV, MP4, AVI, MOV и WebM напрямую в Krypton Player."
                    : "Open MKV, MP4, AVI, MOV, and WebM files straight in Krypton Player."}
                </span>
              </div>
              <button
                type="button"
                className={`kp-onb__btn kp-onb__btn--sm ${
                  defaultApplied ? "kp-onb__btn--secondary" : "kp-onb__btn--primary"
                }`}
                disabled={settingDefault}
                onClick={() => void handleSetDefaultPlayer()}
              >
                {settingDefault ? (
                  <Loader2 size={14} className="kp-onb__spin" aria-hidden="true" />
                ) : defaultApplied ? (
                  <Check size={14} strokeWidth={2.2} aria-hidden="true" />
                ) : (
                  <HardDrive size={14} strokeWidth={2} aria-hidden="true" />
                )}
                <span>
                  {defaultApplied
                    ? isRu
                      ? "Открыто"
                      : "Opened"
                    : isRu
                      ? "По умолчанию"
                      : "Set Default"}
                </span>
              </button>
            </div>
          </div>
        )}

        {step === 2 && (
          <div key="step-2" className="kp-onb__body">
            <div>
              <h1 className="kp-onb__title">
                {isRu ? "Локальные видео" : "Local Videos"}
              </h1>
            </div>

            <p className="kp-onb__subtitle">
              {isRu
                ? "Выберите папки, которые Krypton Player будет индексировать для быстрого запуска и продолжения просмотра."
                : "Choose which folders Krypton Player indexes for instant browsing and continue watching."}
            </p>

            <div className="kp-onb__section">
              <div
                className="kp-onb__toggle-row"
                role="switch"
                aria-checked={scanDefaults}
                tabIndex={0}
                onClick={() => setScanDefaults((v) => !v)}
                onKeyDown={(e) => {
                  if (e.key === " " || e.key === "Enter") {
                    e.preventDefault();
                    setScanDefaults((v) => !v);
                  }
                }}
              >
                <div className="kp-onb__default-text">
                  <span className="kp-onb__default-title">
                    {isRu
                      ? "Сканировать «Видео» и «Загрузки» автоматически"
                      : "Scan Videos & Downloads automatically"}
                  </span>
                  <span className="kp-onb__default-desc">
                    {isRu
                      ? "Новые файлы появятся в медиатеке без ручного добавления."
                      : "Automatically picks up downloaded videos and saved clips."}
                  </span>
                </div>
                <span
                  className={`kp-onb__switch ${scanDefaults ? "kp-onb__switch--on" : ""}`}
                  aria-hidden="true"
                >
                  <span className="kp-onb__switch-thumb" />
                </span>
              </div>

              {scanDefaults && defaultFolders.length > 0 && (
                <div className="kp-onb__folder-box">
                  <div className="kp-onb__folder-head">
                    <span className="kp-onb__folder-label">
                      {isRu ? "Найденные системные папки" : "Detected Default Folders"}
                    </span>
                  </div>
                  <div className="kp-onb__folder-chips">
                    {defaultFolders.map((folderPath) => (
                      <span
                        key={folderPath}
                        className="kp-onb__chip kp-onb__chip--muted"
                        title={folderPath}
                      >
                        <Folder size={13} strokeWidth={1.9} aria-hidden="true" />
                        <span className="kp-onb__chip-text">
                          {formatFolderBasename(folderPath)}
                        </span>
                      </span>
                    ))}
                  </div>
                </div>
              )}

              <div className="kp-onb__folder-box">
                <div className="kp-onb__folder-head">
                  <span className="kp-onb__folder-label">
                    {isRu ? "Дополнительные папки" : "Additional Folders"}
                  </span>
                  <button
                    type="button"
                    className="kp-onb__btn kp-onb__btn--secondary kp-onb__btn--sm"
                    onClick={() => void handleAddFolder()}
                  >
                    <Plus size={13} strokeWidth={2.2} aria-hidden="true" />
                    <span>{isRu ? "Добавить папку" : "Add Folder"}</span>
                  </button>
                </div>

                {customFolders.length === 0 ? (
                  <p className="kp-onb__empty-note">
                    {isRu
                      ? "Пока не выбраны. Вы можете добавить внешние диски или папки с фильмами в любой момент."
                      : "None added yet. You can add drives or movie folders anytime from Local Videos."}
                  </p>
                ) : (
                  <div className="kp-onb__folder-chips">
                    {customFolders.map((folderPath) => (
                      <span key={folderPath} className="kp-onb__chip" title={folderPath}>
                        <FolderOpen size={13} strokeWidth={1.9} aria-hidden="true" />
                        <span className="kp-onb__chip-text">
                          {formatFolderBasename(folderPath)}
                        </span>
                        <button
                          type="button"
                          className="kp-onb__chip-remove"
                          aria-label={isRu ? "Убрать папку" : "Remove folder"}
                          onClick={() => handleRemoveFolder(folderPath)}
                        >
                          <X size={10} strokeWidth={2.5} aria-hidden="true" />
                        </button>
                      </span>
                    ))}
                  </div>
                )}
              </div>
            </div>
          </div>
        )}

        {step === 3 && (
          <div key="step-3" className="kp-onb__body">
            <div className="kp-onb__pair-hero">
              <div className="kp-onb__pair-node">
                <KryptonLogoMark size={38} emblemOnly />
              </div>
              <div className="kp-onb__pair-dots" aria-hidden="true">
                <span className="kp-onb__pair-dot" />
                <span className="kp-onb__pair-dot kp-onb__pair-dot--mid" />
                <span className="kp-onb__pair-dot" />
              </div>
              <div className="kp-onb__pair-node">
                <TelegramMonoIcon size={34} />
              </div>
            </div>

            <div>
              <h1 className="kp-onb__title">
                {isRu ? "Облако Telegram (по желанию)" : "Telegram Cloud (Optional)"}
              </h1>
            </div>

            {tgLoadingStatus ? (
              <div className="kp-onb__notice">
                <Loader2 size={15} className="kp-onb__spin" aria-hidden="true" />
                <span>{isRu ? "Проверка состояния Telegram…" : "Checking Telegram status…"}</span>
              </div>
            ) : tgStatus?.linked ? (
              <div className="kp-onb__notice kp-onb__notice--ok">
                <CheckCircle2 size={16} aria-hidden="true" />
                <span>
                  {isRu ? "Подключено как " : "Connected as "}
                  <strong>
                    {tgStatus.profile?.first_name ||
                      (tgStatus.profile?.username
                        ? `@${tgStatus.profile.username}`
                        : isRu
                          ? "Аккаунт Telegram"
                          : "Telegram Account")}
                  </strong>
                  {tgStatus.profile?.username ? ` (@${tgStatus.profile.username})` : ""}
                </span>
              </div>
            ) : tgStatus && !tgStatus.backend_configured ? (
              <div className="kp-onb__notice">
                <AlertCircle size={16} aria-hidden="true" />
                <span>
                  {isRu
                    ? "Бэкенд Telegram не настроен в этой сборке — вы можете пропустить этот шаг и пользоваться локальным воспроизведением."
                    : "Telegram backend not configured in this build — you can skip and use local playback."}
                </span>
              </div>
            ) : (
              <>
                <div className="kp-onb__guide">
                  <div className="kp-onb__guide-row">
                    <span className="kp-onb__guide-num">1</span>
                    <span>
                      {isRu
                        ? "Откройте бота @kryptonplayerbot и нажмите Start."
                        : "Open @kryptonplayerbot in Telegram and tap Start."}
                    </span>
                  </div>
                  <div className="kp-onb__guide-row">
                    <span className="kp-onb__guide-num">2</span>
                    <span>
                      {isRu
                        ? "Скопируйте одноразовый токен подключения."
                        : "Copy your pairing token from the bot."}
                    </span>
                  </div>
                  <div className="kp-onb__guide-row">
                    <span className="kp-onb__guide-num">3</span>
                    <span>
                      {isRu
                        ? "Вставьте токен ниже и нажмите «Привязать»."
                        : "Paste the token below and click Link Account."}
                    </span>
                  </div>
                  <div style={{ marginTop: 4 }}>
                    <button
                      type="button"
                      className="kp-onb__btn kp-onb__btn--secondary kp-onb__btn--sm"
                      onClick={() => void handleOpenBot()}
                    >
                      <ExternalLink size={13} strokeWidth={2} aria-hidden="true" />
                      <span>{isRu ? "Открыть @kryptonplayerbot" : "Open @kryptonplayerbot"}</span>
                    </button>
                  </div>
                </div>

                <div className="kp-onb__token-row">
                  <div className="kp-onb__input-wrap">
                    <input
                      type={showToken ? "text" : "password"}
                      className="kp-onb__input"
                      value={token}
                      onChange={(e) => {
                        setToken(e.target.value);
                        if (tgError) setTgError(null);
                      }}
                      onKeyDown={handleInputKeyDown}
                      onContextMenu={(e) => e.stopPropagation()}
                      placeholder={
                        isRu ? "Вставьте токен подключения…" : "Paste pairing token…"
                      }
                      autoComplete="off"
                      spellCheck={false}
                    />
                    <button
                      type="button"
                      className={`kp-onb__input-eye ${
                        showToken ? "kp-onb__input-eye--revealed" : ""
                      }`}
                      onClick={() => setShowToken((v) => !v)}
                      aria-label={
                        showToken
                          ? isRu
                            ? "Скрыть токен"
                            : "Hide token"
                          : isRu
                            ? "Показать токен"
                            : "Show token"
                      }
                    >
                      <Eye size={15} strokeWidth={2} aria-hidden="true" />
                    </button>
                  </div>

                  <button
                    type="button"
                    className="kp-onb__btn kp-onb__btn--secondary kp-onb__btn--sm"
                    onClick={() => void handlePasteToken()}
                  >
                    <Copy size={13} strokeWidth={2} aria-hidden="true" />
                    <span>{isRu ? "Вставить" : "Paste"}</span>
                  </button>

                  <button
                    type="button"
                    className="kp-onb__btn kp-onb__btn--primary kp-onb__btn--sm"
                    disabled={linking || !token.trim()}
                    onClick={() => void handleLinkTelegram()}
                  >
                    {linking ? (
                      <Loader2 size={13} className="kp-onb__spin" aria-hidden="true" />
                    ) : (
                      <Link2 size={13} strokeWidth={2} aria-hidden="true" />
                    )}
                    <span>{isRu ? "Привязать" : "Link Account"}</span>
                  </button>
                </div>

                {tgError && (
                  <div className="kp-onb__notice kp-onb__notice--error">
                    <AlertCircle size={15} aria-hidden="true" />
                    <span>{tgError}</span>
                  </div>
                )}
              </>
            )}
          </div>
        )}

        <div className="kp-onb__footer">
          <div>
            {step > 1 ? (
              <button
                type="button"
                className="kp-onb__btn kp-onb__btn--secondary"
                onClick={() => setStep((s) => (s === 3 ? 2 : 1))}
              >
                <ChevronLeft size={15} strokeWidth={2.2} aria-hidden="true" />
                <span>{isRu ? "Назад" : "Back"}</span>
              </button>
            ) : (
              <span className="kp-onb__empty-note" style={{ fontVariantNumeric: "tabular-nums" }}>
                {isRu ? "Шаг 1 из 3" : "Step 1 of 3"}
              </span>
            )}
          </div>

          <div className="kp-onb__footer-right">
            {step < 3 ? (
              <button
                type="button"
                className="kp-onb__btn kp-onb__btn--primary"
                onClick={() => setStep((s) => (s === 1 ? 2 : 3))}
              >
                <span>{isRu ? "Продолжить" : "Continue"}</span>
                <ArrowRight size={15} strokeWidth={2.2} aria-hidden="true" />
              </button>
            ) : (
              <button
                type="button"
                className="kp-onb__btn kp-onb__btn--primary"
                disabled={finishing}
                onClick={() => void handleFinish()}
              >
                {finishing && (
                  <Loader2 size={14} className="kp-onb__spin" aria-hidden="true" />
                )}
                <span>
                  {tgStatus?.linked
                    ? isRu
                      ? "Начать просмотр"
                      : "Start Watching"
                    : isRu
                      ? "Готово"
                      : "Finish"}
                </span>
              </button>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}
