use std::cmp::Ordering;
use std::collections::{HashMap, HashSet};
use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::time::Duration;

use krypton_core::build_config;
use krypton_core::telemetry::{capture_anyhow, record_breadcrumb, Level};
use reqwest::header::{ACCEPT, CONTENT_TYPE, USER_AGENT};
use serde::de::DeserializeOwned;
use serde::Serialize;
use serde_json::Value;
use tokio::sync::RwLock;

use crate::config::{
    NetworkConfig, GITHUB_RELEASES_ALL_URL, GITHUB_RELEASES_HTML_URL, GITHUB_RELEASES_LATEST_URL,
    GOOGLE_TRANSLATE_BASE, IMDB_SUGGEST_BASE, LRCLIB_API_BASE, LYRICS_OVH_BASE,
    STREMIO_OPENSUBTITLES_BASE, SUBDL_API_BASE,
};
use crate::error::{NetError, Result};
use crate::models::{
    AddChannelRequest, ChannelPostsResponse, ChannelResponse, ChannelStatsResponse,
    ChannelsListResponse, CreateShareRequest, CreateSyncRoomRequest, DeviceSignupRequest,
    DeviceSignupResponse, DeviceStatusResponse, FanartMovieResponse, FanartTvResponse,
    GitHubAssetDto, GitHubReleaseDto, ImdbBoxOffice, ImdbCreditsResponse, ImdbSuggestResponse,
    ImdbTitle, ImdbTitleResponse, LrcLibResponse, LyricLine, LyricsData,
    OpenSubtitlesDownloadRequest, OpenSubtitlesDownloadResponse, OpenSubtitlesSearchResponse,
    ReleaseHighlightInfo, ReleaseInfo, ShareResponse, StremioSubtitleResponse, SubdlSearchResponse,
    SubtitleSearchItem, SyncRoomResponse, TelegramAuthResponse, TelegramUserProfileResponse,
    TelegramVideoDto, TelegramVideoResponse, TmdbCollectionDetails, TmdbMovie, TmdbMovieDetails,
    TmdbPerson, TmdbPersonDetails, TmdbResponse, TmdbSearchResult, TmdbTvSeasonDetails, TmdbTvShow,
    TmdbTvShowDetails,
};

const DEFAULT_TIMEOUT: Duration = Duration::from_secs(30);
const CONNECT_TIMEOUT: Duration = Duration::from_secs(15);
const SUBTITLE_TIMEOUT: Duration = Duration::from_secs(12);
const LYRICS_TIMEOUT: Duration = Duration::from_secs(8);
const BROWSER_UA: &str = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36";

/// Primary async HTTP client for Arch Gateway, TMDB, IMDb, Fanart, Subtitles, Lyrics, and GitHub Updates.
#[derive(Clone)]
pub struct KryptonNetClient {
    http: reqwest::Client,
    config: Arc<RwLock<NetworkConfig>>,
}

impl KryptonNetClient {
    pub fn new(config: NetworkConfig) -> Result<Self> {
        let http = reqwest::Client::builder()
            .connect_timeout(CONNECT_TIMEOUT)
            .timeout(DEFAULT_TIMEOUT)
            .user_agent(config.user_agent.clone())
            .build()?;

        Ok(Self {
            http,
            config: Arc::new(RwLock::new(config)),
        })
    }

    pub fn http_client(&self) -> &reqwest::Client {
        &self.http
    }

    pub async fn current_config(&self) -> NetworkConfig {
        self.config.read().await.clone()
    }

    pub async fn update_approval_token(&self, token: Option<String>) {
        self.config.write().await.set_approval_token(token);
    }

    pub async fn set_gateway_url(&self, gateway_url: Option<&str>) {
        self.config.write().await.set_gateway_url(gateway_url);
    }

    // ── Low-level Gateway Helpers ────────────────────────────────────────────

    async fn gateway_get<T: DeserializeOwned>(
        &self,
        path: &str,
        query: &[(&str, String)],
    ) -> Result<T> {
        let cfg = self.config.read().await.clone();
        let url = cfg
            .gateway_url(path)
            .ok_or(NetError::GatewayNotConfigured)?;
        let resp = self
            .http
            .get(&url)
            .headers(cfg.gateway_headers())
            .query(query)
            .send()
            .await?;
        parse_json_response(resp).await
    }

    async fn gateway_post<B: Serialize, T: DeserializeOwned>(
        &self,
        path: &str,
        query: &[(&str, String)],
        body: &B,
    ) -> Result<T> {
        let cfg = self.config.read().await.clone();
        let url = cfg
            .gateway_url(path)
            .ok_or(NetError::GatewayNotConfigured)?;
        let resp = self
            .http
            .post(&url)
            .headers(cfg.gateway_headers())
            .query(query)
            .json(body)
            .send()
            .await?;
        parse_json_response(resp).await
    }

    async fn gateway_post_empty(
        &self,
        path: &str,
        query: &[(&str, String)],
    ) -> Result<()> {
        let cfg = self.config.read().await.clone();
        let url = cfg
            .gateway_url(path)
            .ok_or(NetError::GatewayNotConfigured)?;
        let resp = self
            .http
            .post(&url)
            .headers(cfg.gateway_headers())
            .query(query)
            .send()
            .await?;
        ensure_success(resp).await
    }

    async fn gateway_delete(&self, path: &str, query: &[(&str, String)]) -> Result<()> {
        let cfg = self.config.read().await.clone();
        let url = cfg
            .gateway_url(path)
            .ok_or(NetError::GatewayNotConfigured)?;
        let resp = self
            .http
            .delete(&url)
            .headers(cfg.gateway_headers())
            .query(query)
            .send()
            .await?;
        ensure_success(resp).await
    }

    // ── Gateway Telegram & Cloud APIs ────────────────────────────────────────

    pub async fn signup_device(
        &self,
        brand: &str,
        model: &str,
        os_version: &str,
    ) -> Result<DeviceSignupResponse> {
        let device_id = self.config.read().await.device_id.clone();
        let body = DeviceSignupRequest {
            device_id,
            brand: brand.to_string(),
            model: model.to_string(),
            android_version: os_version.to_string(),
        };
        self.gateway_post("api/auth/signup", &[], &body).await
    }

    pub async fn get_device_status(&self, device_id: &str) -> Result<DeviceStatusResponse> {
        self.gateway_get(
            "api/auth/device-status",
            &[("device_id", device_id.to_string())],
        )
        .await
    }

    pub async fn verify_telegram_auth(&self, token: &str) -> Result<TelegramAuthResponse> {
        self.gateway_get("api/auth/verify", &[("token", token.to_string())])
            .await
    }

    pub async fn get_user_profile(&self, token: &str) -> Result<TelegramUserProfileResponse> {
        self.gateway_get("api/user/profile", &[("token", token.to_string())])
            .await
    }

    pub async fn get_videos(&self, token: &str) -> Result<Vec<TelegramVideoDto>> {
        let resp: TelegramVideoResponse = self
            .gateway_get("api/videos", &[("token", token.to_string())])
            .await?;
        Ok(resp.videos)
    }

    pub async fn delete_video(&self, db_id: &str, token: &str) -> Result<()> {
        self.gateway_delete(
            &format!("api/videos/{}", urlencoding::encode(db_id)),
            &[("token", token.to_string())],
        )
        .await
    }

    pub async fn add_channel(&self, token: &str, username: &str) -> Result<ChannelResponse> {
        self.gateway_post(
            "api/channels/add",
            &[("token", token.to_string())],
            &AddChannelRequest {
                username: username.to_string(),
            },
        )
        .await
    }

    pub async fn get_channels(&self, token: &str) -> Result<Vec<ChannelResponse>> {
        let resp: ChannelsListResponse = self
            .gateway_get("api/channels", &[("token", token.to_string())])
            .await?;
        Ok(resp.channels)
    }

    pub async fn delete_channel(&self, channel_id: i64, token: &str) -> Result<()> {
        self.gateway_delete(
            &format!("api/channels/{channel_id}"),
            &[("token", token.to_string())],
        )
        .await
    }

    pub async fn get_channel_videos(
        &self,
        channel_id: i64,
        token: &str,
        skip: u32,
        limit: u32,
        query: Option<&str>,
    ) -> Result<Vec<TelegramVideoDto>> {
        let mut params = vec![
            ("token", token.to_string()),
            ("skip", skip.to_string()),
            ("limit", limit.to_string()),
        ];
        if let Some(q) = query.map(str::trim).filter(|s| !s.is_empty()) {
            params.push(("q", q.to_string()));
        }
        let resp: TelegramVideoResponse = self
            .gateway_get(&format!("api/channels/{channel_id}/videos"), &params)
            .await?;
        Ok(resp.videos)
    }

    pub async fn get_channel_posts(
        &self,
        channel_id: i64,
        token: &str,
        skip: u32,
        limit: u32,
        search_query: Option<&str>,
        post_type: Option<&str>,
    ) -> Result<ChannelPostsResponse> {
        let mut params = vec![
            ("token", token.to_string()),
            ("skip", skip.to_string()),
            ("limit", limit.to_string()),
        ];
        if let Some(q) = search_query.map(str::trim).filter(|s| !s.is_empty()) {
            params.push(("q", q.to_string()));
        }
        if let Some(pt) = post_type.map(str::trim).filter(|s| !s.is_empty()) {
            params.push(("type", pt.to_string()));
        }
        self.gateway_get(&format!("api/channels/{channel_id}/posts"), &params)
            .await
    }

    pub async fn get_channel_stats(
        &self,
        channel_id: i64,
        token: &str,
    ) -> Result<ChannelStatsResponse> {
        self.gateway_get(
            &format!("api/channels/{channel_id}/stats"),
            &[("token", token.to_string())],
        )
        .await
    }

    pub async fn refresh_channel(&self, channel_id: i64, token: &str) -> Result<()> {
        self.gateway_post_empty(
            &format!("api/channels/{channel_id}/refresh"),
            &[("token", token.to_string())],
        )
        .await
    }

