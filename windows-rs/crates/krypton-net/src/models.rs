use std::collections::HashMap;
use serde::{Deserialize, Deserializer, Serialize};
use serde_json::Value;

/// Deserializes either missing (`#[serde(default)]`) or explicit JSON `null` into `T::default()`.
pub(crate) fn null_to_default<'de, D, T>(deserializer: D) -> std::result::Result<T, D::Error>
where
    T: Default + Deserialize<'de>,
    D: Deserializer<'de>,
{
    Ok(Option::<T>::deserialize(deserializer)?.unwrap_or_default())
}

/// Deserializes JSON string or number (`123` or `"123"`) or `null` into `String`.
pub(crate) fn string_or_number<'de, D>(deserializer: D) -> std::result::Result<String, D::Error>
where
    D: Deserializer<'de>,
{
    let val = Option::<Value>::deserialize(deserializer)?;
    Ok(match val {
        None | Some(Value::Null) => String::new(),
        Some(Value::String(s)) => s,
        Some(Value::Number(n)) => n.to_string(),
        Some(Value::Bool(b)) => b.to_string(),
        Some(other) => other.to_string(),
    })
}

// ── Telegram & Gateway DTOs ──────────────────────────────────────────────────

#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq, Eq)]
pub struct CreateShareRequest {
    pub file_id: String,
    pub duration_hours: i32,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq, Eq)]
pub struct ShareResponse {
    #[serde(default, deserialize_with = "null_to_default")]
    pub share_url: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub expires_at: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq, Eq)]
pub struct StreamConfigDto {
    #[serde(default)]
    pub bot_token: Option<String>,
    #[serde(default)]
    pub api_id: Option<i32>,
    #[serde(default)]
    pub api_hash: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq, Eq)]
pub struct TelegramAuthResponse {
    #[serde(default, deserialize_with = "null_to_default")]
    pub success: bool,
    #[serde(default, deserialize_with = "null_to_default")]
    pub user_id: i64,
    #[serde(default)]
    pub username: Option<String>,
    #[serde(default)]
    pub first_name: Option<String>,
    #[serde(default)]
    pub profile_photo: Option<String>,
    #[serde(default)]
    pub stream_config: Option<StreamConfigDto>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq, Eq)]
pub struct TelegramUserProfileResponse {
    #[serde(default)]
    pub first_name: Option<String>,
    #[serde(default)]
    pub username: Option<String>,
    #[serde(default)]
    pub profile_photo: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq, Eq)]
pub struct DeviceSignupRequest {
    pub device_id: String,
    pub brand: String,
    pub model: String,
    pub android_version: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq, Eq)]
pub struct DeviceSignupResponse {
    #[serde(default, deserialize_with = "null_to_default")]
    pub status: String,
    #[serde(default)]
    pub approval_token: Option<String>,
    #[serde(default)]
    pub message: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq, Eq)]
pub struct DeviceStatusResponse {
    #[serde(default, deserialize_with = "null_to_default")]
    pub status: String,
    #[serde(default)]
    pub approval_token: Option<String>,
    #[serde(default)]
    pub device_id: Option<String>,
    #[serde(default)]
    pub message: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TelegramVideoResponse {
    #[serde(default, deserialize_with = "null_to_default")]
    pub videos: Vec<TelegramVideoDto>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TelegramVideoDto {
    #[serde(rename = "_id", default)]
    pub id: Option<String>,
    #[serde(default)]
    pub file_id: Option<String>,
    #[serde(default)]
    pub chat_id: Option<i64>,
    #[serde(default)]
    pub channel_id: Option<i64>,
    #[serde(default)]
    pub message_id: Option<i64>,
    #[serde(default)]
    pub file_name: Option<String>,
    #[serde(default)]
    pub file_size: Option<i64>,
    #[serde(default)]
    pub mime_type: Option<String>,
    #[serde(default)]
    pub user_id: Option<i64>,
    #[serde(default)]
    pub duration: Option<f64>,
    #[serde(default)]
    pub thumb_url: Option<String>,
    #[serde(default)]
    pub thumb_file_id: Option<String>,
    #[serde(default)]
    pub added_at: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq, Eq)]
pub struct AddChannelRequest {
    pub username: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq, Eq)]
