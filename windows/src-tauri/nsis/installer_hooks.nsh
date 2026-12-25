; ==============================================================================
; Krypton Player: NSIS Installer Hooks
; Безопасная регистрация ассоциаций файлов (OpenWithProgids, Applications,
; Capabilities) без перезаписи программ по умолчанию, выбранных пользователем.
; ==============================================================================

!macro REGISTER_EXT EXT PROGID
  WriteRegStr SHCTX "Software\Classes\${EXT}\OpenWithProgids" "${PROGID}" ""
  WriteRegStr SHCTX "Software\KryptonPlayer\Capabilities\FileAssociations" "${EXT}" "${PROGID}"
  WriteRegStr SHCTX "Software\Classes\Applications\krypton-player.exe\SupportedTypes" "${EXT}" ""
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
  ; Выполняем регистрацию безусловно (в том числе при тихой установке /S):
  ; мы НЕ перехватываем ассоциации по умолчанию, а лишь регистрируем приложение
  ; в меню "Открыть с помощью" и "Приложения по умолчанию" Windows 10/11.
  ${If} $LANGUAGE == 1049
    StrCpy $0 "Видеофайл Krypton Player"
    StrCpy $1 "Аудиофайл Krypton Player"
    StrCpy $2 "Современный медиаплеер Krypton Player"
  ${Else}
    StrCpy $0 "Krypton Player Video File"
    StrCpy $1 "Krypton Player Audio File"
    StrCpy $2 "Krypton Player Media Player"
  ${EndIf}

  ; Очистка устаревших записей L-MPV при обновлении
  DeleteRegKey SHCTX "Software\L-MPV"
  DeleteRegValue SHCTX "Software\RegisteredApplications" "L-MPV"

  ; Регистрация ProgID для видеофайлов
  WriteRegStr SHCTX "Software\Classes\KryptonPlayer.Video" "" $0
  WriteRegStr SHCTX "Software\Classes\KryptonPlayer.Video" "FriendlyTypeName" $0
  WriteRegStr SHCTX "Software\Classes\KryptonPlayer.Video\DefaultIcon" "" "$\"$INSTDIR\krypton-player.exe$\",0"
  WriteRegStr SHCTX "Software\Classes\KryptonPlayer.Video\shell\open" "FriendlyAppName" "Krypton Player"
  WriteRegStr SHCTX "Software\Classes\KryptonPlayer.Video\shell\open\command" "" "$\"$INSTDIR\krypton-player.exe$\" $\"%1$\""
  WriteRegStr SHCTX "Software\Classes\KryptonPlayer.Video\Application" "ApplicationName" "Krypton Player"
  WriteRegStr SHCTX "Software\Classes\KryptonPlayer.Video\Application" "ApplicationDescription" $2
  WriteRegStr SHCTX "Software\Classes\KryptonPlayer.Video\Application" "ApplicationIcon" "$\"$INSTDIR\krypton-player.exe$\",0"

  ; Регистрация ProgID для аудиофайлов
  WriteRegStr SHCTX "Software\Classes\KryptonPlayer.Audio" "" $1
  WriteRegStr SHCTX "Software\Classes\KryptonPlayer.Audio" "FriendlyTypeName" $1
  WriteRegStr SHCTX "Software\Classes\KryptonPlayer.Audio\DefaultIcon" "" "$\"$INSTDIR\krypton-player.exe$\",0"
  WriteRegStr SHCTX "Software\Classes\KryptonPlayer.Audio\shell\open" "FriendlyAppName" "Krypton Player"
  WriteRegStr SHCTX "Software\Classes\KryptonPlayer.Audio\shell\open\command" "" "$\"$INSTDIR\krypton-player.exe$\" $\"%1$\""
  WriteRegStr SHCTX "Software\Classes\KryptonPlayer.Audio\Application" "ApplicationName" "Krypton Player"
  WriteRegStr SHCTX "Software\Classes\KryptonPlayer.Audio\Application" "ApplicationDescription" $2
  WriteRegStr SHCTX "Software\Classes\KryptonPlayer.Audio\Application" "ApplicationIcon" "$\"$INSTDIR\krypton-player.exe$\",0"

  ; Регистрация Applications\krypton-player.exe для меню "Открыть с помощью" и Default Apps
  WriteRegStr SHCTX "Software\Classes\Applications\krypton-player.exe" "FriendlyAppName" "Krypton Player"
  WriteRegStr SHCTX "Software\Classes\Applications\krypton-player.exe\DefaultIcon" "" "$\"$INSTDIR\krypton-player.exe$\",0"
  WriteRegStr SHCTX "Software\Classes\Applications\krypton-player.exe\shell\open" "FriendlyAppName" "Krypton Player"
  WriteRegStr SHCTX "Software\Classes\Applications\krypton-player.exe\shell\open\command" "" "$\"$INSTDIR\krypton-player.exe$\" $\"%1$\""

  ; Регистрация возможностей программы (Capabilities) для страницы "Приложения по умолчанию" Windows 10/11
  WriteRegStr SHCTX "Software\KryptonPlayer\Capabilities" "ApplicationName" "Krypton Player"
  WriteRegStr SHCTX "Software\KryptonPlayer\Capabilities" "ApplicationDescription" $2
  WriteRegStr SHCTX "Software\KryptonPlayer\Capabilities" "ApplicationIcon" "$\"$INSTDIR\krypton-player.exe$\",0"
  WriteRegStr SHCTX "Software\RegisteredApplications" "Krypton Player" "Software\KryptonPlayer\Capabilities"

  ; Регистрация видеоформатов (синхронизировано с VIDEO_EXTENSIONS в system_integration.rs)
  !insertmacro REGISTER_EXT ".mp4" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".mkv" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".avi" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".mov" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".webm" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".ts" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".m2ts" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".mts" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".m4v" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".flv" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".wmv" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".3gp" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".mpeg" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".mpg" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".vob" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".ogv" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".divx" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".asf" "KryptonPlayer.Video"
  !insertmacro REGISTER_EXT ".yuv" "KryptonPlayer.Video"

  ; Регистрация аудиоформатов (синхронизировано с AUDIO_EXTENSIONS в system_integration.rs)
  !insertmacro REGISTER_EXT ".mp3" "KryptonPlayer.Audio"
  !insertmacro REGISTER_EXT ".flac" "KryptonPlayer.Audio"
  !insertmacro REGISTER_EXT ".wav" "KryptonPlayer.Audio"
  !insertmacro REGISTER_EXT ".aac" "KryptonPlayer.Audio"
  !insertmacro REGISTER_EXT ".ogg" "KryptonPlayer.Audio"
  !insertmacro REGISTER_EXT ".m4a" "KryptonPlayer.Audio"
  !insertmacro REGISTER_EXT ".opus" "KryptonPlayer.Audio"
  !insertmacro REGISTER_EXT ".wma" "KryptonPlayer.Audio"
  !insertmacro REGISTER_EXT ".mka" "KryptonPlayer.Audio"
  !insertmacro REGISTER_EXT ".alac" "KryptonPlayer.Audio"
  !insertmacro REGISTER_EXT ".ape" "KryptonPlayer.Audio"
  !insertmacro REGISTER_EXT ".ac3" "KryptonPlayer.Audio"
  !insertmacro REGISTER_EXT ".dts" "KryptonPlayer.Audio"

  ; Оповещение Проводника Windows об обновлении ассоциаций и иконок (SHCNE_ASSOCCHANGED, SHCNF_IDLIST|SHCNF_FLUSH)
  System::Call 'Shell32::SHChangeNotify(i 0x08000000, i 0x1000, i 0, i 0)'

  ; При интерактивной установке предлагаем сразу открыть "Приложения по умолчанию" Windows,
  ; т.к. Windows 10/11 не позволяет приложениям молча перехватывать UserChoice.
  IfSilent skip_default_apps_prompt
    ${If} $LANGUAGE == 1049
      MessageBox MB_YESNO|MB_ICONQUESTION "Открыть параметры «Приложения по умолчанию» Windows, чтобы назначить Krypton Player плеером по умолчанию для видео и аудио?" IDNO skip_default_apps_prompt
    ${Else}
      MessageBox MB_YESNO|MB_ICONQUESTION "Open Windows Default Apps now to set Krypton Player as your default video & audio player?" IDNO skip_default_apps_prompt
    ${EndIf}
    ClearErrors
    ExecShell "open" "ms-settings:defaultapps?registeredAppUser=Krypton%20Player"
    IfErrors 0 skip_default_apps_prompt
      ExecShell "open" "ms-settings:defaultapps"
  skip_default_apps_prompt:
!macroend

!macro NSIS_HOOK_PREUNINSTALL
!macroend

!macro NSIS_HOOK_POSTUNINSTALL
  ; Удаление зарегистрированных ключей ProgID, Applications и Capabilities
  DeleteRegKey SHCTX "Software\Classes\KryptonPlayer.Video"
  DeleteRegKey SHCTX "Software\Classes\KryptonPlayer.Audio"
  DeleteRegKey SHCTX "Software\Classes\Applications\krypton-player.exe"
  DeleteRegKey SHCTX "Software\Classes\*\shell\KryptonPlayer.MediaInfo"
  DeleteRegKey SHCTX "Software\Classes\*\shell\LMPV.MediaInfo"
  DeleteRegKey SHCTX "Software\KryptonPlayer"
  DeleteRegKey SHCTX "Software\L-MPV"
  DeleteRegValue SHCTX "Software\RegisteredApplications" "Krypton Player"
  DeleteRegValue SHCTX "Software\RegisteredApplications" "L-MPV"

  ; Очистка видеоформатов
  !insertmacro UNREGISTER_EXT ".mp4" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".mkv" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".avi" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".mov" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".webm" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".ts" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".m2ts" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".mts" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".m4v" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".flv" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".wmv" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".3gp" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".mpeg" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".mpg" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".vob" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".ogv" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".divx" "KryptonPlayer.Video"
  !insertmacro UNREGISTER_EXT ".asf" "KryptonPlayer.Video"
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
  !insertmacro UNREGISTER_EXT ".mka" "KryptonPlayer.Audio"
  !insertmacro UNREGISTER_EXT ".alac" "KryptonPlayer.Audio"
  !insertmacro UNREGISTER_EXT ".ape" "KryptonPlayer.Audio"
  !insertmacro UNREGISTER_EXT ".ac3" "KryptonPlayer.Audio"
  !insertmacro UNREGISTER_EXT ".dts" "KryptonPlayer.Audio"

  ; Оповещение Проводника Windows об очистке ассоциаций (SHCNE_ASSOCCHANGED, SHCNF_IDLIST|SHCNF_FLUSH)
  System::Call 'Shell32::SHChangeNotify(i 0x08000000, i 0x1000, i 0, i 0)'
!macroend