    pub async fn create_share(
        &self,
        token: &str,
        file_id: &str,
        duration_hours: i32,
    ) -> Result<ShareResponse> {
        self.gateway_post(
            "api/share/create",
            &[("token", token.to_string())],
            &CreateShareRequest {
                file_id: file_id.to_string(),
                duration_hours,
            },
        )
        .await
    }

    pub async fn create_sync_room(
        &self,
        token: &str,
        file_id: &str,
    ) -> Result<SyncRoomResponse> {
        self.gateway_post(
            "api/sync/create",
            &[("token", token.to_string())],
            &CreateSyncRoomRequest {
                file_id: file_id.to_string(),
            },
        )
        .await
    }

    pub async fn join_sync_room(&self, room_id: &str, token: &str) -> Result<SyncRoomResponse> {
        self.gateway_get(
            &format!("api/sync/join/{}", urlencoding::encode(room_id)),
            &[("token", token.to_string())],
        )
        .await
    }

    // ── Explore / Metadata APIs (Gateway -> Official Host Failover) ──────────

    async fn tmdb_get<T: DeserializeOwned>(
        &self,
        path: &str,
        query: &[(&str, String)],
    ) -> Result<T> {
        let cfg = self.config.read().await.clone();
        let mut gateway_err: Option<NetError> = None;

        if let Some(gw_url) = cfg.tmdb_gateway_url(path) {
            match self
                .http
                .get(&gw_url)
                .headers(cfg.gateway_headers())
                .query(query)
                .send()
                .await
            {
                Ok(resp) => match parse_json_response::<T>(resp).await {
                    Ok(parsed) => return Ok(parsed),
                    Err(e) => {
                        tracing::warn!("TMDB gateway request failed for {path}: {e}");
                        record_breadcrumb("net", "TMDB gateway failed; falling back to api.themoviedb.org", Level::Warning, None);
                        gateway_err = Some(e);
                    }
                },
                Err(e) => {
                    tracing::warn!("TMDB gateway transport failed for {path}: {e}");
                    record_breadcrumb("net", "TMDB gateway transport error; falling back to api.themoviedb.org", Level::Warning, None);
                    gateway_err = Some(NetError::Transport(e));
                }
            }
        }

        if cfg.tmdb_api_key.is_empty() {
            return Err(gateway_err.unwrap_or(NetError::MissingApiKey("TMDB_API_KEY")));
        }

        let mut direct_query: Vec<(&str, String)> = query
            .iter()
            .filter(|(k, _)| *k != "api_key")
            .cloned()
            .collect();
        direct_query.push(("api_key", cfg.tmdb_api_key.clone()));

        let resp = self
            .http
            .get(cfg.tmdb_direct_url(path))
            .header(USER_AGENT, &cfg.user_agent)
            .query(&direct_query)
            .send()
            .await?;
        parse_json_response(resp).await
    }

    async fn imdb_get<T: DeserializeOwned>(
        &self,
        path: &str,
        query: &[(&str, String)],
    ) -> Result<T> {
        let cfg = self.config.read().await.clone();

        if let Some(gw_url) = cfg.imdb_gateway_url(path) {
            match self
                .http
                .get(&gw_url)
                .headers(cfg.gateway_headers())
                .query(query)
                .send()
                .await
            {
                Ok(resp) => match parse_json_response::<T>(resp).await {
                    Ok(parsed) => return Ok(parsed),
                    Err(e) => {
                        tracing::warn!("IMDb gateway failed for {path}: {e}");
                        record_breadcrumb("net", "IMDb gateway failed; falling back to api.imdbapi.dev", Level::Warning, None);
                    }
                },
                Err(e) => {
                    tracing::warn!("IMDb gateway transport failed for {path}: {e}");
                    record_breadcrumb("net", "IMDb gateway transport error; falling back to api.imdbapi.dev", Level::Warning, None);
                }
            }
        }

        let resp = self
            .http
            .get(cfg.imdb_direct_url(path))
            .header(USER_AGENT, &cfg.user_agent)
            .query(query)
            .send()
            .await?;
        parse_json_response(resp).await
    }

    async fn fanart_get<T: DeserializeOwned>(&self, path: &str) -> Result<T> {
        let cfg = self.config.read().await.clone();
        let mut gateway_err: Option<NetError> = None;

        if let Some(gw_url) = cfg.fanart_gateway_url(path) {
            match self
                .http
                .get(&gw_url)
                .headers(cfg.gateway_headers())
                .send()
                .await
            {
                Ok(resp) => match parse_json_response::<T>(resp).await {
                    Ok(parsed) => return Ok(parsed),
                    Err(e) => {
                        tracing::warn!("Fanart gateway failed for {path}: {e}");
                        record_breadcrumb("net", "Fanart gateway failed; falling back to webservice.fanart.tv", Level::Warning, None);
                        gateway_err = Some(e);
                    }
                },
                Err(e) => {
                    tracing::warn!("Fanart gateway transport failed for {path}: {e}");
                    gateway_err = Some(NetError::Transport(e));
                }
            }
        }

        if cfg.fanart_api_key.is_empty() {
            return Err(gateway_err.unwrap_or(NetError::MissingApiKey("FANART_API_KEY")));
        }

        let resp = self
            .http
            .get(cfg.fanart_direct_url(path))
            .header(USER_AGENT, &cfg.user_agent)
            .query(&[("api_key", cfg.fanart_api_key.as_str())])
            .send()
            .await?;
        parse_json_response(resp).await
    }

    /// `media_type`: `"all"`, `"movie"`, or `"tv"`.
    pub async fn tmdb_trending(
        &self,
        media_type: &str,
        page: u32,
    ) -> Result<TmdbResponse<TmdbSearchResult>> {
        let clean_type = match media_type.trim() {
            "movie" | "tv" | "person" => media_type.trim(),
            _ => "all",
        };
        self.tmdb_get(
            &format!("trending/{clean_type}/week"),
            &[
                ("page", page.max(1).to_string()),
                ("language", "en-US".to_string()),
            ],
        )
        .await
    }

    pub async fn tmdb_trending_movies(&self, page: u32) -> Result<TmdbResponse<TmdbMovie>> {
        self.tmdb_get(
            "trending/movie/week",
            &[
                ("page", page.max(1).to_string()),
                ("language", "en-US".to_string()),
            ],
        )
        .await
    }

    pub async fn tmdb_trending_tv(&self, page: u32) -> Result<TmdbResponse<TmdbTvShow>> {
        self.tmdb_get(
            "trending/tv/week",
            &[
                ("page", page.max(1).to_string()),
                ("language", "en-US".to_string()),
            ],
        )
        .await
    }

    pub async fn tmdb_popular_movies(&self, page: u32) -> Result<TmdbResponse<TmdbMovie>> {
        self.tmdb_get(
            "movie/popular",
            &[
                ("page", page.max(1).to_string()),
                ("language", "en-US".to_string()),
            ],
        )
        .await
    }

    pub async fn tmdb_popular_tv(&self, page: u32) -> Result<TmdbResponse<TmdbTvShow>> {
        self.tmdb_get(
            "tv/popular",
            &[
                ("page", page.max(1).to_string()),
                ("language", "en-US".to_string()),
            ],
        )
        .await
    }

    pub async fn tmdb_upcoming_movies(&self, page: u32) -> Result<TmdbResponse<TmdbMovie>> {
        self.tmdb_get(
            "movie/upcoming",
            &[
                ("page", page.max(1).to_string()),
                ("language", "en-US".to_string()),
            ],
        )
        .await
    }

    pub async fn tmdb_top_rated_movies(&self, page: u32) -> Result<TmdbResponse<TmdbMovie>> {
        self.tmdb_get(
            "movie/top_rated",
            &[
                ("page", page.max(1).to_string()),
                ("language", "en-US".to_string()),
            ],
        )
        .await
    }

    pub async fn tmdb_top_rated_tv(&self, page: u32) -> Result<TmdbResponse<TmdbTvShow>> {
        self.tmdb_get(
            "tv/top_rated",
            &[
                ("page", page.max(1).to_string()),
                ("language", "en-US".to_string()),
            ],
        )
        .await
    }

    pub async fn tmdb_popular_people(&self, page: u32) -> Result<TmdbResponse<TmdbPerson>> {
        self.tmdb_get(
            "person/popular",
            &[
                ("page", page.max(1).to_string()),
                ("language", "en-US".to_string()),
            ],
        )
        .await
    }

    pub async fn tmdb_discover(
        &self,
        genre_id: &str,
        sort_by: &str,
        min_votes: u32,
        page: u32,
    ) -> Result<TmdbResponse<TmdbMovie>> {
        let mut query = vec![
            (
                "sort_by",
                if sort_by.trim().is_empty() {
                    "popularity.desc".to_string()
                } else {
                    sort_by.trim().to_string()
                },
            ),
            ("vote_count.gte", min_votes.to_string()),
            ("page", page.max(1).to_string()),
            ("language", "en-US".to_string()),
        ];
        if !genre_id.trim().is_empty() {
            query.push(("with_genres", genre_id.trim().to_string()));
        }
        self.tmdb_get("discover/movie", &query).await
    }

    pub async fn tmdb_search_multi(
        &self,
        query: &str,
        page: u32,
    ) -> Result<TmdbResponse<TmdbSearchResult>> {
        self.tmdb_get(
            "search/multi",
            &[
                ("query", query.to_string()),
                ("page", page.max(1).to_string()),
                ("language", "en-US".to_string()),
            ],
        )
        .await
    }

    pub async fn tmdb_movie_details(&self, movie_id: i32) -> Result<TmdbMovieDetails> {
        self.tmdb_get(
            &format!("movie/{movie_id}"),
            &[
                (
                    "append_to_response",
                    "credits,videos,images,release_dates,similar,recommendations,reviews,watch/providers,alternative_titles,external_ids".to_string(),
                ),
                ("language", "en-US".to_string()),
                ("include_image_language", "en,null".to_string()),
            ],
        )
        .await
    }