pub struct ChannelResponse {
    #[serde(default, deserialize_with = "null_to_default")]
    pub channel_id: i64,
    #[serde(default)]
    pub channel_username: Option<String>,
    #[serde(default)]
    pub channel_title: Option<String>,
    #[serde(default)]
    pub channel_photo: Option<String>,
    #[serde(default, deserialize_with = "null_to_default")]
    pub member_count: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub video_count: i32,
    #[serde(default)]
    pub post_count: Option<i32>,
    #[serde(default)]
    pub last_scraped_at: Option<String>,
    #[serde(default)]
    pub added_at: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct ChannelsListResponse {
    #[serde(default, deserialize_with = "null_to_default")]
    pub channels: Vec<ChannelResponse>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct MediaItemDto {
    #[serde(rename = "type", default, deserialize_with = "null_to_default")]
    pub media_type: String,
    #[serde(default)]
    pub message_id: Option<i64>,
    #[serde(default, deserialize_with = "null_to_default")]
    pub file_id: String,
    #[serde(default)]
    pub file_name: Option<String>,
    #[serde(default)]
    pub file_size: Option<i64>,
    #[serde(default)]
    pub mime_type: Option<String>,
    #[serde(default)]
    pub duration: Option<i32>,
    #[serde(default)]
    pub width: Option<i32>,
    #[serde(default)]
    pub height: Option<i32>,
    #[serde(default)]
    pub thumb_file_id: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct ChannelPostDto {
    #[serde(default, deserialize_with = "null_to_default")]
    pub post_id: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub channel_id: i64,
    #[serde(default, deserialize_with = "null_to_default")]
    pub message_id: i64,
    #[serde(default, deserialize_with = "null_to_default")]
    pub post_type: String,
    #[serde(default)]
    pub caption: Option<String>,
    #[serde(default)]
    pub date: Option<String>,
    #[serde(default)]
    pub file_id: Option<String>,
    #[serde(default)]
    pub file_name: Option<String>,
    #[serde(default)]
    pub file_size: Option<i64>,
    #[serde(default)]
    pub mime_type: Option<String>,
    #[serde(default)]
    pub duration: Option<i32>,
    #[serde(default)]
    pub width: Option<i32>,
    #[serde(default)]
    pub height: Option<i32>,
    #[serde(default)]
    pub thumb_file_id: Option<String>,
    #[serde(default)]
    pub media_items: Option<Vec<MediaItemDto>>,
    #[serde(default)]
    pub views: Option<i32>,
    #[serde(default)]
    pub forwards: Option<i32>,
    #[serde(default)]
    pub reactions: Option<HashMap<String, i32>>,
    #[serde(default)]
    pub reply_count: Option<i32>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct ChannelPostsResponse {
    #[serde(default, deserialize_with = "null_to_default")]
    pub posts: Vec<ChannelPostDto>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq, Eq)]
pub struct ChannelStatsResponse {
    #[serde(default, deserialize_with = "null_to_default")]
    pub total: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub video: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub photo: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub album: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub text: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub document: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub audio: i32,
}

// ── Watch Party Sync DTOs ────────────────────────────────────────────────────

#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq, Eq)]
pub struct CreateSyncRoomRequest {
    pub file_id: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq, Eq)]
pub struct SyncRoomResponse {
    #[serde(default, deserialize_with = "null_to_default")]
    pub room_id: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub file_id: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub host_username: String,
    #[serde(default)]
    pub stream_url: Option<String>,
    #[serde(default)]
    pub video_name: Option<String>,
    #[serde(default, deserialize_with = "null_to_default")]
    pub member_count: i32,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq, Eq)]
pub struct SyncMember {
    #[serde(default, deserialize_with = "null_to_default")]
    pub user_id: i64,
    #[serde(default, deserialize_with = "null_to_default")]
    pub username: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub enum SyncEvent {
    Connected {
        room_id: String,
    },
    RoomInfo {
        room_id: String,
        file_id: String,
        host_username: String,
        members: Vec<SyncMember>,
        member_count: i32,
    },
    Play {
        position_ms: u64,
        from_user: String,
        server_time: u64,
    },
    Pause {
        position_ms: u64,
        from_user: String,
        server_time: u64,
    },
    Seek {
        position_ms: u64,
        from_user: String,
        server_time: u64,
    },
    UserJoined {
        username: String,
        member_count: i32,
    },
    UserLeft {
        username: String,
        member_count: i32,
    },
    Chat {
        message: String,
        from_user: String,
        timestamp: String,
    },
    Error {
        message: String,
    },
    RoomClosed,
    Disconnected,
}

// ── TMDB DTOs ────────────────────────────────────────────────────────────────

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TmdbResponse<T> {
    #[serde(default, deserialize_with = "null_to_default")]
    pub page: i32,
    #[serde(
        default = "Vec::new",
        deserialize_with = "null_to_default",
        bound(deserialize = "T: Deserialize<'de>")
    )]
    pub results: Vec<T>,
    #[serde(default, deserialize_with = "null_to_default")]
    pub total_pages: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub total_results: i32,
}

