package dev.roxy.kryptonplayer.feature.videopicker.composables

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class SavedExploreItem(
    val id: Int,
    val isTv: Boolean,
    val title: String,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val rating: Double = 0.0,
    val year: String? = null,
    val addedAt: Long = System.currentTimeMillis(),
) {
    val key: String get() = exploreItemKey(id, isTv)
}

data class ExploreCustomList(
    val id: String,
    val name: String,
    val itemKeys: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
)

data class ExploreCollectionsSnapshot(
    val watchlist: Map<String, SavedExploreItem> = emptyMap(),
    val favorites: Map<String, SavedExploreItem> = emptyMap(),
    val watched: Set<String> = emptySet(),
    val ratings: Map<String, Int> = emptyMap(),
    val lists: List<ExploreCustomList> = emptyList(),
    val itemsByKey: Map<String, SavedExploreItem> = emptyMap(),
) {
    fun isInWatchlist(key: String): Boolean = key in watchlist
    fun isFavorite(key: String): Boolean = key in favorites
    fun isWatched(key: String): Boolean = key in watched
    fun ratingFor(key: String): Int? = ratings[key]
    fun listsContaining(key: String): List<ExploreCustomList> = lists.filter { key in it.itemKeys }
}

fun exploreItemKey(id: Int, isTv: Boolean): String = if (isTv) "tv:$id" else "movie:$id"

/**
 * Lightweight, R8-safe persistent store for Explore detail actions:
 * Watchlist (Save), Favorites (Like), Custom Lists (+), 1–10 Ratings (Rate), and Watched status.
 * Uses pure `org.json` inside SharedPreferences so zero Room migrations or reflection rules are required.
 */
object ExploreCollectionsStore {
    private const val PREFS_NAME = "krypton_explore_collections"
    private const val KEY_STATE = "state_v1"
    private const val DEFAULT_LIST_ID = "list_want_to_watch"