    pub async fn tmdb_tv_details(&self, tv_id: i32) -> Result<TmdbTvShowDetails> {
        self.tmdb_get(
            &format!("tv/{tv_id}"),
            &[
                (
                    "append_to_response",
                    "credits,videos,images,content_ratings,similar,recommendations,reviews,watch/providers,alternative_titles,external_ids".to_string(),
                ),
                ("language", "en-US".to_string()),
                ("include_image_language", "en,null".to_string()),
            ],
        )
        .await
    }

    pub async fn tmdb_tv_season(
        &self,
        tv_id: i32,
        season_number: i32,
    ) -> Result<TmdbTvSeasonDetails> {
        self.tmdb_get(
            &format!("tv/{tv_id}/season/{season_number}"),
            &[("language", "en-US".to_string())],
        )
        .await
    }

    pub async fn tmdb_person_details(&self, person_id: i32) -> Result<TmdbPersonDetails> {
        self.tmdb_get(
            &format!("person/{person_id}"),
            &[
                ("append_to_response", "movie_credits,tv_credits".to_string()),
                ("language", "en-US".to_string()),
            ],
        )
        .await
    }

    pub async fn tmdb_collection_details(&self, collection_id: i32) -> Result<TmdbCollectionDetails> {
        self.tmdb_get(
            &format!("collection/{collection_id}"),
            &[("language", "en-US".to_string())],
        )
        .await
    }

    pub async fn fanart_movie(&self, id: &str) -> Result<FanartMovieResponse> {
        self.fanart_get(&format!("movies/{}", urlencoding::encode(id)))
            .await
    }

    pub async fn fanart_tv(&self, id: &str) -> Result<FanartTvResponse> {
        self.fanart_get(&format!("tv/{}", urlencoding::encode(id)))
            .await
    }

    pub async fn imdb_title(&self, imdb_id: &str) -> Result<ImdbTitle> {
        self.imdb_get(&format!("titles/{}", urlencoding::encode(imdb_id)), &[])
            .await
    }

    pub async fn imdb_box_office(&self, imdb_id: &str) -> Result<ImdbBoxOffice> {
        self.imdb_get(
            &format!("titles/{}/boxOffice", urlencoding::encode(imdb_id)),
            &[],
        )
        .await
    }

    pub async fn imdb_credits(
        &self,
        imdb_id: &str,
        page_size: u32,
        page_token: Option<&str>,
    ) -> Result<ImdbCreditsResponse> {
        let mut query = vec![("pageSize", page_size.clamp(1, 50).to_string())];
        if let Some(tok) = page_token.filter(|s| !s.is_empty()) {
            query.push(("pageToken", tok.to_string()));
        }
        self.imdb_get(
            &format!("titles/{}/credits", urlencoding::encode(imdb_id)),
            &query,
        )
        .await
    }

    pub async fn imdb_search_titles(&self, query: &str, limit: u32) -> Result<ImdbTitleResponse> {
        self.imdb_get(
            "search/titles",
            &[
                ("query", query.to_string()),
                ("limit", limit.clamp(1, 50).to_string()),
            ],
        )
        .await
    }

    // ── Subtitles (OpenSubtitles REST + Stremio + SubDL) & Google Translate ──

    pub async fn search_subtitles(
        &self,
        raw_query: &str,
        languages: Option<&str>,
    ) -> Result<Vec<SubtitleSearchItem>> {
        let clean = clean_media_search_query(raw_query);
        let query_to_use = if clean.is_empty() {
            raw_query.trim().to_string()
        } else {
            clean
        };
        if query_to_use.is_empty() {
            return Ok(Vec::new());
        }

        let (stremio_res, os_res, subdl_res) = tokio::join!(
            self.search_stremio_subtitles(raw_query, &query_to_use, languages),
            self.search_opensubtitles_rest(&query_to_use, languages),
            self.search_subdl(&query_to_use, languages),
        );

        let mut combined = Vec::new();
        combined.extend(stremio_res);
        combined.extend(os_res);
        combined.extend(subdl_res);

        let mut seen = HashSet::new();
        combined.retain(|item| {
            let key = format!("{}_{}", item.language_code, item.download_url);
            seen.insert(key)
        });
        combined.sort_by(|a, b| {
            b.rating
                .partial_cmp(&a.rating)
                .unwrap_or(Ordering::Equal)
                .then_with(|| b.download_count.cmp(&a.download_count))
        });
        Ok(combined)
    }

    async fn search_stremio_subtitles(
        &self,
        raw_query: &str,
        clean_query: &str,
        languages: Option<&str>,
    ) -> Vec<SubtitleSearchItem> {
        let (season, episode) = extract_season_episode(raw_query);
        let title_for_imdb = strip_episode_markers(clean_query);
        let q1 = to_imdb_suggest_slug(&title_for_imdb);
        let q2 = to_imdb_suggest_slug(clean_query);
        let mut candidates = Vec::new();
        if !q1.is_empty() {
            candidates.push(q1);
        }
        if !q2.is_empty() && !candidates.contains(&q2) {
            candidates.push(q2);
        }

        let mut imdb_id: Option<String> = None;
        let mut matched_title: Option<String> = None;
        let mut matched_type: Option<String> = None;
        let mut matched_year: Option<i32> = None;

        for q in candidates {
            let url = format!("{IMDB_SUGGEST_BASE}suggestion/x/{q}.json");
            let resp = self
                .http
                .get(&url)
                .timeout(SUBTITLE_TIMEOUT)
                .header(USER_AGENT, BROWSER_UA)
                .send()
                .await;
            if let Ok(r) = resp {
                if let Ok(suggest) = parse_json_response::<ImdbSuggestResponse>(r).await {
                    if let Some(first) = suggest.d.and_then(|v| v.into_iter().next()) {
                        if let Some(id) = first.id.filter(|s| !s.is_empty()) {
                            imdb_id = Some(id);
                            matched_title = first.l;
                            matched_type = first.q;
                            matched_year = first.y;
                            break;
                        }
                    }
                }
            }
        }

        let Some(imdb_id) = imdb_id else {
            return Vec::new();
        };

        let is_tv = matches!(
            matched_type.as_deref(),
            Some("TV series" | "TV mini-series" | "TV short" | "tvSeries" | "tvMiniSeries")
        ) || season.is_some()
            || episode.is_some();

        let mut subs = Vec::new();
        if is_tv {
            let s = season.unwrap_or(1);
            let e = episode.unwrap_or(1);
            let url = format!(
                "{STREMIO_OPENSUBTITLES_BASE}subtitles/series/{imdb_id}:{s}:{e}.json"
            );
            if let Ok(r) = self.http.get(&url).timeout(SUBTITLE_TIMEOUT).send().await {
                if let Ok(parsed) = parse_json_response::<StremioSubtitleResponse>(r).await {
                    subs = parsed.subtitles.unwrap_or_default();
                }
            }
        }
        if subs.is_empty() {
            let url = format!("{STREMIO_OPENSUBTITLES_BASE}subtitles/movie/{imdb_id}.json");
            if let Ok(r) = self.http.get(&url).timeout(SUBTITLE_TIMEOUT).send().await {
                if let Ok(parsed) = parse_json_response::<StremioSubtitleResponse>(r).await {
                    subs = parsed.subtitles.unwrap_or_default();
                }
            }
        }

        let title_label = matched_title.unwrap_or_else(|| clean_query.to_string());
        let lang_filters: Option<Vec<String>> = languages.map(|ls| {
            ls.split(',')
                .map(|s| s.trim().to_ascii_lowercase())
                .filter(|s| !s.is_empty())
                .collect()
        });

        subs.into_iter()
            .filter_map(|sub| {
                let url = sub.url?;
                let raw_lang = sub.lang.unwrap_or_else(|| "eng".to_string());
                let (lang_name, lang_code) = map_language_code(&raw_lang);
                if let Some(ref allowed) = lang_filters {
                    let raw_lower = raw_lang.to_ascii_lowercase();
                    if !allowed
                        .iter()
                        .any(|a| a == &lang_code || a == &raw_lower)
                    {
                        return None;
                    }
                }
                let release = if is_tv {
                    format!(
                        "{title_label} S{}E{}",
                        season.unwrap_or(1),
                        episode.unwrap_or(1)
                    )
                } else if let Some(y) = matched_year {
                    format!("{title_label} ({y})")
                } else {
                    title_label.clone()
                };
                let id_tail = sub
                    .id
                    .unwrap_or_else(|| format!("{:x}", stable_str_hash(&url)));
                Some(SubtitleSearchItem {
                    id: format!("stremio_{id_tail}"),
                    title: title_label.clone(),
                    language: lang_name,
                    language_code: lang_code,
                    release,
                    download_count: 500,
                    rating: 4.8,
                    download_url: url,
                    source: "OpenSubtitles (Stremio)".to_string(),
                    is_hearing_impaired: false,
                    format: sub.format.unwrap_or_else(|| "srt".to_string()),
                })
            })
            .collect()
    }