impl<T> Default for TmdbResponse<T> {
    fn default() -> Self {
        Self {
            page: 0,
            results: Vec::new(),
            total_pages: 0,
            total_results: 0,
        }
    }
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbMovie {
    #[serde(default, deserialize_with = "null_to_default")]
    pub id: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub title: String,
    #[serde(default)]
    pub poster_path: Option<String>,
    #[serde(default)]
    pub backdrop_path: Option<String>,
    #[serde(default, deserialize_with = "null_to_default")]
    pub vote_average: f64,
    #[serde(default)]
    pub release_date: Option<String>,
    #[serde(default)]
    pub overview: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbTvShow {
    #[serde(default, deserialize_with = "null_to_default")]
    pub id: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub name: String,
    #[serde(default)]
    pub poster_path: Option<String>,
    #[serde(default)]
    pub backdrop_path: Option<String>,
    #[serde(default, deserialize_with = "null_to_default")]
    pub vote_average: f64,
    #[serde(default)]
    pub first_air_date: Option<String>,
    #[serde(default)]
    pub overview: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbPerson {
    #[serde(default, deserialize_with = "null_to_default")]
    pub id: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub name: String,
    #[serde(default)]
    pub profile_path: Option<String>,
    #[serde(default)]
    pub known_for_department: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
pub enum TmdbSearchResult {
    Movie(TmdbMovie),
    TvShow(TmdbTvShow),
    Person(TmdbPerson),
}

impl<'de> Deserialize<'de> for TmdbSearchResult {
    fn deserialize<D>(deserializer: D) -> std::result::Result<Self, D::Error>
    where
        D: Deserializer<'de>,
    {
        let value = Value::deserialize(deserializer)?;
        let media_type = value
            .get("media_type")
            .and_then(|v| v.as_str())
            .unwrap_or_else(|| {
                if value.get("first_air_date").is_some()
                    || (value.get("name").is_some() && value.get("title").is_none()
                        && value.get("known_for_department").is_none())
                {
                    "tv"
                } else if value.get("known_for_department").is_some()
                    || value.get("profile_path").is_some()
                {
                    "person"
                } else {
                    "movie"
                }
            });

        match media_type {
            "tv" => {
                let tv: TmdbTvShow = serde_json::from_value(value).unwrap_or_default();
                Ok(TmdbSearchResult::TvShow(tv))
            }
            "person" => {
                let person: TmdbPerson = serde_json::from_value(value).unwrap_or_default();
                Ok(TmdbSearchResult::Person(person))
            }
            _ => {
                let movie: TmdbMovie = serde_json::from_value(value).unwrap_or_default();
                Ok(TmdbSearchResult::Movie(movie))
            }
        }
    }
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbImageResponse {
    #[serde(default)]
    pub backdrops: Option<Vec<TmdbImage>>,
    #[serde(default)]
    pub posters: Option<Vec<TmdbImage>>,
    #[serde(default)]
    pub logos: Option<Vec<TmdbImage>>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbImage {
    #[serde(default, deserialize_with = "null_to_default")]
    pub file_path: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub width: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub height: i32,
    #[serde(default)]
    pub aspect_ratio: Option<f64>,
    #[serde(default)]
    pub iso_639_1: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbReleaseDatesResponse {
    #[serde(default)]
    pub results: Option<Vec<TmdbReleaseDatesResult>>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbReleaseDatesResult {
    #[serde(default, deserialize_with = "null_to_default")]
    pub iso_3166_1: String,
    #[serde(default)]
    pub release_dates: Option<Vec<TmdbReleaseDateItem>>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbReleaseDateItem {
    #[serde(default, deserialize_with = "null_to_default")]
    pub certification: String,
    #[serde(rename = "type", default)]
    pub release_type: Option<i32>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbContentRatingsResponse {
    #[serde(default)]
    pub results: Option<Vec<TmdbContentRatingItem>>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbContentRatingItem {
    #[serde(default, deserialize_with = "null_to_default")]
    pub iso_3166_1: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub rating: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbExternalIds {
    #[serde(default)]
    pub imdb_id: Option<String>,
    #[serde(default)]
    pub tvdb_id: Option<i32>,
    #[serde(default)]
    pub id: Option<i32>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbCollectionBrief {
    #[serde(default, deserialize_with = "null_to_default")]
    pub id: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub name: String,
    #[serde(default)]
    pub poster_path: Option<String>,
    #[serde(default)]
    pub backdrop_path: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbCollectionDetails {
    #[serde(default, deserialize_with = "null_to_default")]
    pub id: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub name: String,
    #[serde(default)]
    pub overview: Option<String>,
    #[serde(default)]
    pub poster_path: Option<String>,
    #[serde(default)]
    pub backdrop_path: Option<String>,
    #[serde(default)]
    pub parts: Option<Vec<TmdbMovie>>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbCompany {
    #[serde(default, deserialize_with = "null_to_default")]
    pub id: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub name: String,
    #[serde(default)]
    pub logo_path: Option<String>,
    #[serde(default)]
    pub origin_country: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbGenre {
    #[serde(default, deserialize_with = "null_to_default")]
    pub id: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub name: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbCredits {
    #[serde(default)]
    pub cast: Option<Vec<TmdbCastMember>>,
    #[serde(default)]
    pub crew: Option<Vec<TmdbCrewMember>>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbCastMember {
    #[serde(default, deserialize_with = "null_to_default")]
    pub id: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub name: String,
    #[serde(default)]
    pub character: Option<String>,
    #[serde(default)]
    pub profile_path: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbCrewMember {
    #[serde(default, deserialize_with = "null_to_default")]
    pub id: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub name: String,
    #[serde(default)]
    pub job: Option<String>,
    #[serde(default)]
    pub department: Option<String>,
    #[serde(default)]
    pub profile_path: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbVideoResponse {
    #[serde(default)]
    pub results: Option<Vec<TmdbVideo>>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbVideo {
    #[serde(default, deserialize_with = "null_to_default")]
    pub key: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub site: String,
    #[serde(rename = "type", default, deserialize_with = "null_to_default")]
    pub video_type: String,
    #[serde(default)]
    pub name: Option<String>,
    #[serde(default)]
    pub official: Option<bool>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbWatchProvidersResponse {
    #[serde(default)]
    pub results: Option<HashMap<String, TmdbWatchProviderCountry>>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbWatchProviderCountry {
    #[serde(default)]
    pub link: Option<String>,
    #[serde(default)]
    pub flatrate: Option<Vec<TmdbWatchProviderItem>>,
    #[serde(default)]
    pub rent: Option<Vec<TmdbWatchProviderItem>>,
    #[serde(default)]
    pub buy: Option<Vec<TmdbWatchProviderItem>>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbWatchProviderItem {
    #[serde(default, deserialize_with = "null_to_default")]
    pub logo_path: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub provider_id: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub provider_name: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub display_priority: i32,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbAlternativeTitlesResponse {
    #[serde(default)]
    pub titles: Option<Vec<TmdbAlternativeTitleItem>>,
    #[serde(default)]
    pub results: Option<Vec<TmdbAlternativeTitleItem>>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbAlternativeTitleItem {
    #[serde(default, deserialize_with = "null_to_default")]
    pub iso_3166_1: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub title: String,
    #[serde(rename = "type", default)]
    pub title_type: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbTvSeasonBrief {
    #[serde(default, deserialize_with = "null_to_default")]
    pub id: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub name: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub season_number: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub episode_count: i32,
    #[serde(default)]
    pub poster_path: Option<String>,
    #[serde(default)]
    pub air_date: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbTvSeasonDetails {
    #[serde(default, deserialize_with = "null_to_default")]
    pub id: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub name: String,
    #[serde(default)]
    pub overview: Option<String>,
    #[serde(default, deserialize_with = "null_to_default")]
    pub season_number: i32,
    #[serde(default)]
    pub poster_path: Option<String>,
    #[serde(default)]
    pub episodes: Option<Vec<TmdbEpisode>>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbEpisode {
    #[serde(default, deserialize_with = "null_to_default")]
    pub id: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub name: String,
    #[serde(default)]
    pub overview: Option<String>,
    #[serde(default, deserialize_with = "null_to_default")]
    pub episode_number: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub season_number: i32,
    #[serde(default)]
    pub still_path: Option<String>,
    #[serde(default)]
    pub air_date: Option<String>,
    #[serde(default, deserialize_with = "null_to_default")]
    pub vote_average: f64,
    #[serde(default)]
    pub runtime: Option<i32>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbCountry {
    #[serde(default, deserialize_with = "null_to_default")]
    pub iso_3166_1: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub name: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbReview {
    #[serde(default, deserialize_with = "null_to_default")]
    pub id: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub author: String,
    #[serde(default)]
    pub author_details: Option<TmdbAuthorDetails>,
    #[serde(default, deserialize_with = "null_to_default")]
    pub content: String,
    #[serde(default)]
    pub created_at: Option<String>,
    #[serde(default)]
    pub url: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbAuthorDetails {
    #[serde(default)]
    pub name: Option<String>,
    #[serde(default)]
    pub username: Option<String>,
    #[serde(default)]
    pub avatar_path: Option<String>,
    #[serde(default)]
    pub rating: Option<f64>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbMovieDetails {
    #[serde(default, deserialize_with = "null_to_default")]
    pub id: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub title: String,
    #[serde(default)]
    pub overview: Option<String>,
    #[serde(default)]
    pub poster_path: Option<String>,
    #[serde(default)]
    pub backdrop_path: Option<String>,
    #[serde(default, deserialize_with = "null_to_default")]
    pub vote_average: f64,
    #[serde(default)]
    pub release_date: Option<String>,
    #[serde(default)]
    pub runtime: Option<i32>,
    #[serde(default)]
    pub genres: Option<Vec<TmdbGenre>>,
    #[serde(default)]
    pub credits: Option<TmdbCredits>,
    #[serde(default)]
    pub videos: Option<TmdbVideoResponse>,
    #[serde(default)]
    pub images: Option<TmdbImageResponse>,
    #[serde(default)]
    pub release_dates: Option<TmdbReleaseDatesResponse>,
    #[serde(default)]
    pub belongs_to_collection: Option<TmdbCollectionBrief>,
    #[serde(default)]
    pub production_companies: Option<Vec<TmdbCompany>>,
    #[serde(default)]
    pub similar: Option<TmdbResponse<TmdbMovie>>,
    #[serde(default)]
    pub recommendations: Option<TmdbResponse<TmdbMovie>>,
    #[serde(rename = "watch/providers", default)]
    pub watch_providers: Option<TmdbWatchProvidersResponse>,
    #[serde(default)]
    pub alternative_titles: Option<TmdbAlternativeTitlesResponse>,
    #[serde(default)]
    pub imdb_id: Option<String>,
    #[serde(default)]
    pub external_ids: Option<TmdbExternalIds>,
    #[serde(default)]
    pub tagline: Option<String>,
    #[serde(default)]
    pub status: Option<String>,
    #[serde(default)]
    pub original_language: Option<String>,
    #[serde(default)]
    pub original_title: Option<String>,
    #[serde(default)]
    pub budget: Option<i64>,
    #[serde(default)]
    pub revenue: Option<i64>,
    #[serde(default)]
    pub production_countries: Option<Vec<TmdbCountry>>,
    #[serde(default)]
    pub reviews: Option<TmdbResponse<TmdbReview>>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbTvShowDetails {
    #[serde(default, deserialize_with = "null_to_default")]
    pub id: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub name: String,
    #[serde(default)]
    pub overview: Option<String>,
    #[serde(default)]
    pub poster_path: Option<String>,
    #[serde(default)]
    pub backdrop_path: Option<String>,
    #[serde(default, deserialize_with = "null_to_default")]
    pub vote_average: f64,
    #[serde(default)]
    pub first_air_date: Option<String>,
    #[serde(default)]
    pub episode_run_time: Option<Vec<i32>>,
    #[serde(default)]
    pub genres: Option<Vec<TmdbGenre>>,
    #[serde(default)]
    pub credits: Option<TmdbCredits>,
    #[serde(default)]
    pub videos: Option<TmdbVideoResponse>,
    #[serde(default)]
    pub images: Option<TmdbImageResponse>,
    #[serde(default)]
    pub content_ratings: Option<TmdbContentRatingsResponse>,
    #[serde(default)]
    pub production_companies: Option<Vec<TmdbCompany>>,
    #[serde(default)]
    pub networks: Option<Vec<TmdbCompany>>,
    #[serde(default)]
    pub similar: Option<TmdbResponse<TmdbTvShow>>,
    #[serde(default)]
    pub recommendations: Option<TmdbResponse<TmdbTvShow>>,
    #[serde(default)]
    pub seasons: Option<Vec<TmdbTvSeasonBrief>>,
    #[serde(rename = "watch/providers", default)]
    pub watch_providers: Option<TmdbWatchProvidersResponse>,
    #[serde(default)]
    pub alternative_titles: Option<TmdbAlternativeTitlesResponse>,
    #[serde(default)]
    pub external_ids: Option<TmdbExternalIds>,
    #[serde(default)]
    pub tagline: Option<String>,
    #[serde(default)]
    pub status: Option<String>,
    #[serde(default)]
    pub original_language: Option<String>,
    #[serde(default)]
    pub original_name: Option<String>,
    #[serde(default)]
    pub production_countries: Option<Vec<TmdbCountry>>,
    #[serde(default)]
    pub reviews: Option<TmdbResponse<TmdbReview>>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbPersonDetails {
    #[serde(default, deserialize_with = "null_to_default")]
    pub id: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub name: String,
    #[serde(default)]
    pub biography: Option<String>,
    #[serde(default)]
    pub profile_path: Option<String>,
    #[serde(default)]
    pub birthday: Option<String>,
    #[serde(default)]
    pub place_of_birth: Option<String>,
    #[serde(default)]
    pub movie_credits: Option<TmdbPersonMovieCredits>,
    #[serde(default)]
    pub tv_credits: Option<TmdbPersonTvCredits>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbPersonMovieCredits {
    #[serde(default)]
    pub cast: Option<Vec<TmdbMovie>>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TmdbPersonTvCredits {
    #[serde(default)]
    pub cast: Option<Vec<TmdbTvShow>>,
}

// ── Fanart.tv DTOs ───────────────────────────────────────────────────────────

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct FanartImage {
    #[serde(default, deserialize_with = "null_to_default")]
    pub id: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub url: String,
    #[serde(default)]
    pub lang: Option<String>,
    #[serde(default)]
    pub likes: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct FanartMovieResponse {
    #[serde(default)]
    pub name: Option<String>,
    #[serde(default)]
    pub tmdb_id: Option<String>,
    #[serde(default)]
    pub imdb_id: Option<String>,
    #[serde(default)]
    pub moviebackground: Option<Vec<FanartImage>>,
    #[serde(default)]
    pub movie4kbackground: Option<Vec<FanartImage>>,
    #[serde(default)]
    pub hdmovielogo: Option<Vec<FanartImage>>,
    #[serde(default)]
    pub movielogo: Option<Vec<FanartImage>>,
    #[serde(default)]
    pub movieposter: Option<Vec<FanartImage>>,
    #[serde(default)]
    pub moviethumb: Option<Vec<FanartImage>>,
    #[serde(default)]
    pub moviebanner: Option<Vec<FanartImage>>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct FanartTvResponse {
    #[serde(default)]
    pub name: Option<String>,
    #[serde(default)]
    pub thetvdb_id: Option<String>,
    #[serde(default)]
    pub showbackground: Option<Vec<FanartImage>>,
    #[serde(default)]
    pub seasonposter: Option<Vec<FanartImage>>,
    #[serde(default)]
    pub hdtvlogo: Option<Vec<FanartImage>>,
    #[serde(default)]
    pub clearlogo: Option<Vec<FanartImage>>,
    #[serde(default)]
    pub tvposter: Option<Vec<FanartImage>>,
    #[serde(default)]
    pub tvbanner: Option<Vec<FanartImage>>,
    #[serde(default)]
    pub tvthumb: Option<Vec<FanartImage>>,
}

// ── IMDb (api.imdbapi.dev) DTOs ──────────────────────────────────────────────

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ImdbTitleResponse {
    #[serde(default, deserialize_with = "null_to_default")]
    pub titles: Vec<ImdbTitle>,
    #[serde(default)]
    pub total_count: Option<i32>,
    #[serde(default)]
    pub next_page_token: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ImdbTitle {
    #[serde(default, deserialize_with = "null_to_default")]
    pub id: String,
    #[serde(rename = "type", default)]
    pub title_type: Option<String>,
    #[serde(default)]
    pub is_adult: Option<bool>,
    #[serde(default)]
    pub primary_title: Option<String>,
    #[serde(default)]
    pub original_title: Option<String>,
    #[serde(default)]
    pub primary_image: Option<ImdbImage>,
    #[serde(default)]
    pub start_year: Option<i32>,
    #[serde(default)]
    pub end_year: Option<i32>,
    #[serde(default)]
    pub runtime_seconds: Option<i32>,
    #[serde(default)]
    pub genres: Option<Vec<String>>,
    #[serde(default)]
    pub rating: Option<ImdbRating>,
    #[serde(default)]
    pub metacritic: Option<ImdbMetacritic>,
    #[serde(default)]
    pub plot: Option<String>,
    #[serde(default)]
    pub directors: Option<Vec<ImdbName>>,
    #[serde(default)]
    pub writers: Option<Vec<ImdbName>>,
    #[serde(default)]
    pub stars: Option<Vec<ImdbName>>,
    #[serde(default)]
    pub origin_countries: Option<Vec<ImdbCountry>>,
    #[serde(default)]
    pub spoken_languages: Option<Vec<ImdbLanguage>>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ImdbImage {
    #[serde(default)]
    pub url: Option<String>,
    #[serde(default)]
    pub width: Option<i32>,
    #[serde(default)]
    pub height: Option<i32>,
    #[serde(rename = "type", default)]
    pub image_type: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ImdbRating {
    #[serde(default)]
    pub aggregate_rating: Option<f64>,
    #[serde(default)]
    pub vote_count: Option<i32>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ImdbMetacritic {
    #[serde(default)]
    pub url: Option<String>,
    #[serde(default)]
    pub score: Option<i32>,
    #[serde(default)]
    pub review_count: Option<i32>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ImdbPrecisionDate {
    #[serde(default, deserialize_with = "null_to_default")]
    pub year: i32,
    #[serde(default)]
    pub month: Option<i32>,
    #[serde(default)]
    pub day: Option<i32>,
}

impl ImdbPrecisionDate {
    pub fn to_release_date_string(&self) -> String {
        match (self.month, self.day) {
            (Some(m), Some(d)) => format!("{:04}-{:02}-{:02}", self.year, m, d),
            (Some(m), None) => format!("{:04}-{:02}-01", self.year, m),
            _ => format!("{:04}-01-01", self.year),
        }
    }
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ImdbNameMeterRanking {
    #[serde(default, deserialize_with = "null_to_default")]
    pub current_rank: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub change_direction: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub difference: i32,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ImdbName {
    #[serde(default, deserialize_with = "null_to_default")]
    pub id: String,
    #[serde(default)]
    pub display_name: Option<String>,
    #[serde(default)]
    pub alternative_names: Option<Vec<String>>,
    #[serde(default)]
    pub primary_image: Option<ImdbImage>,
    #[serde(default)]
    pub primary_professions: Option<Vec<String>>,
    #[serde(default)]
    pub biography: Option<String>,
    #[serde(default)]
    pub height_cm: Option<i32>,
    #[serde(default)]
    pub birth_name: Option<String>,
    #[serde(default)]
    pub birth_date: Option<ImdbPrecisionDate>,
    #[serde(default)]
    pub birth_location: Option<String>,
    #[serde(default)]
    pub death_date: Option<ImdbPrecisionDate>,
    #[serde(default)]
    pub death_location: Option<String>,
    #[serde(default)]
    pub death_reason: Option<String>,
    #[serde(default)]
    pub meter_ranking: Option<ImdbNameMeterRanking>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct ImdbCountry {
    #[serde(default, deserialize_with = "null_to_default")]
    pub code: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub name: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct ImdbLanguage {
    #[serde(default, deserialize_with = "null_to_default")]
    pub code: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub name: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ImdbCreditsResponse {
    #[serde(default, deserialize_with = "null_to_default")]
    pub credits: Vec<ImdbCredit>,
    #[serde(default)]
    pub total_count: Option<i32>,
    #[serde(default)]
    pub next_page_token: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ImdbCredit {
    #[serde(default)]
    pub title: Option<ImdbTitle>,
    #[serde(default)]
    pub name: Option<ImdbName>,
    #[serde(default)]
    pub category: Option<String>,
    #[serde(default)]
    pub characters: Option<Vec<String>>,
    #[serde(default)]
    pub episode_count: Option<i32>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ImdbEpisodesResponse {
    #[serde(default, deserialize_with = "null_to_default")]
    pub episodes: Vec<ImdbEpisode>,
    #[serde(default)]
    pub total_count: Option<i32>,
    #[serde(default)]
    pub next_page_token: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ImdbEpisode {
    #[serde(default, deserialize_with = "null_to_default")]
    pub id: String,
    #[serde(default)]
    pub title: Option<String>,
    #[serde(default)]
    pub primary_image: Option<ImdbImage>,
    #[serde(default)]
    pub season: Option<String>,
    #[serde(default)]
    pub episode_number: Option<i32>,
    #[serde(default)]
    pub runtime_seconds: Option<i32>,
    #[serde(default)]
    pub plot: Option<String>,
    #[serde(default)]
    pub rating: Option<ImdbRating>,
    #[serde(default)]
    pub release_date: Option<ImdbPrecisionDate>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct ImdbSeasonsResponse {
    #[serde(default, deserialize_with = "null_to_default")]
    pub seasons: Vec<ImdbSeason>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ImdbSeason {
    #[serde(default, deserialize_with = "null_to_default")]
    pub season: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub episode_count: i32,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ImdbBoxOffice {
    #[serde(default)]
    pub domestic_gross: Option<ImdbMoney>,
    #[serde(default)]
    pub worldwide_gross: Option<ImdbMoney>,
    #[serde(default)]
    pub opening_weekend_gross: Option<ImdbOpeningWeekendGross>,
    #[serde(default)]
    pub production_budget: Option<ImdbMoney>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct ImdbMoney {
    #[serde(default, deserialize_with = "string_or_number")]
    pub amount: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub currency: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ImdbOpeningWeekendGross {
    #[serde(default, deserialize_with = "null_to_default")]
    pub gross: ImdbMoney,
    #[serde(default, deserialize_with = "null_to_default")]
    pub weekend_end_date: ImdbPrecisionDate,
}

// ── Subtitles DTOs ───────────────────────────────────────────────────────────

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct SubtitleSearchItem {
    #[serde(default, deserialize_with = "null_to_default")]
    pub id: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub title: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub language: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub language_code: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub release: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub download_count: i32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub rating: f32,
    #[serde(default, deserialize_with = "null_to_default")]
    pub download_url: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub source: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub is_hearing_impaired: bool,
    #[serde(default, deserialize_with = "null_to_default")]
    pub format: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct OpenSubtitlesSearchResponse {
    #[serde(default)]
    pub total_pages: Option<i32>,
    #[serde(default)]
    pub total_count: Option<i32>,
    #[serde(default)]
    pub data: Option<Vec<OpenSubtitleData>>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct OpenSubtitleData {
    #[serde(default)]
    pub id: Option<String>,
    #[serde(rename = "type", default)]
    pub item_type: Option<String>,
    #[serde(default)]
    pub attributes: Option<OpenSubtitleAttributes>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct OpenSubtitleAttributes {
    #[serde(default)]
    pub subtitle_id: Option<String>,
    #[serde(default)]
    pub language: Option<String>,
    #[serde(default)]
    pub download_count: Option<i32>,
    #[serde(default)]
    pub ratings: Option<f32>,
    #[serde(default)]
    pub release: Option<String>,
    #[serde(default)]
    pub feature_details: Option<OpenSubtitleFeatureDetails>,
    #[serde(default)]
    pub files: Option<Vec<OpenSubtitleFile>>,
    #[serde(default)]
    pub hearing_impaired: Option<bool>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct OpenSubtitleFeatureDetails {
    #[serde(default)]
    pub title: Option<String>,
    #[serde(default)]
    pub movie_name: Option<String>,
    #[serde(default)]
    pub year: Option<i32>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct OpenSubtitleFile {
    #[serde(default)]
    pub file_id: Option<i64>,
    #[serde(default)]
    pub cd_number: Option<i32>,
    #[serde(default)]
    pub file_name: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct OpenSubtitlesDownloadRequest {
    pub file_id: i64,
    pub sub_format: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct OpenSubtitlesDownloadResponse {
    #[serde(default)]
    pub link: Option<String>,
    #[serde(default)]
    pub file_name: Option<String>,
    #[serde(default)]
    pub requests: Option<i32>,
    #[serde(default)]
    pub remaining: Option<i32>,
    #[serde(default)]
    pub message: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct SubdlSearchResponse {
    #[serde(default)]
    pub status: Option<bool>,
    #[serde(default)]
    pub subtitles: Option<Vec<SubdlSubtitleItem>>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct SubdlSubtitleItem {
    #[serde(default)]
    pub release_name: Option<String>,
    #[serde(default)]
    pub name: Option<String>,
    #[serde(default)]
    pub lang: Option<String>,
    #[serde(default)]
    pub author: Option<String>,
    #[serde(default)]
    pub url: Option<String>,
    #[serde(default)]
    pub hi: Option<bool>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct ImdbSuggestResponse {
    #[serde(default)]
    pub d: Option<Vec<ImdbSuggestItem>>,
    #[serde(default)]
    pub q: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct ImdbSuggestItem {
    #[serde(default)]
    pub id: Option<String>,
    #[serde(default)]
    pub l: Option<String>,
    #[serde(default)]
    pub y: Option<i32>,
    #[serde(default)]
    pub s: Option<String>,
    #[serde(default)]
    pub q: Option<String>,
    #[serde(default)]
    pub qid: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct StremioSubtitleResponse {
    #[serde(default)]
    pub subtitles: Option<Vec<StremioSubtitleItem>>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct StremioSubtitleItem {
    #[serde(default)]
    pub id: Option<String>,
    #[serde(default)]
    pub url: Option<String>,
    #[serde(default)]
    pub lang: Option<String>,
    #[serde(default)]
    pub format: Option<String>,
}

// ── Lyrics DTOs ──────────────────────────────────────────────────────────────

#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq, Eq)]
pub struct LyricLine {
    pub time_ms: u64,
    pub text: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct LyricsData {
    pub track_name: String,
    pub artist_name: String,
    pub album_name: Option<String>,
    pub duration_seconds: Option<f64>,
    pub is_synced: bool,
    pub lines: Vec<LyricLine>,
    pub plain_lyrics: Option<String>,
    pub source: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LrcLibResponse {
    #[serde(default, deserialize_with = "null_to_default")]
    pub id: i64,
    #[serde(default)]
    pub track_name: Option<String>,
    #[serde(default)]
    pub artist_name: Option<String>,
    #[serde(default)]
    pub album_name: Option<String>,
    #[serde(default)]
    pub duration: Option<f64>,
    #[serde(default, deserialize_with = "null_to_default")]
    pub instrumental: bool,
    #[serde(default)]
    pub plain_lyrics: Option<String>,
    #[serde(default)]
    pub synced_lyrics: Option<String>,
}

// ── GitHub Update & Highlights DTOs ──────────────────────────────────────────

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct GitHubReleaseDto {
    #[serde(default, deserialize_with = "null_to_default")]
    pub tag_name: String,
    #[serde(default)]
    pub name: Option<String>,
    #[serde(default)]
    pub body: Option<String>,
    #[serde(default)]
    pub published_at: Option<String>,
    #[serde(default)]
    pub html_url: Option<String>,
    #[serde(default, deserialize_with = "null_to_default")]
    pub draft: bool,
    #[serde(default, deserialize_with = "null_to_default")]
    pub prerelease: bool,
    #[serde(default, deserialize_with = "null_to_default")]
    pub assets: Vec<GitHubAssetDto>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct GitHubAssetDto {
    #[serde(default, deserialize_with = "null_to_default")]
    pub name: String,
    #[serde(default, deserialize_with = "null_to_default")]
    pub size: u64,
    #[serde(default, deserialize_with = "null_to_default")]
    pub browser_download_url: String,
    #[serde(default)]
    pub url: Option<String>,
    #[serde(default)]
    pub digest: Option<String>,
    #[serde(default)]
    pub content_type: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq, Eq)]
pub struct ReleaseHighlightInfo {
    pub id: String,
    pub eyebrow: String,
    pub title: String,
    pub description: String,
    pub image_url: Option<String>,
    pub palette_index: usize,
    pub icon_key: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct ReleaseInfo {
    pub current_version_name: String,
    pub current_version_code: i32,
    pub remote_version_name: String,
    pub remote_version_code: i32,
    pub tag_name: String,
    pub release_date: String,
    pub release_url: String,
    pub is_update_available: bool,
    pub cleaned_changelog: String,
    pub raw_markdown: String,
    pub gallery_image_urls: Vec<String>,
    pub highlights: Vec<ReleaseHighlightInfo>,
    pub windows_download_url: Option<String>,
    pub windows_asset_name: Option<String>,
    pub windows_asset_size: u64,
    pub windows_asset_sha256: Option<String>,
}