    private val lock = Any()
    private val _state = MutableStateFlow(ExploreCollectionsSnapshot())
    val state: StateFlow<ExploreCollectionsSnapshot> = _state.asStateFlow()

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context): ExploreCollectionsSnapshot {
        val existing = prefs
        if (existing != null) return _state.value
        synchronized(lock) {
            if (prefs == null) {
                val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                _state.value = readFromPrefs(sp)
                prefs = sp
            }
            return _state.value
        }
    }

    fun toggleWatchlist(context: Context, item: SavedExploreItem): Boolean {
        init(context)
        return mutate { cur ->
            val key = item.key
            val nextWatchlist = cur.watchlist.toMutableMap()
            val added = if (key in nextWatchlist) {
                nextWatchlist.remove(key)
                false
            } else {
                nextWatchlist[key] = item.copy(addedAt = System.currentTimeMillis())
                true
            }
            val nextItems = cur.itemsByKey + (key to item)
            cur.copy(watchlist = nextWatchlist, itemsByKey = nextItems) to added
        }
    }

    fun toggleFavorite(context: Context, item: SavedExploreItem): Boolean {
        init(context)
        return mutate { cur ->
            val key = item.key
            val nextFavs = cur.favorites.toMutableMap()
            val added = if (key in nextFavs) {
                nextFavs.remove(key)
                false
            } else {
                nextFavs[key] = item.copy(addedAt = System.currentTimeMillis())
                true
            }
            val nextItems = cur.itemsByKey + (key to item)
            cur.copy(favorites = nextFavs, itemsByKey = nextItems) to added
        }
    }

    fun toggleWatched(context: Context, item: SavedExploreItem): Boolean {
        init(context)
        return mutate { cur ->
            val key = item.key
            val nextWatched = cur.watched.toMutableSet()
            val marked = if (key in nextWatched) {
                nextWatched.remove(key)
                false
            } else {
                nextWatched.add(key)
                true
            }
            val nextItems = cur.itemsByKey + (key to item)
            cur.copy(watched = nextWatched, itemsByKey = nextItems) to marked
        }
    }

    fun setRating(context: Context, item: SavedExploreItem, score: Int?) {
        init(context)
        mutate { cur ->
            val key = item.key
            val nextRatings = cur.ratings.toMutableMap()
            if (score == null || score !in 1..10) {
                nextRatings.remove(key)
            } else {
                nextRatings[key] = score
            }
            val nextItems = cur.itemsByKey + (key to item)
            cur.copy(ratings = nextRatings, itemsByKey = nextItems) to Unit
        }
    }

    /** Returns `true` if added, `false` if removed, or `null` if the list no longer exists. */
    fun toggleItemInList(context: Context, listId: String, item: SavedExploreItem): Boolean? {
        init(context)
        return mutate { cur ->
            val key = item.key
            var result: Boolean? = null
            val nextLists = cur.lists.map { list ->
                if (list.id != listId) {
                    list
                } else {
                    val mutableKeys = list.itemKeys.toMutableList()
                    if (key in mutableKeys) {
                        mutableKeys.removeAll { it == key }
                        result = false
                    } else {
                        mutableKeys.add(0, key)
                        result = true
                    }
                    list.copy(itemKeys = mutableKeys)
                }
            }
            val nextItems = if (result != null) cur.itemsByKey + (key to item) else cur.itemsByKey
            cur.copy(lists = nextLists, itemsByKey = nextItems) to result
        }
    }

    /** Returns `(list, addedToIt)` where `addedToIt` is false when the item was already in an existing list with that name. */
    fun createList(context: Context, rawName: String, initialItem: SavedExploreItem? = null): Pair<ExploreCustomList, Boolean>? {
        init(context)
        val cleanName = rawName.replace('\n', ' ').trim().take(48)
        if (cleanName.isEmpty()) return null
        return mutate { cur ->
            val existingByName = cur.lists.firstOrNull { it.name.equals(cleanName, ignoreCase = true) }
            if (existingByName != null) {
                if (initialItem != null && initialItem.key !in existingByName.itemKeys) {
                    val updated = existingByName.copy(itemKeys = listOf(initialItem.key) + existingByName.itemKeys)
                    val nextLists = cur.lists.map { if (it.id == existingByName.id) updated else it }
                    val nextItems = cur.itemsByKey + (initialItem.key to initialItem)
                    cur.copy(lists = nextLists, itemsByKey = nextItems) to (updated to true)
                } else {
                    cur to (existingByName to false)
                }
            } else {
                val created = ExploreCustomList(
                    id = "list_${UUID.randomUUID().toString().take(8)}",
                    name = cleanName,
                    itemKeys = initialItem?.let { listOf(it.key) } ?: emptyList(),
                )
                val nextItems = if (initialItem != null) {
                    cur.itemsByKey + (initialItem.key to initialItem)
                } else {
                    cur.itemsByKey
                }
                cur.copy(lists = cur.lists + created, itemsByKey = nextItems) to (created to (initialItem != null))
            }
        }
    }

    fun deleteList(context: Context, listId: String) {
        init(context)
        mutate { cur ->
            cur.copy(lists = cur.lists.filterNot { it.id == listId }) to Unit
        }
    }

    private fun <T> mutate(block: (ExploreCollectionsSnapshot) -> Pair<ExploreCollectionsSnapshot, T>): T {
        synchronized(lock) {
            val (next, result) = block(_state.value)
            _state.value = next
            writeToPrefs(prefs, next)
            return result
        }
    }

    private fun readFromPrefs(sp: SharedPreferences): ExploreCollectionsSnapshot {
        val raw = sp.getString(KEY_STATE, null) ?: return seedDefault()
        return runCatching {
            val root = JSONObject(raw)
            val itemsByKey = readItemMap(root.optJSONObject("itemsByKey"))
            val watchlist = readItemMap(root.optJSONObject("watchlist"))
            val favorites = readItemMap(root.optJSONObject("favorites"))
            val watched = buildSet {
                val arr = root.optJSONArray("watched")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        arr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                    }
                }
            }
            val ratings = buildMap {
                val obj = root.optJSONObject("ratings")
                obj?.keys()?.forEach { k ->
                    val score = obj.optInt(k, 0)
                    if (score in 1..10) put(k, score)
                }
            }
            val lists = buildList {
                val arr = root.optJSONArray("lists")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val id = o.optString("id").takeIf { it.isNotBlank() } ?: continue
                        val name = o.optString("name").takeIf { it.isNotBlank() } ?: continue
                        val keys = buildList {
                            val kArr = o.optJSONArray("itemKeys")
                            if (kArr != null) {
                                for (j in 0 until kArr.length()) {
                                    kArr.optString(j).takeIf { it.isNotBlank() }?.let(::add)
                                }
                            }
                        }
                        add(
                            ExploreCustomList(
                                id = id,
                                name = name,
                                itemKeys = keys,
                                createdAt = o.optLong("createdAt", 0L),
                            ),
                        )
                    }
                }
            }

            ExploreCollectionsSnapshot(
                watchlist = watchlist,
                favorites = favorites,
                watched = watched,
                ratings = ratings,
                lists = lists,
                itemsByKey = itemsByKey + watchlist + favorites,
            )
        }.getOrElse { seedDefault() }
    }

    private fun seedDefault(): ExploreCollectionsSnapshot = ExploreCollectionsSnapshot(
        lists = listOf(ExploreCustomList(id = DEFAULT_LIST_ID, name = "Want to Watch")),
    )

    private fun writeToPrefs(sp: SharedPreferences?, snap: ExploreCollectionsSnapshot) {
        sp ?: return
        runCatching {
            val root = JSONObject().apply {
                put("itemsByKey", writeItemMap(snap.itemsByKey))
                put("watchlist", writeItemMap(snap.watchlist))
                put("favorites", writeItemMap(snap.favorites))
                put("watched", JSONArray(snap.watched.toList()))
                val ratingsObj = JSONObject()
                snap.ratings.forEach { (k, v) -> ratingsObj.put(k, v) }
                put("ratings", ratingsObj)
                val listsArr = JSONArray()
                snap.lists.forEach { list ->
                    listsArr.put(
                        JSONObject()
                            .put("id", list.id)
                            .put("name", list.name)
                            .put("itemKeys", JSONArray(list.itemKeys))
                            .put("createdAt", list.createdAt),
                    )
                }
                put("lists", listsArr)
            }
            sp.edit().putString(KEY_STATE, root.toString()).apply()
        }
    }

    private fun readItemMap(obj: JSONObject?): Map<String, SavedExploreItem> {
        if (obj == null) return emptyMap()
        return buildMap {
            obj.keys().forEach { key ->
                val o = obj.optJSONObject(key) ?: return@forEach
                val id = o.optInt("id", -1)
                if (id < 0) return@forEach
                val title = o.optString("title").takeIf { it.isNotBlank() } ?: return@forEach
                val item = SavedExploreItem(
                    id = id,
                    isTv = o.optBoolean("isTv", false),
                    title = title,
                    posterPath = o.optString("posterPath").takeIf { it.isNotBlank() && it != "null" },
                    backdropPath = o.optString("backdropPath").takeIf { it.isNotBlank() && it != "null" },
                    rating = o.optDouble("rating", 0.0),
                    year = o.optString("year").takeIf { it.isNotBlank() && it != "null" },
                    addedAt = o.optLong("addedAt", 0L),
                )
                put(item.key, item)
            }
        }
    }

    private fun writeItemMap(map: Map<String, SavedExploreItem>): JSONObject = JSONObject().apply {
        map.forEach { (k, item) ->
            put(
                k,
                JSONObject()
                    .put("id", item.id)
                    .put("isTv", item.isTv)
                    .put("title", item.title)
                    .put("posterPath", item.posterPath ?: JSONObject.NULL)
                    .put("backdropPath", item.backdropPath ?: JSONObject.NULL)
                    .put("rating", if (item.rating.isFinite()) item.rating else 0.0)
                    .put("year", item.year ?: JSONObject.NULL)
                    .put("addedAt", item.addedAt),
            )
        }
    }
}
