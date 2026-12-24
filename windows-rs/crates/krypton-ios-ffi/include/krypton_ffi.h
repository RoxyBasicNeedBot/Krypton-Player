#ifndef KRYPTON_FFI_H
#define KRYPTON_FFI_H

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/** Returns heap-allocated UTF-8 version string. Free with krypton_ffi_free_string. */
char *krypton_ffi_version(void);

/**
 * Fetches trending TMDB JSON via krypton-net (gateway with direct failover).
 * Returns heap-allocated UTF-8 JSON string or NULL on failure. Free with krypton_ffi_free_string.
 */
char *krypton_ffi_tmdb_trending(const char *gateway_url, const char *client_key);

/**
 * Fetches synced lyrics JSON via krypton-net (LRCLIB + Lyrics.ovh fallback).
 * Returns heap-allocated UTF-8 JSON string or NULL on failure. Free with krypton_ffi_free_string.
 */
char *krypton_ffi_fetch_lyrics(const char *title, const char *artist, double duration_secs);

/**
 * Searches subtitles across Stremio, OpenSubtitles REST, and SubDL via krypton-net.
 * Returns heap-allocated UTF-8 JSON string or NULL on failure. Free with krypton_ffi_free_string.
 */
char *krypton_ffi_search_subtitles(const char *query, const char *imdb_id, const char *language);

/** Releases any string allocated by krypton_ffi_* functions. */
void krypton_ffi_free_string(char *ptr);

#ifdef __cplusplus
}
#endif

#endif