    async fn search_opensubtitles_rest(
        &self,
        query: &str,
        languages: Option<&str>,
    ) -> Vec<SubtitleSearchItem> {
        let cfg = self.config.read().await.clone();
        let mut params = vec![("query", query.to_string())];
        if let Some(langs) = languages.map(str::trim).filter(|s| !s.is_empty()) {
            params.push(("languages", langs.to_string()));
        }

        let mut parsed: Option<OpenSubtitlesSearchResponse> = None;

        if let Some(gw_url) = cfg.opensubtitles_gateway_url("subtitles") {
            if let Ok(resp) = self
                .http
                .get(&gw_url)
                .timeout(SUBTITLE_TIMEOUT)
                .headers(cfg.gateway_headers())
                .query(&params)
                .send()
                .await
            {
                if let Ok(ok) = parse_json_response::<OpenSubtitlesSearchResponse>(resp).await {
                    parsed = Some(ok);
                }
            }
        }

        if parsed.is_none() && !cfg.opensubtitles_api_key.is_empty() {
            if let Ok(resp) = self
                .http
                .get(cfg.opensubtitles_direct_url("subtitles"))
                .timeout(SUBTITLE_TIMEOUT)
                .header("Api-Key", &cfg.opensubtitles_api_key)
                .header(USER_AGENT, "KryptonPlayer v1.0")
                .query(&params)
                .send()
                .await
            {
                if let Ok(ok) = parse_json_response::<OpenSubtitlesSearchResponse>(resp).await {
                    parsed = Some(ok);
                }
            }
        }

        let Some(resp) = parsed else {
            return Vec::new();
        };

        resp.data
            .unwrap_or_default()
            .into_iter()
            .filter_map(|item| {
                let attr = item.attributes?;
                let file = attr.files.and_then(|v| v.into_iter().next())?;
                let file_id = file.file_id?;
                let raw_lang = attr.language.unwrap_or_else(|| "en".to_string());
                let (language, language_code) = map_language_code(&raw_lang);
                let title = attr
                    .feature_details
                    .and_then(|f| f.title.or(f.movie_name))
                    .or_else(|| attr.release.clone())
                    .or_else(|| file.file_name.clone())
                    .unwrap_or_else(|| query.to_string());
                let release = attr
                    .release
                    .or(file.file_name)
                    .unwrap_or_else(|| "WebRip".to_string());
                Some(SubtitleSearchItem {
                    id: format!("os_{file_id}"),
                    title,
                    language,
                    language_code,
                    release,
                    download_count: attr.download_count.unwrap_or(0),
                    rating: attr.ratings.unwrap_or(0.0),
                    download_url: file_id.to_string(),
                    source: "OpenSubtitles".to_string(),
                    is_hearing_impaired: attr.hearing_impaired.unwrap_or(false),
                    format: "srt".to_string(),
                })
            })
            .collect()
    }

    async fn search_subdl(&self, query: &str, languages: Option<&str>) -> Vec<SubtitleSearchItem> {
        let mut params = vec![
            ("film_name", query.to_string()),
            ("type", "all".to_string()),
        ];
        if let Some(langs) = languages.map(str::trim).filter(|s| !s.is_empty()) {
            params.push(("languages", langs.to_string()));
        }
        let url = format!("{SUBDL_API_BASE}subtitles");
        let resp = match self
            .http
            .get(&url)
            .timeout(SUBTITLE_TIMEOUT)
            .query(&params)
            .send()
            .await
        {
            Ok(r) => r,
            Err(_) => return Vec::new(),
        };
        let Ok(parsed) = parse_json_response::<SubdlSearchResponse>(resp).await else {
            return Vec::new();
        };

        parsed
            .subtitles
            .unwrap_or_default()
            .into_iter()
            .enumerate()
            .filter_map(|(idx, item)| {
                let raw_url = item.url.filter(|s| !s.trim().is_empty())?;
                let raw_lang = item.lang.unwrap_or_else(|| "English".to_string());
                let (language, language_code) = map_language_code(&raw_lang);
                let download_url = if raw_url.starts_with("http://") || raw_url.starts_with("https://")
                {
                    raw_url
                } else {
                    format!("https://dl.subdl.com{raw_url}")
                };
                let release_name = item
                    .release_name
                    .unwrap_or_else(|| "Standard Release".to_string());
                let title = item.name.unwrap_or_else(|| release_name.clone());
                Some(SubtitleSearchItem {
                    id: format!("subdl_{idx}_{:x}", stable_str_hash(&release_name)),
                    title,
                    language,
                    language_code,
                    release: release_name,
                    download_count: 100,
                    rating: 4.5,
                    download_url,
                    source: "SubDL".to_string(),
                    is_hearing_impaired: item.hi.unwrap_or(false),
                    format: "srt".to_string(),
                })
            })
            .collect()
    }

    /// Resolves download URL if needed and downloads subtitle bytes (rejecting HTML error pages).
    pub async fn download_subtitle(&self, item: &SubtitleSearchItem) -> Result<Vec<u8>> {
        let mut target_url = item.download_url.trim().to_string();
        if target_url.is_empty() {
            return Err(NetError::InvalidUrl("Empty subtitle download URL".to_string()));
        }

        if !target_url.starts_with("http://") && !target_url.starts_with("https://") {
            let file_id: i64 = target_url.parse().map_err(|_| {
                NetError::InvalidUrl(format!("Invalid subtitle file_id: {target_url}"))
            })?;
            target_url = self.resolve_opensubtitles_download_link(file_id).await?;
        }

        let resp = self
            .http
            .get(&target_url)
            .timeout(Duration::from_secs(20))
            .header(USER_AGENT, BROWSER_UA)
            .header(ACCEPT, "*/*")
            .send()
            .await?;

        if !resp.status().is_success() {
            let status = resp.status().as_u16();
            let body = resp.text().await.unwrap_or_default();
            return Err(NetError::HttpStatus { status, body });
        }

        let raw_bytes = resp.bytes().await?.to_vec();
        if raw_bytes.is_empty() {
            return Err(NetError::Other("Downloaded subtitle payload was empty".to_string()));
        }

        let head_str = String::from_utf8_lossy(&raw_bytes[..raw_bytes.len().min(256)])
            .to_ascii_lowercase();
        if head_str.contains("<!doctype html")
            || head_str.contains("<html")
            || head_str.contains("<title>access denied")
        {
            return Err(NetError::Other(
                "Received HTML challenge/error page instead of subtitle content".to_string(),
            ));
        }

        // If response is an uncompressed (STORED) ZIP archive, extract first subtitle entry.
        if raw_bytes.len() >= 30 && &raw_bytes[0..4] == b"PK\x03\x04" {
            if let Some(extracted) = extract_stored_zip_subtitle(&raw_bytes) {
                return Ok(extracted);
            }
        }

        Ok(raw_bytes)
    }

    pub async fn download_subtitle_to_file(
        &self,
        item: &SubtitleSearchItem,
        target_dir: &Path,
    ) -> Result<PathBuf> {
        tokio::fs::create_dir_all(target_dir)
            .await
            .map_err(|e| NetError::Other(format!("Failed to create subtitle dir: {e}")))?;
        let ext = if item.format.trim().is_empty() {
            "srt"
        } else {
            item.format.trim()
        };
        let safe_id: String = item
            .id
            .chars()
            .map(|c| if c.is_ascii_alphanumeric() || c == '_' { c } else { '_' })
            .collect();
        let target_path = target_dir.join(format!("{safe_id}.{ext}"));
        let bytes = self.download_subtitle(item).await?;
        tokio::fs::write(&target_path, &bytes)
            .await
            .map_err(|e| NetError::Other(format!("Failed to write subtitle file: {e}")))?;
        Ok(target_path)
    }

    async fn resolve_opensubtitles_download_link(&self, file_id: i64) -> Result<String> {
        let cfg = self.config.read().await.clone();
        let req_body = OpenSubtitlesDownloadRequest {
            file_id,
            sub_format: "srt".to_string(),
        };

        if let Some(gw_url) = cfg.opensubtitles_gateway_url("download") {
            if let Ok(resp) = self
                .http
                .post(&gw_url)
                .timeout(SUBTITLE_TIMEOUT)
                .headers(cfg.gateway_headers())
                .json(&req_body)
                .send()
                .await
            {
                if let Ok(ok) = parse_json_response::<OpenSubtitlesDownloadResponse>(resp).await {
                    if let Some(link) = ok.link.filter(|l| !l.trim().is_empty()) {
                        return Ok(link);
                    }
                }
            }
        }

        if cfg.opensubtitles_api_key.is_empty() {
            return Err(NetError::MissingApiKey("OPENSUBTITLES_API_KEY"));
        }

        let resp = self
            .http
            .post(cfg.opensubtitles_direct_url("download"))
            .timeout(SUBTITLE_TIMEOUT)
            .header("Api-Key", &cfg.opensubtitles_api_key)
            .header(USER_AGENT, "KryptonPlayer v1.0")
            .header(CONTENT_TYPE, "application/json")
            .json(&req_body)
            .send()
            .await?;

        let parsed: OpenSubtitlesDownloadResponse = parse_json_response(resp).await?;
        parsed
            .link
            .filter(|l| !l.trim().is_empty())
            .ok_or_else(|| {
                NetError::Other(
                    parsed
                        .message
                        .unwrap_or_else(|| "OpenSubtitles returned empty download link".to_string()),
                )
            })
    }

    /// Translates subtitle cue lines via Google Translate (`clients5.google.com`) in batches of 25.
    pub async fn translate_subtitle_lines(
        &self,
        lines: &[String],
        source_lang: Option<&str>,
        target_lang: &str,
    ) -> Result<Vec<String>> {
        if lines.is_empty() {
            return Ok(Vec::new());
        }
        let src = source_lang
            .map(str::trim)
            .filter(|s| !s.is_empty() && *s != "und")
            .unwrap_or("auto");
        let dst = target_lang.trim();
        let delimiter = "\n~@@~\n";
        let mut translated = Vec::with_capacity(lines.len());

        for chunk in lines.chunks(25) {
            let combined = chunk.join(delimiter);
            if let Ok(batch_out) = self.translate_raw_text(&combined, src, dst).await {
                let parts: Vec<String> = batch_out
                    .split("~@@~")
                    .map(|p| p.trim().to_string())
                    .collect();
                if parts.len() == chunk.len() {
                    for (idx, part) in parts.into_iter().enumerate() {
                        if part.is_empty() {
                            translated.push(chunk[idx].clone());
                        } else {
                            translated.push(part);
                        }
                    }
                    continue;
                }
            }

            // Fallback line-by-line if delimiter split count diverged
            for line in chunk {
                if line.trim().is_empty() {
                    translated.push(line.clone());
                    continue;
                }
                match self.translate_raw_text(line, src, dst).await {
                    Ok(t) if !t.trim().is_empty() => translated.push(t),
                    _ => translated.push(line.clone()),
                }
            }
        }

        Ok(translated)
    }

