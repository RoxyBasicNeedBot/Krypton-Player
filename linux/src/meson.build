pkgdatadir = get_option('prefix') / get_option('datadir') / meson.project_name()
moduledir = pkgdatadir / 'krypton_player'
gnome = import('gnome')

blueprints = custom_target('blueprints',
  input: files(
    'history.blp',
    'playlist.blp',
    'preferences.blp',
    'options.blp',
    'shortcuts-dialog.blp',
    'window.blp',
  ),
  output: '.',
  command: [find_program('blueprint-compiler'), 'batch-compile', '@OUTPUT@', '@CURRENT_SOURCE_DIR@', '@INPUT@'],
)

gnome.compile_resources('krypton-player',
  'krypton-player.gresource.xml',
  gresource_bundle: true,
  install: true,
  install_dir: pkgdatadir,
  dependencies: blueprints,
)

python = import('python')

conf = configuration_data()
conf.set('PYTHON', python.find_installation('python3').full_path())
conf.set('VERSION', meson.project_version())
conf.set('localedir', get_option('prefix') / get_option('localedir'))
conf.set('pkgdatadir', pkgdatadir)

configure_file(
  input: 'krypton-player.in',
  output: 'krypton-player',
  configuration: conf,
  install: true,
  install_dir: get_option('bindir'),
  install_mode: 'rwxr-xr-x'
)

krypton_sources = [
  'shaders/flip-h.glsl',
  'shaders/flip-v.glsl',
  '__init__.py',
  'api_client.py',
  'appearance.py',
  'crash_reporting.py',
  'explore_detail_view.py',
  'explore_page.py',
  'history.py',
  'home_page.py',
  'library_page.py',
  'main.py',
  'media_scanner.py',
  'mini_player.py',
  'mpv_gl_area.py',
  'mpv.py',
  'mpris.py',
  'music_page.py',
  'onboarding_view.py',
  'options.py',
  'playlist.py',
  'preferences.py',
  'queue_page.py',
  'save_session.py',
  'settings_page.py',
  'shortcuts.py',
  'storage.py',
  'telegram_mtproto.py',
  'telegram_page.py',
  'ui_helpers.py',
  'utils.py',
  'window.py',
]

install_data(krypton_sources, install_dir: moduledir)

custom_target('build_config',
  output: 'build_config.py',
  command: [
    python.find_installation('python3'),
    meson.project_source_root() / 'gen_build_config.py',
    meson.project_source_root() / '..',
    '@OUTPUT@',
  ],
  build_always_stale: true,
  install: true,
  install_dir: moduledir,
)
