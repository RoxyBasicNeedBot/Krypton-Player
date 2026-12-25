; ==============================================================================
; Krypton Player: NSIS Installer Hooks
; Интерактивная регистрация ассоциаций файлов и интеграция с Windows Default Apps
; ==============================================================================

!macro REGISTER_EXT EXT PROGID
  WriteRegStr SHCTX "Software\Classes\${EXT}\OpenWithProgids" "${PROGID}" ""
  WriteRegStr SHCTX "Software\KryptonPlayer\Capabilities\FileAssociations" "${EXT}" "${PROGID}"
!macroend

!macro UNREGISTER_EXT EXT PROGID
  ReadRegStr $0 SHCTX "Software\Classes\${EXT}" ""
  StrCmp $0 "${PROGID}" 0 +2
    DeleteRegValue SHCTX "Software\Classes\${EXT}" ""
  DeleteRegValue SHCTX "Software\Classes\${EXT}\OpenWithProgids" "${PROGID}"
!macroend

!macro NSIS_HOOK_PREINSTALL
!macroend

!macro NSIS_HOOK_POSTINSTALL
  ; При тихой установке (/S) пропускаем диалоговые окна
  IfSilent skip_file_associations

  ; Запрос у пользователя подтверждения ассоциаций видеофайлов в зависимости от выбранного языка
  ${If} $LANGUAGE == 1049
    MessageBox MB_YESNO|MB_ICONQUESTION "Связать видеофайлы (.mp4, .mkv, .avi и др.) с Krypton Player?" IDNO skip_file_associations
    StrCpy $0 "Видеофайл Krypton Player"
    StrCpy $1 "Медиаплеер Krypton Player"
  ${Else}
    MessageBox MB_YESNO|MB_ICONQUESTION "Associate video files (.mp4, .mkv, .avi, etc.) with Krypton Player?" IDNO skip_file_associations
    StrCpy $0 "Krypton Player Video File"
    StrCpy $1 "Krypton Player Media Player"
  ${EndIf}

  ; Регистрация ProgID для видеофайлов
  WriteRegStr SHCTX "Software\Classes\KryptonPlayer.Video" "" $0
  WriteRegStr SHCTX "Software\Classes\KryptonPlayer.Video\DefaultIcon" "" "$INSTDIR\Krypton Player.exe,0"
  WriteRegStr SHCTX "Software\Classes\KryptonPlayer.Video\shell\open\command" "" "$\"$INSTDIR\Krypton Player.exe$\" $\"%1$\""

  ; Регистрация возможностей программы (Capabilities) для страницы "Приложения по умолчанию" Windows 10/11
  WriteRegStr SHCTX "Software\KryptonPlayer\Capabilities" "ApplicationName" "Krypton Player"
  WriteRegStr SHCTX "Software\KryptonPlayer\Capabilities" "ApplicationDescription" $1
  WriteRegStr SHCTX "Software\RegisteredApplications" "Krypton Player" "Software\KryptonPlayer\Capabilities"

  ; Регистрация видеоформатов
  !insertmacro REGISTER_EXT ".mp4" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".mkv" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".avi" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".mov" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".webm" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".ts" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".m4v" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".flv" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".wmv" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".3gp" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".mpeg" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".mpg" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".yuv" "KryptonPlayer.Video"

  ; Оповещение Проводника Windows об обновлении ассоциаций и иконок
  System::Call 'Shell32::SHChangeNotify(i 0x08000000, i 0, i 0, i 0)'

  skip_file_associations:
!macroend

!macro NSIS_HOOK_PREUNINSTALL
!macroend

!macro NSIS_HOOK_POSTUNINSTALL
  ; Удаление зарегистрированных ключей ProgID и Capabilities
  DeleteRegKey SHCTX "Software\Classes\KryptonPlayer.Video"
  DeleteRegKey SHCTX "Software\Classes\KryptonPlayer.Audio"
  DeleteRegKey SHCTX "Software\KryptonPlayer"
  DeleteRegValue SHCTX "Software\RegisteredApplications" "Krypton Player"

  ; Очистка видеоформатов
  !insertmacro UNREGISTER_EXT ".mp4" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".mkv" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".avi" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".mov" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".webm" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".ts" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".m4v" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".flv" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".wmv" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".3gp" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".mpeg" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".mpg" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".yuv" "KryptonPlayer.Video"

  ; Очистка аудиоформатов
  !insertmacro UNREGISTER_EXT ".mp3" "KryptonPlayer.Audio"
  !insertmacro UNREGISTER_EXT ".flac" "KryptonPlayer.Audio"
  !insertmacro UNREGISTER_EXT ".wav" "KryptonPlayer.Audio"
  !insertmacro UNREGISTER_EXT ".aac" "KryptonPlayer.Audio"
  !insertmacro UNREGISTER_EXT ".ogg" "KryptonPlayer.Audio"
  !insertmacro UNREGISTER_EXT ".m4a" "KryptonPlayer.Audio"
  !insertmacro UNREGISTER_EXT ".opus" "KryptonPlayer.Audio"
  !insertmacro UNREGISTER_EXT ".wma" "KryptonPlayer.Audio"

  ; Оповещение Проводника Windows об очистке ассоциаций
  System::Call 'Shell32::SHChangeNotify(i 0x08000000, i 0, i 0, i 0)'
!macroend