    async fn translate_raw_text(&self, text: &str, src: &str, dst: &str) -> Result<String> {
        let url = format!(
            "{GOOGLE_TRANSLATE_BASE}?client=dict-chrome-ex&sl={}&tl={}&q={}",
            urlencoding::encode(src),
            urlencoding::encode(dst),
            urlencoding::encode(text),
        );
        let resp = self
            .http
            .get(&url)
            .timeout(Duration::from_secs(10))
            .header(USER_AGENT, BROWSER_UA)
            .send()
            .await?;

        if !resp.status().is_success() {
            let status = resp.status().as_u16();
            let body = resp.text().await.unwrap_or_default();
            return Err(NetError::HttpStatus { status, body });
        }

        let body = resp.text().await?;
        Ok(extract_chrome_translate_text(&body))
    }

    /// Fetches synced lyrics from LRCLib (`lrclib.net/api`) with `Lyrics.ovh` fallback.
    pub async fn fetch_synced_lyrics(
        &self,
        raw_title: &str,
        artist: Option<&str>,
        duration_secs: Option<u32>,
    ) -> Result<LyricsData> {
        let clean_title = clean_song_title(raw_title);
        let candidates = generate_lyric_candidates(&clean_title, artist);

        for (track, art) in &candidates {
            if let Some(data) = self
                .fetch_from_lrclib(track, art.as_deref(), duration_secs)
                .await
            {
                return Ok(data);
            }
        }

        for (track, art) in &candidates {
            if let Some(artist_name) = art.as_deref() {
                if let Some(data) = self.fetch_from_lyrics_ovh(artist_name, track).await {
                    return Ok(data);
                }
            }
        }

        Err(NetError::Other(format!(
            "No lyrics found for '{raw_title}'"
        )))
    }

    async fn fetch_from_lrclib(
        &self,
        track_name: &str,
        artist_name: Option<&str>,
        duration_secs: Option<u32>,
    ) -> Option<LyricsData> {
        let ua = format!(
            "KryptonPlayer/{} (https://github.com/RoxyBasicNeedBot/Krypton-Player)",
            build_config::APP_VERSION_NAME
        );

        if let Some(artist) = artist_name.filter(|s| !s.trim().is_empty()) {
            let mut query = vec![
                ("track_name", track_name.to_string()),
                ("artist_name", artist.to_string()),
            ];
            if let Some(dur) = duration_secs {
                query.push(("duration", dur.to_string()));
            }
            if let Ok(resp) = self
                .http
                .get(format!("{LRCLIB_API_BASE}/get"))
                .timeout(LYRICS_TIMEOUT)
                .header(USER_AGENT, &ua)
                .query(&query)
                .send()
                .await
            {
                if resp.status().is_success() {
                    if let Ok(item) = resp.json::<LrcLibResponse>().await {
                        if let Some(data) = lrclib_to_data(item, track_name, artist_name) {
                            return Some(data);
                        }
                    }
                }
            }
        }

        let search_query = if let Some(artist) = artist_name.filter(|s| !s.trim().is_empty()) {
            vec![
                ("track_name", track_name.to_string()),
                ("artist_name", artist.to_string()),
            ]
        } else {
            vec![("q", track_name.to_string())]
        };

        let resp = self
            .http
            .get(format!("{LRCLIB_API_BASE}/search"))
            .timeout(LYRICS_TIMEOUT)
            .header(USER_AGENT, &ua)
            .query(&search_query)
            .send()
            .await
            .ok()?;
        if !resp.status().is_success() {
            return None;
        }
        let items = resp.json::<Vec<LrcLibResponse>>().await.ok()?;
        let best = items
            .iter()
            .find(|i| i.synced_lyrics.as_deref().is_some_and(|s| !s.trim().is_empty()))
            .or_else(|| {
                items
                    .iter()
                    .find(|i| i.plain_lyrics.as_deref().is_some_and(|s| !s.trim().is_empty()))
            })?
            .clone();

        lrclib_to_data(best, track_name, artist_name)
    }

    async fn fetch_from_lyrics_ovh(&self, artist: &str, title: &str) -> Option<LyricsData> {
        let url = format!(
            "{LYRICS_OVH_BASE}/{}/{}",
            urlencoding::encode(artist),
            urlencoding::encode(title)
        );
        let resp = self
            .http
            .get(&url)
            .timeout(LYRICS_TIMEOUT)
            .send()
            .await
            .ok()?;
        if !resp.status().is_success() {
            return None;
        }
        let val: Value = resp.json().await.ok()?;
        let plain = val
            .get("lyrics")
            .and_then(|v| v.as_str())
            .map(str::trim)
            .filter(|s| !s.is_empty())?
            .to_string();

        Some(LyricsData {
            track_name: title.to_string(),
            artist_name: artist.to_string(),
            album_name: None,
            duration_seconds: None,
            is_synced: false,
            lines: Vec::new(),
            plain_lyrics: Some(plain),
            source: "Lyrics.ovh".to_string(),
        })
    }

    // ── GitHub Self-Updater ──────────────────────────────────────────────────

    /// Checks GitHub Releases for a newer Windows release.
    /// Returns `Ok(None)` immediately when `!build_config::ENABLE_SELF_UPDATE`.
    pub async fn check_latest_release(&self) -> Result<Option<ReleaseInfo>> {
        if !build_config::ENABLE_SELF_UPDATE {
            return Ok(None);
        }

        let release = self.fetch_latest_github_release().await?;
        let Some(release) = release else {
            return Ok(None);
        };

        let remote_version_name = clean_release_tag(&release.tag_name);
        let remote_version_code = extract_version_code(
            &release.tag_name,
            release.name.as_deref(),
            release.body.as_deref(),
        );
        let current_version_name = build_config::APP_VERSION_NAME.to_string();
        let current_version_code = build_config::APP_VERSION_CODE;

        let is_update_available = is_newer_release(
            remote_version_code,
            current_version_code,
            &remote_version_name,
            &current_version_name,
        );

        let raw_markdown = release.body.as_deref().unwrap_or("").trim().to_string();
        let cleaned_changelog = clean_release_markdown(&raw_markdown);
        let gallery_image_urls = extract_release_image_urls(&raw_markdown, &release.assets);
        let highlights = build_release_highlights(
            &raw_markdown,
            &remote_version_name,
            &gallery_image_urls,
        );
        let win_asset = select_windows_installer_asset(&release.assets);

        let sha256 = win_asset
            .and_then(|a| a.digest.as_deref())
            .and_then(|d| d.strip_prefix("sha256:"))
            .map(str::to_string);

        Ok(Some(ReleaseInfo {
            current_version_name,
            current_version_code,
            remote_version_name: remote_version_name.clone(),
            remote_version_code,
            tag_name: if release.tag_name.trim().is_empty() {
                format!("windows-v{remote_version_name}")
            } else {
                release.tag_name
            },
            release_date: release.published_at.unwrap_or_default(),
            release_url: release
                .html_url
                .filter(|u| !u.trim().is_empty())
                .unwrap_or_else(|| GITHUB_RELEASES_HTML_URL.to_string()),
            is_update_available,
            cleaned_changelog,
            raw_markdown,
            gallery_image_urls,
            highlights,
            windows_download_url: win_asset
                .map(|a| a.browser_download_url.clone())
                .filter(|u| !u.trim().is_empty()),
            windows_asset_name: win_asset
                .map(|a| a.name.clone())
                .filter(|n| !n.trim().is_empty()),
            windows_asset_size: win_asset.map(|a| a.size).unwrap_or(0),
            windows_asset_sha256: sha256,
        }))
    }

    async fn fetch_latest_github_release(&self) -> Result<Option<GitHubReleaseDto>> {
        let ua = format!("KryptonPlayer-Windows-Updater/{}", build_config::APP_VERSION_NAME);

        if let Ok(resp) = self
            .http
            .get(GITHUB_RELEASES_LATEST_URL)
            .header(ACCEPT, "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header(USER_AGENT, &ua)
            .send()
            .await
        {
            if resp.status().is_success() {
                if let Ok(dto) = resp.json::<GitHubReleaseDto>().await {
                    if !dto.tag_name.trim().is_empty()
                        && !dto.draft
                        && !dto.prerelease
                        && select_windows_installer_asset(&dto.assets).is_some()
                    {
                        return Ok(Some(dto));
                    }
                }
            }
        }

        let resp = self
            .http
            .get(GITHUB_RELEASES_ALL_URL)
            .header(ACCEPT, "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header(USER_AGENT, &ua)
            .send()
            .await?;

        if !resp.status().is_success() {
            let status = resp.status().as_u16();
            let body = resp.text().await.unwrap_or_default();
            let err = NetError::HttpStatus { status, body };
            let anyhow_err = anyhow::anyhow!("{err}");
            capture_anyhow(&anyhow_err);
            return Err(err);
        }

        let releases = resp.json::<Vec<GitHubReleaseDto>>().await?;
        let best = releases
            .into_iter()
            .filter(|r| !r.draft && !r.prerelease && !r.tag_name.trim().is_empty())
            .max_by(|a, b| {
                let a_has_win = select_windows_installer_asset(&a.assets).is_some();
                let b_has_win = select_windows_installer_asset(&b.assets).is_some();
                a_has_win
                    .cmp(&b_has_win)
                    .then_with(|| compare_semver(&a.tag_name, &b.tag_name))
            });

        Ok(best)
    }
}

// ── Response Helpers ─────────────────────────────────────────────────────────

async fn ensure_success(resp: reqwest::Response) -> Result<()> {
    if resp.status().is_success() {
        return Ok(());
    }
    let status = resp.status().as_u16();
    let body = resp.text().await.unwrap_or_default();
    Err(NetError::HttpStatus { status, body })
}

async fn parse_json_response<T: DeserializeOwned>(resp: reqwest::Response) -> Result<T> {
    let status = resp.status();
    if !status.is_success() {
        let body = resp.text().await.unwrap_or_default();
        return Err(NetError::HttpStatus {
            status: status.as_u16(),
            body,
        });
    }
    Ok(resp.json::<T>().await?)
}

// ── Semver & Release Helpers ─────────────────────────────────────────────────

/// Strips `windows-v`, `windows-`, `win-v`, `win-`, `linux-v`, `release-`, `release/`, `rel-`, and `v` prefixes.
pub fn clean_release_tag(raw: &str) -> String {
    let mut s = raw.trim();
    let prefixes = [
        "windows-v",
        "windows-",
        "win-v",
        "win-",
        "linux-v",
        "linux-",
        "release-",
        "release/",
        "rel-",
    ];
    loop {
        let lower = s.to_ascii_lowercase();
        if let Some(p) = prefixes.iter().find(|p| lower.starts_with(*p)) {
            s = s[p.len()..].trim();
            continue;
        }
        break;
    }
    if s.starts_with('v') || s.starts_with('V') {
        s = s[1..].trim();
    }
    s.to_string()
}

pub fn parse_semver_segments(version: &str) -> Vec<u64> {
    let cleaned = clean_release_tag(version);
    let main_part = cleaned
        .split(['-', '+', '_', ' '])
        .next()
        .unwrap_or("");
    if main_part.is_empty() {
        return Vec::new();
    }
    main_part
        .split('.')
        .map(|seg| {
            let digits: String = seg.chars().take_while(|c| c.is_ascii_digit()).collect();
            digits.parse::<u64>().unwrap_or(0)
        })
        .collect()
}

pub fn compare_semver(v1: &str, v2: &str) -> Ordering {
    let s1 = parse_semver_segments(v1);
    let s2 = parse_semver_segments(v2);
    let max_len = s1.len().max(s2.len());
    for i in 0..max_len {
        let a = s1.get(i).copied().unwrap_or(0);
        let b = s2.get(i).copied().unwrap_or(0);
        match a.cmp(&b) {
            Ordering::Equal => continue,
            ord => return ord,
        }
    }
    Ordering::Equal
}

pub fn is_newer_release(
    remote_version_code: i32,
    current_version_code: i32,
    remote_version_name: &str,
    current_version_name: &str,
) -> bool {
    if remote_version_name.trim().is_empty() && remote_version_code <= 0 {
        return false;
    }
    if !remote_version_name.trim().is_empty() && !current_version_name.trim().is_empty() {
        match compare_semver(remote_version_name, current_version_name) {
            Ordering::Greater => return true,
            Ordering::Less => return false,
            Ordering::Equal => {}
        }
    }
    if remote_version_code > 0 && current_version_code > 0 {
        return remote_version_code > current_version_code;
    }
    current_version_name.trim().is_empty() && !remote_version_name.trim().is_empty()
}

/// Selects the best Windows installer asset, strongly preferring `KryptonPlayer-Setup-x64.exe`.
pub fn select_windows_installer_asset(assets: &[GitHubAssetDto]) -> Option<&GitHubAssetDto> {
    assets
        .iter()
        .find(|a| a.name.eq_ignore_ascii_case("KryptonPlayer-Setup-x64.exe"))
        .or_else(|| {
            assets.iter().find(|a| {
                let lower = a.name.to_ascii_lowercase();
                lower.ends_with(".exe") && (lower.contains("setup") || lower.contains("x64"))
            })
        })
        .or_else(|| {
            assets
                .iter()
                .find(|a| a.name.to_ascii_lowercase().ends_with(".exe"))
        })
        .or_else(|| {
            assets
                .iter()
                .find(|a| a.name.to_ascii_lowercase().ends_with(".msi"))
        })
        .or_else(|| {
            assets.iter().find(|a| {
                let lower = a.name.to_ascii_lowercase();
                lower.ends_with(".zip")
                    && (lower.contains("win") || lower.contains("x64") || lower.contains("windows"))
            })
        })
}

fn extract_version_code(tag: &str, name: Option<&str>, body: Option<&str>) -> i32 {
    for source in [body.unwrap_or(""), tag, name.unwrap_or("")] {
        let lower = source.to_ascii_lowercase();
        for key in ["versioncode", "build code", "build number", "build"] {
            if let Some(pos) = lower.find(key) {
                let tail = &source[pos + key.len()..];
                let trimmed = tail.trim_start_matches([' ', ':', '=', '-', '.', '_']);
                let digits: String = trimmed.chars().take_while(|c| c.is_ascii_digit()).collect();
                if let Ok(n) = digits.parse::<i32>() {
                    if n > 0 {
                        return n;
                    }
                }
            }
        }
    }
    let segs = parse_semver_segments(tag);
    if segs.len() >= 4 && segs[3] > 0 {
        return segs[3] as i32;
    }
    0
}

fn clean_release_markdown(raw: &str) -> String {
    if raw.trim().is_empty() {
        return String::new();
    }
    let mut lines = Vec::new();
    for raw_line in raw.lines() {
        let trimmed = raw_line.trim();
        if trimmed.is_empty() {
            if !lines.is_empty() && !lines.last().is_some_and(|l: &String| l.is_empty()) {
                lines.push(String::new());
            }
            continue;
        }
        let lower = trimmed.to_ascii_lowercase();
        if lower.starts_with("**full changelog**") || lower.starts_with("full changelog:") {
            continue;
        }
        if trimmed.starts_with("![") || trimmed.starts_with("<img") {
            continue;
        }
        let cleaned = trimmed
            .trim_start_matches('#')
            .trim()
            .replace("**", "")
            .replace('`', "");
        if !cleaned.is_empty() {
            lines.push(cleaned);
        }
    }
    while lines.last().is_some_and(|l| l.is_empty()) {
        lines.pop();
    }
    lines.join("\n")
}

fn extract_release_image_urls(markdown: &str, assets: &[GitHubAssetDto]) -> Vec<String> {
    let mut urls = Vec::new();
    let mut seen = HashSet::new();

    // Scan markdown image syntax `![alt](url)`
    let mut rest = markdown;
    while let Some(idx) = rest.find("![") {
        let after = &rest[idx + 2..];
        if let Some(mid) = after.find("](") {
            let after_mid = &after[mid + 2..];
            if let Some(end) = after_mid.find(')') {
                let candidate = after_mid[..end].split_whitespace().next().unwrap_or("");
                if (candidate.starts_with("https://") || candidate.starts_with("http://"))
                    && !candidate.contains("shields.io")
                    && seen.insert(candidate.to_string())
                {
                    urls.push(candidate.to_string());
                }
                rest = &after_mid[end + 1..];
                continue;
            }
        }
        rest = &rest[idx + 2..];
    }

    for asset in assets {
        let lower = asset.name.to_ascii_lowercase();
        let is_img = lower.ends_with(".png")
            || lower.ends_with(".jpg")
            || lower.ends_with(".jpeg")
            || lower.ends_with(".webp");
        if is_img
            && !asset.browser_download_url.is_empty()
            && seen.insert(asset.browser_download_url.clone())
        {
            urls.push(asset.browser_download_url.clone());
        }
    }
    urls
}

fn build_release_highlights(
    markdown: &str,
    version_name: &str,
    images: &[String],
) -> Vec<ReleaseHighlightInfo> {
    let display_ver = if version_name.trim().is_empty() {
        "KRYPTON".to_string()
    } else {
        version_name.trim().to_ascii_uppercase()
    };

    let mut sections: Vec<(String, String)> = Vec::new();
    let mut cur_heading = String::new();
    let mut cur_lines: Vec<String> = Vec::new();

    for line in markdown.lines() {
        let trimmed = line.trim();
        if trimmed.starts_with('#') {
            if !cur_heading.is_empty() || cur_lines.iter().any(|l| !l.trim().is_empty()) {
                sections.push((cur_heading.clone(), cur_lines.join("\n")));
                cur_lines.clear();
            }
            cur_heading = trimmed.trim_start_matches('#').trim().to_string();
        } else {
            cur_lines.push(line.to_string());
        }
    }
    if !cur_heading.is_empty() || cur_lines.iter().any(|l| !l.trim().is_empty()) {
        sections.push((cur_heading, cur_lines.join("\n")));
    }

    let mut cards = Vec::new();
    for (idx, (heading, body)) in sections.into_iter().enumerate() {
        if cards.len() >= 7 {
            break;
        }
        let h_lower = heading.to_ascii_lowercase();
        if matches!(
            h_lower.as_str(),
            "full changelog" | "checksums" | "sha256" | "downloads" | "assets"
        ) {
            continue;
        }
        let cleaned_body = clean_release_markdown(&body);
        if heading.is_empty() && cleaned_body.is_empty() {
            continue;
        }
        let title = if heading.is_empty() {
            "Release Highlight".to_string()
        } else {
            heading
        };
        let desc = if cleaned_body.is_empty() {
            title.clone()
        } else {
            cleaned_body
        };
        cards.push(ReleaseHighlightInfo {
            id: format!("{}_{}", display_ver.to_ascii_lowercase(), idx),
            eyebrow: format!("NEW IN {display_ver} • RELEASE"),
            title,
            description: desc,
            image_url: images.get(idx).cloned(),
            palette_index: idx % 6,
            icon_key: "sparkle".to_string(),
        });
    }

    if cards.is_empty() {
        cards.push(ReleaseHighlightInfo {
            id: format!("{}_0_playback", display_ver.to_ascii_lowercase()),
            eyebrow: format!("NEW IN {display_ver} • WINDOWS"),
            title: "Native Rust & libmpv Playback".to_string(),
            description: "• D3D11 hardware decoding with Anime4K GLSL shaders\n• Progressive TDLib MTProto streaming proxy".to_string(),
            image_url: images.first().cloned(),
            palette_index: 0,
            icon_key: "playback".to_string(),
        });
    }
    cards
}

// ── LRC Timestamp Parser & Song Cleaning ─────────────────────────────────────

/// Parses LRC (`[mm:ss.xx]`, `[mm:ss:xxx]`, `[mm:ss]`) and basic TTML `<p begin="...">` lyrics into sorted `LyricLine`s.
pub fn parse_lrc(content: &str) -> Vec<LyricLine> {
    let trimmed = content.trim();
    if trimmed.starts_with('<') && (trimmed.contains("<tt") || trimmed.contains("<p begin=")) {
        return parse_ttml_lyrics(trimmed);
    }

    let mut lines = Vec::new();
    for raw_line in content.lines() {
        let line = raw_line.trim();
        if line.is_empty() {
            continue;
        }

        let mut timestamps = Vec::new();
        let mut cursor = line;
        while cursor.starts_with('[') {
            let Some(close_idx) = cursor.find(']') else {
                break;
            };
            let tag = &cursor[1..close_idx];
            if let Some(ms) = parse_lrc_timestamp(tag) {
                timestamps.push(ms);
                cursor = cursor[close_idx + 1..].trim_start();
            } else {
                // Could be metadata tag like [ti:Title] or [ar:Artist]
                break;
            }
        }

        if timestamps.is_empty() {
            continue;
        }
        // Also strip any inline LRC tags inside the lyric text
        let text = strip_lrc_tags(cursor).trim().to_string();
        if text.is_empty() {
            continue;
        }
        for time_ms in timestamps {
            lines.push(LyricLine {
                time_ms,
                text: text.clone(),
            });
        }
    }

    lines.sort_by_key(|l| l.time_ms);
    lines
}

fn parse_lrc_timestamp(tag: &str) -> Option<u64> {
    let tag = tag.trim();
    let colon_idx = tag.find(':')?;
    let min_str = &tag[..colon_idx];
    if min_str.is_empty() || !min_str.chars().all(|c| c.is_ascii_digit()) {
        return None;
    }
    let minutes: u64 = min_str.parse().ok()?;
    let rest = &tag[colon_idx + 1..];

    let (sec_str, frac_str) = if let Some(sep_idx) = rest.find(['.', ':']) {
        (&rest[..sep_idx], Some(&rest[sep_idx + 1..]))
    } else {
        (rest, None)
    };

    if sec_str.len() != 2 || !sec_str.chars().all(|c| c.is_ascii_digit()) {
        return None;
    }
    let seconds: u64 = sec_str.parse().ok()?;

    let millis = match frac_str {
        None | Some("") => 0,
        Some(f) if f.chars().all(|c| c.is_ascii_digit()) => {
            let v: u64 = f.parse().ok()?;
            match f.len() {
                1 => v * 100,
                2 => v * 10,
                3 => v,
                _ => f[..3].parse().unwrap_or(0),
            }
        }
        _ => return None,
    };

    Some(minutes * 60_000 + seconds * 1_000 + millis)
}

fn strip_lrc_tags(text: &str) -> String {
    let mut out = String::with_capacity(text.len());
    let mut rest = text;
    while let Some(open) = rest.find('[') {
        out.push_str(&rest[..open]);
        if let Some(close) = rest[open..].find(']') {
            let tag = &rest[open + 1..open + close];
            if parse_lrc_timestamp(tag).is_some() {
                rest = &rest[open + close + 1..];
                continue;
            }
        }
        out.push('[');
        rest = &rest[open + 1..];
    }
    out.push_str(rest);
    out
}

fn parse_ttml_lyrics(ttml: &str) -> Vec<LyricLine> {
    let mut lines = Vec::new();
    let mut rest = ttml;
    while let Some(p_idx) = rest.find("<p ") {
        let after_p = &rest[p_idx..];
        let Some(tag_end) = after_p.find('>') else {
            break;
        };
        let attrs = &after_p[..tag_end];
        let after_open = &after_p[tag_end + 1..];
        let Some(close_idx) = after_open.find("</p>") else {
            break;
        };
        let body = &after_open[..close_idx];
        if let Some(begin) = extract_xml_attr(attrs, "begin") {
            if let Some(ms) = parse_ttml_time(&begin) {
                let text = strip_xml_tags(body)
                    .replace("&apos;", "'")
                    .replace("&quot;", "\"")
                    .replace("&amp;", "&")
                    .trim()
                    .to_string();
                if !text.is_empty() {
                    lines.push(LyricLine { time_ms: ms, text });
                }
            }
        }
        rest = &after_open[close_idx + 4..];
    }
    lines.sort_by_key(|l| l.time_ms);
    lines
}

fn extract_xml_attr(attrs: &str, name: &str) -> Option<String> {
    let key = format!("{name}=");
    let idx = attrs.find(&key)?;
    let after = attrs[idx + key.len()..].trim_start();
    let quote = after.chars().next()?;
    if quote != '"' && quote != '\'' {
        return None;
    }
    let inner = &after[1..];
    let end = inner.find(quote)?;
    Some(inner[..end].to_string())
}

fn strip_xml_tags(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    let mut in_tag = false;
    for ch in s.chars() {
        match ch {
            '<' => in_tag = true,
            '>' => in_tag = false,
            _ if !in_tag => out.push(ch),
            _ => {}
        }
    }
    out
}

fn parse_ttml_time(raw: &str) -> Option<u64> {
    let clean = raw.trim().trim_end_matches('s');
    if clean.contains(':') {
        let parts: Vec<&str> = clean.split(':').collect();
        match parts.len() {
            2 => {
                let m: u64 = parts[0].parse().ok()?;
                let s: f64 = parts[1].parse().ok()?;
                Some(m * 60_000 + (s * 1000.0) as u64)
            }
            3 => {
                let h: u64 = parts[0].parse().ok()?;
                let m: u64 = parts[1].parse().ok()?;
                let s: f64 = parts[2].parse().ok()?;
                Some(h * 3_600_000 + m * 60_000 + (s * 1000.0) as u64)
            }
            _ => None,
        }
    } else {
        let s: f64 = clean.parse().ok()?;
        Some((s * 1000.0) as u64)
    }
}

fn lrclib_to_data(
    item: LrcLibResponse,
    fallback_track: &str,
    fallback_artist: Option<&str>,
) -> Option<LyricsData> {
    let synced = item.synced_lyrics.filter(|s| !s.trim().is_empty());
    let plain = item.plain_lyrics.filter(|s| !s.trim().is_empty());
    if synced.is_none() && plain.is_none() {
        return None;
    }
    let lines = synced.as_deref().map(parse_lrc).unwrap_or_default();
    let plain_fallback = plain.or_else(|| {
        synced.as_deref().map(|s| {
            s.lines()
                .map(|l| strip_lrc_tags(l).trim().to_string())
                .filter(|l| !l.is_empty())
                .collect::<Vec<_>>()
                .join("\n")
        })
    });
    Some(LyricsData {
        track_name: item
            .track_name
            .filter(|s| !s.trim().is_empty())
            .unwrap_or_else(|| fallback_track.to_string()),
        artist_name: item
            .artist_name
            .filter(|s| !s.trim().is_empty())
            .or_else(|| fallback_artist.map(str::to_string))
            .unwrap_or_else(|| "Unknown Artist".to_string()),
        album_name: item.album_name,
        duration_seconds: item.duration,
        is_synced: !lines.is_empty(),
        lines,
        plain_lyrics: plain_fallback,
        source: "LRCLib".to_string(),
    })
}

pub fn clean_song_title(raw: &str) -> String {
    let mut text = raw.replace('\\', "/");
    if let Some(idx) = text.rfind('/') {
        text = text[idx + 1..].to_string();
    }
    if let Ok(decoded) = urlencoding::decode(&text) {
        text = decoded.into_owned();
    }
    // Strip common media extensions
    let lower = text.to_ascii_lowercase();
    for ext in [
        ".mp4", ".mkv", ".webm", ".avi", ".mov", ".mp3", ".flac", ".m4a", ".ogg", ".opus", ".wav",
    ] {
        if lower.ends_with(ext) {
            text.truncate(text.len() - ext.len());
            break;
        }
    }
    text = text.replace(['_', '+'], " ");
    if let Some(pipe_idx) = text.find('|') {
        let p1 = text[..pipe_idx].trim();
        let p2 = text[pipe_idx + 1..].trim();
        if !p1.is_empty() && !p2.is_empty() {
            text = format!("{p1} - {p2}");
        }
    }
    text.split_whitespace().collect::<Vec<_>>().join(" ")
}

fn generate_lyric_candidates(
    clean_title: &str,
    artist: Option<&str>,
) -> Vec<(String, Option<String>)> {
    let mut out = Vec::new();
    let mut seen = HashSet::new();
    let mut push = |track: String, art: Option<String>| {
        let t = track.trim().to_string();
        let a = art.map(|s| s.trim().to_string()).filter(|s| !s.is_empty());
        if t.is_empty() {
            return;
        }
        let key = format!(
            "{}_{}",
            t.to_ascii_lowercase(),
            a.as_deref().unwrap_or("").to_ascii_lowercase()
        );
        if seen.insert(key) {
            out.push((t, a));
        }
    };

    if let Some((left, right)) = clean_title.split_once(" - ") {
        push(right.to_string(), Some(left.to_string()));
        push(left.to_string(), Some(right.to_string()));
        push(right.to_string(), None);
        push(left.to_string(), None);
    }
    if let Some(art) = artist.filter(|s| !s.trim().is_empty()) {
        push(clean_title.to_string(), Some(art.to_string()));
    }
    push(clean_title.to_string(), None);
    out
}

// ── Subtitle Helpers ─────────────────────────────────────────────────────────

pub fn clean_media_search_query(raw_name: &str) -> String {
    let mut s = raw_name.replace('\\', "/");
    if let Some(idx) = s.rfind('/') {
        s = s[idx + 1..].to_string();
    }
    if let Some(dot) = s.rfind('.') {
        let ext = &s[dot + 1..].to_ascii_lowercase();
        if matches!(
            ext.as_str(),
            "mp4" | "mkv" | "avi" | "webm" | "mov" | "ts" | "m4v" | "flv"
        ) {
            s.truncate(dot);
        }
    }
    s = s.replace(['.', '_', '+'], " ");
    let noise_tokens = [
        "1080p", "720p", "480p", "2160p", "4k", "hdr", "bluray", "web-dl", "webrip", "dvdrip",
        "x264", "x265", "hevc", "aac", "dts", "10bit",
    ];
    let kept: Vec<&str> = s
        .split_whitespace()
        .filter(|tok| {
            let l = tok.to_ascii_lowercase();
            !noise_tokens.contains(&l.as_str())
        })
        .collect();
    let joined = kept.join(" ");
    if joined.is_empty() {
        raw_name.trim().to_string()
    } else {
        joined
    }
}

fn extract_season_episode(raw: &str) -> (Option<u32>, Option<u32>) {
    let upper = raw.to_ascii_uppercase();
    let bytes = upper.as_bytes();
    for i in 0..bytes.len() {
        if bytes[i] == b'S' && i + 1 < bytes.len() && bytes[i + 1].is_ascii_digit() {
            let mut j = i + 1;
            while j < bytes.len() && bytes[j].is_ascii_digit() && j - (i + 1) < 2 {
                j += 1;
            }
            if j < bytes.len() && bytes[j] == b'E' && j + 1 < bytes.len() && bytes[j + 1].is_ascii_digit() {
                let mut k = j + 1;
                while k < bytes.len() && bytes[k].is_ascii_digit() && k - (j + 1) < 2 {
                    k += 1;
                }
                let s = upper[i + 1..j].parse::<u32>().ok();
                let e = upper[j + 1..k].parse::<u32>().ok();
                if s.is_some() && e.is_some() {
                    return (s, e);
                }
            }
        }
    }
    (None, None)
}

fn strip_episode_markers(query: &str) -> String {
    query
        .split_whitespace()
        .filter(|tok| {
            let (s, e) = extract_season_episode(tok);
            s.is_none() || e.is_none()
        })
        .collect::<Vec<_>>()
        .join(" ")
}

fn to_imdb_suggest_slug(title: &str) -> String {
    title
        .chars()
        .map(|c| {
            if c.is_ascii_alphanumeric() {
                c.to_ascii_lowercase()
            } else {
                '_'
            }
        })
        .collect::<String>()
        .trim_matches('_')
        .to_string()
}

pub fn map_language_code(code: &str) -> (String, String) {
    let lower = code.trim().to_ascii_lowercase();
    let pair = match lower.as_str() {
        "eng" | "en" | "english" => ("English", "en"),
        "hin" | "hi" | "hindi" => ("Hindi", "hi"),
        "spa" | "spn" | "es" | "spanish" => ("Spanish", "es"),
        "fre" | "fra" | "fr" | "french" => ("French", "fr"),
        "ger" | "deu" | "de" | "german" => ("German", "de"),
        "ara" | "ar" | "arabic" => ("Arabic", "ar"),
        "kor" | "ko" | "korean" => ("Korean", "ko"),
        "ita" | "it" | "italian" => ("Italian", "it"),
        "jpn" | "ja" | "japanese" => ("Japanese", "ja"),
        "rus" | "ru" | "russian" => ("Russian", "ru"),
        "por" | "pob" | "pt" | "portuguese" => ("Portuguese", "pt"),
        "tam" | "ta" | "tamil" => ("Tamil", "ta"),
        "tel" | "te" | "telugu" => ("Telugu", "te"),
        "ben" | "bn" | "bengali" => ("Bengali", "bn"),
        "mal" | "ml" | "malayalam" => ("Malayalam", "ml"),
        "tur" | "tr" | "turkish" => ("Turkish", "tr"),
        "vie" | "vi" | "vietnamese" => ("Vietnamese", "vi"),
        "zho" | "zht" | "zh" | "chinese" => ("Chinese", "zh"),
        "ind" | "id" | "indonesian" => ("Indonesian", "id"),
        "pol" | "pl" | "polish" => ("Polish", "pl"),
        "nld" | "dut" | "nl" | "dutch" => ("Dutch", "nl"),
        "tha" | "th" | "thai" => ("Thai", "th"),
        "ukr" | "uk" | "ukrainian" => ("Ukrainian", "uk"),
        "per" | "fas" | "fa" | "persian" => ("Persian", "fa"),
        _ => {
            let short: String = lower.chars().take(2).collect();
            return (lower.to_ascii_uppercase(), short);
        }
    };
    (pair.0.to_string(), pair.1.to_string())
}

fn extract_chrome_translate_text(json_str: &str) -> String {
    if let Ok(val) = serde_json::from_str::<Value>(json_str) {
        if let Some(first) = find_first_string(&val) {
            return first;
        }
    }
    json_str.trim().to_string()
}

fn find_first_string(val: &Value) -> Option<String> {
    match val {
        Value::String(s) => Some(s.clone()),
        Value::Array(arr) => arr.iter().find_map(find_first_string),
        _ => None,
    }
}

/// Extracts the first STORED (uncompressed, method == 0) `.srt`/`.vtt`/`.ass` entry from a ZIP buffer.
fn extract_stored_zip_subtitle(bytes: &[u8]) -> Option<Vec<u8>> {
    let mut offset = 0usize;
    while offset + 30 <= bytes.len() && &bytes[offset..offset + 4] == b"PK\x03\x04" {
        let method = u16::from_le_bytes([bytes[offset + 8], bytes[offset + 9]]);
        let comp_size = u32::from_le_bytes([
            bytes[offset + 18],
            bytes[offset + 19],
            bytes[offset + 20],
            bytes[offset + 21],
        ]) as usize;
        let name_len = u16::from_le_bytes([bytes[offset + 26], bytes[offset + 27]]) as usize;
        let extra_len = u16::from_le_bytes([bytes[offset + 28], bytes[offset + 29]]) as usize;
        let data_start = offset + 30 + name_len + extra_len;
        let data_end = data_start.saturating_add(comp_size);
        if data_end > bytes.len() {
            break;
        }
        let name = String::from_utf8_lossy(&bytes[offset + 30..offset + 30 + name_len])
            .to_ascii_lowercase();
        if method == 0
            && (name.ends_with(".srt") || name.ends_with(".vtt") || name.ends_with(".ass"))
        {
            return Some(bytes[data_start..data_end].to_vec());
        }
        offset = data_end;
    }
    None
}

fn stable_str_hash(s: &str) -> u64 {
    let mut h: u64 = 0xcbf29ce484222325;
    for b in s.as_bytes() {
        h ^= u64::from(*b);
        h = h.wrapping_mul(0x100000001b3);
    }
    h
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn cleans_release_tags_and_compares_semver() {
        assert_eq!(clean_release_tag("windows-v0.16.88"), "0.16.88");
        assert_eq!(clean_release_tag("windows-0.16.88"), "0.16.88");
        assert_eq!(clean_release_tag("win-v1.2.3"), "1.2.3");
        assert_eq!(clean_release_tag("v2.0.1"), "2.0.1");
        assert_eq!(clean_release_tag("  release-v0.17.0-rc1 "), "0.17.0-rc1");

        assert_eq!(
            compare_semver("windows-v0.16.89", "0.16.88"),
            Ordering::Greater
        );
        assert_eq!(compare_semver("win-v0.16.88", "v0.16.88"), Ordering::Equal);
        assert_eq!(compare_semver("0.16.87", "windows-0.16.88"), Ordering::Less);
        assert!(is_newer_release(58, 57, "windows-v0.16.88", "0.16.87"));
        assert!(!is_newer_release(57, 57, "windows-v0.16.88", "0.16.88"));
    }

    #[test]
    fn selects_krypton_windows_setup_installer_first() {
        let assets = vec![
            GitHubAssetDto {
                name: "KryptonPlayer-Linux-x86_64.AppImage".to_string(),
                browser_download_url: "https://example.invalid/appimage".to_string(),
                ..Default::default()
            },
            GitHubAssetDto {
                name: "KryptonPlayer-Portable-x64.zip".to_string(),
                browser_download_url: "https://example.invalid/zip".to_string(),
                ..Default::default()
            },
            GitHubAssetDto {
                name: "KryptonPlayer-Setup-x64.exe".to_string(),
                browser_download_url: "https://example.invalid/setup.exe".to_string(),
                size: 42_000_000,
                ..Default::default()
            },
        ];
        let picked = select_windows_installer_asset(&assets).unwrap();
        assert_eq!(picked.name, "KryptonPlayer-Setup-x64.exe");
    }

    #[test]
    fn parses_lrc_timestamps_and_sorts() {
        let lrc = "\
[ti:Test Song]
[ar:Tester]
[01:05.50]Second line
[00:12.34][02:00.125]Repeated chorus
[00:05]First line
[00:10.00]
";
        let lines = parse_lrc(lrc);
        assert_eq!(lines.len(), 4);
        assert_eq!(
            lines[0],
            LyricLine {
                time_ms: 5_000,
                text: "First line".to_string()
            }
        );
        assert_eq!(
            lines[1],
            LyricLine {
                time_ms: 12_340,
                text: "Repeated chorus".to_string()
            }
        );
        assert_eq!(
            lines[2],
            LyricLine {
                time_ms: 65_500,
                text: "Second line".to_string()
            }
        );
        assert_eq!(
            lines[3],
            LyricLine {
                time_ms: 120_125,
                text: "Repeated chorus".to_string()
            }
        );
    }

    #[test]
    fn chrome_translate_extracts_first_string() {
        let payload = r#"[["Hello world","en"]]"#;
        assert_eq!(extract_chrome_translate_text(payload), "Hello world");
    }
}
