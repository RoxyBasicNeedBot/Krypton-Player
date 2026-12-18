package dev.roxy.kryptonplayer.core.data.network

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.roxy.kryptonplayer.core.data.network.models.ImdbAwardEvent
import dev.roxy.kryptonplayer.core.data.network.models.ImdbAwardNomination
import dev.roxy.kryptonplayer.core.data.network.models.ImdbAwardNominationStats
import dev.roxy.kryptonplayer.core.data.network.models.ImdbAwardNominationsResponse
import dev.roxy.kryptonplayer.core.data.network.models.ImdbBoxOffice
import dev.roxy.kryptonplayer.core.data.network.models.ImdbCertificate
import dev.roxy.kryptonplayer.core.data.network.models.ImdbCountry
import dev.roxy.kryptonplayer.core.data.network.models.ImdbMetacritic
import dev.roxy.kryptonplayer.core.data.network.models.ImdbMoney
import dev.roxy.kryptonplayer.core.data.network.models.ImdbName
import dev.roxy.kryptonplayer.core.data.network.models.ImdbOpeningWeekendGross
import dev.roxy.kryptonplayer.core.data.network.models.ImdbPrecisionDate
import dev.roxy.kryptonplayer.core.data.network.models.ImdbParentsGuideItem
import dev.roxy.kryptonplayer.core.data.network.models.ImdbParentsGuideResponse
import dev.roxy.kryptonplayer.core.data.network.models.ImdbParentsGuideReview
import dev.roxy.kryptonplayer.core.data.network.models.ImdbParentsGuideSeverity
import dev.roxy.kryptonplayer.core.data.network.models.ImdbRating
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class ImdbWebBundle(
    val rating: ImdbRating? = null,
    val metacritic: ImdbMetacritic? = null,
    val awardNominations: ImdbAwardNominationsResponse? = null,
    val parentsGuide: ImdbParentsGuideResponse? = null,
    val boxOffice: ImdbBoxOffice? = null,
    val certificates: List<ImdbCertificate> = emptyList(),
    val criticOutlets: List<String> = emptyList(),
    val criticReviewsCount: Int = 0
)

/**
 * Fallback extractor backed directly by public IMDb pages (`__NEXT_DATA__` JSON hydration)
 * so Parents' Guide, Awards, Metacritic, Critic Outlets, and Ratings still load cleanly even when
 * third-party REST mirrors like api.imdbapi.dev are offline or incomplete.
 */
@Singleton
class ImdbWebExtractor @Inject constructor() {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(9, TimeUnit.SECONDS)
        .readTimeout(11, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val browserUserAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private fun fetchHtml(url: String): String? {
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", browserUserAgent)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
                .header("Upgrade-Insecure-Requests", "1")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching null
                response.body?.string()
            }
        }.getOrNull()
    }

    private fun fetchParentsGuideGraphQl(cleanId: String): List<ImdbParentsGuideItem> {
        val query = """
            query {
              title(id: "$cleanId") {
                parentsGuide {
                  categories {
                    category { id text }
                    severity { id text votedFor }
                    severityBreakdown { id text voteType votedFor }
                    totalSeverityVotes
                    guideItems(first: 15) {
                      edges {
                        node {
                          isSpoiler
                          text { plainText }
                        }
                      }
                      total
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val payloadObj = JsonObject().apply { addProperty("query", query) }
        return runCatching {
            val req = Request.Builder()
                .url("https://caching.graphql.imdb.com/")
                .header("User-Agent", browserUserAgent)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("Origin", "https://www.imdb.com")
                .header("Referer", "https://www.imdb.com/title/$cleanId/parentalguide/")
                .post(payloadObj.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                val raw = resp.body?.string()?.takeIf { it.isNotBlank() } ?: return@runCatching emptyList()
                val json = JsonParser.parseString(raw).asJsonObject
                val titleNode = json.obj("data")?.obj("title") ?: return@runCatching emptyList()
                parseParentsGuideFromNextData(titleNode)
            }
        }.getOrDefault(emptyList())
    }

    private fun extractNextDataJson(html: String): JsonObject? {
        val match = Regex(
            """<script[^>]+id=["']__NEXT_DATA__["'][^>]*>([\s\S]*?)</script>""",
            RegexOption.IGNORE_CASE
        ).find(html) ?: return null
        val payload = match.groupValues.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return runCatching {
            JsonParser.parseString(payload).asJsonObject
        }.getOrNull()
    }

    suspend fun fetchParentsGuide(imdbId: String): ImdbParentsGuideResponse? = withContext(Dispatchers.IO) {
        val cleanId = imdbId.trim().lowercase(Locale.US)
        if (!cleanId.startsWith("tt")) return@withContext null

        coroutineScope {
            val graphQlDeferred = async { fetchParentsGuideGraphQl(cleanId) }
            val htmlDeferred = async {
                fetchHtml("https://www.imdb.com/title/$cleanId/parentalguide/")
                    ?: fetchHtml("https://m.imdb.com/title/$cleanId/parentalguide/")
            }

            val graphQlItems = graphQlDeferred.await()
            val html = htmlDeferred.await()
            val htmlJsonItems = html?.let(::extractNextDataJson)?.let(::parseParentsGuideFromNextData).orEmpty()
            val regexHtmlItems = if (htmlJsonItems.isEmpty() && html != null) {
                parseParentsGuideFromHtml(html)
            } else {
                emptyList()
            }

            val merged = mergeParentsGuideLists(
                graphQlItems,
                mergeParentsGuideLists(htmlJsonItems, regexHtmlItems)
            )
            if (merged.isEmpty()) return@coroutineScope null
            ImdbParentsGuideResponse(parentsGuide = merged)
        }
    }

    suspend fun fetchTitleBundle(imdbId: String): ImdbWebBundle = withContext(Dispatchers.IO) {
        val cleanId = imdbId.trim().lowercase(Locale.US)
        if (!cleanId.startsWith("tt")) return@withContext ImdbWebBundle()

        coroutineScope {
            val mainDeferred = async { fetchHtml("https://www.imdb.com/title/$cleanId/")?.let(::extractNextDataJson) }
            val awardsDeferred = async { fetchHtml("https://www.imdb.com/title/$cleanId/awards/")?.let(::extractNextDataJson) }
            val externalReviewsDeferred = async { fetchHtml("https://www.imdb.com/title/$cleanId/externalreviews/") }

            val mainJson = mainDeferred.await()
            val awardsJson = awardsDeferred.await()
            val externalHtml = externalReviewsDeferred.await()
            val externalJson = externalHtml?.let(::extractNextDataJson)

            val rating = mainJson?.let(::extractRatingFromNextData)
            val metacritic = mainJson?.let(::extractMetacriticFromNextData)
            val awards = extractAwardsFromNextData(awardsJson ?: mainJson, mainJson)
            val mainGuideItems = mainJson?.let(::parseParentsGuideFromNextData).orEmpty()
            val mainGuide = mainGuideItems.takeIf { it.isNotEmpty() }?.let { ImdbParentsGuideResponse(it) }
            val boxOffice = mainJson?.let(::extractBoxOfficeFromNextData)
            val certificates = mainJson?.let(::extractCertificatesFromNextData).orEmpty()
            val (outletsJson, externalTotalJson) = extractCriticOutlets(externalJson ?: mainJson)
            val (outletsHtml, externalTotalHtml) = if (outletsJson.isEmpty() && externalHtml != null) {
                extractCriticOutletsFromHtml(externalHtml)
            } else {
                emptyList<String>() to 0
            }
            val finalOutlets = outletsJson.ifEmpty { outletsHtml }
            val finalExternalTotal = maxOf(externalTotalJson, externalTotalHtml, finalOutlets.size)

            ImdbWebBundle(
                rating = rating,
                metacritic = metacritic,
                awardNominations = awards,
                parentsGuide = mainGuide,
                boxOffice = boxOffice,
                certificates = certificates,
                criticOutlets = finalOutlets,
                criticReviewsCount = finalExternalTotal
            )
        }
    }

    private fun parseParentsGuideFromNextData(root: JsonObject): List<ImdbParentsGuideItem> {
        val pageProps = root.obj("props")?.obj("pageProps") ?: root
        val collected = linkedMapOf<String, ImdbParentsGuideItem>()

        fun visit(element: JsonElement) {
            when {
                element.isJsonObject -> {
                    val obj = element.asJsonObject
                    parseCandidateParentsGuideCategory(obj)?.let { parsed ->
                        val existing = collected[parsed.category]
                        collected[parsed.category] = if (existing == null) {
                            parsed
                        } else {
                            mergeParentsGuideItem(existing, parsed)
                        }
                    }
                    for ((_, value) in obj.entrySet()) {
                        visit(value)
                    }
                }
                element.isJsonArray -> {
                    for (child in element.asJsonArray) {
                        visit(child)
                    }
                }
            }
        }

        visit(pageProps)
        return collected.values.toList()
    }

    private fun parseCandidateParentsGuideCategory(obj: JsonObject): ImdbParentsGuideItem? {
        val rawCat = obj.str("category")
            ?: obj.obj("category")?.str("id")
            ?: obj.obj("category")?.str("text")
            ?: return null

        val canonical = mapCategoryName(rawCat) ?: return null

        val hasAdvisoryFields = obj.has("severity") ||
            obj.has("severitySummary") ||
            obj.has("severityBreakdowns") ||
            obj.has("severityBreakdown") ||
            obj.has("totalSeverityVotes") ||
            obj.has("guideItems") ||
            obj.has("votes") ||
            (obj.has("items") && obj.get("items").isJsonArray)
        if (!hasAdvisoryFields) return null

        val breakdowns = mutableListOf<ImdbParentsGuideSeverity>()

        val breakdownArray = obj.arr("severityBreakdowns")
            ?: obj.arr("severityBreakdown")
            ?: obj.obj("severitySummary")?.arr("breakdown")
            ?: obj.obj("severitySummary")?.arr("severityBreakdowns")
        breakdownArray?.forEach { sevEl ->
            val sevObj = sevEl.asObjOrNull() ?: return@forEach
            val level = normalizeSeverity(
                sevObj.str("severityLevel")
                    ?: sevObj.obj("severityLevel")?.str("id")
                    ?: sevObj.obj("severityLevel")?.str("text")
                    ?: sevObj.str("voteType")
                    ?: sevObj.obj("severity")?.str("id")
                    ?: sevObj.obj("severity")?.str("text")
                    ?: sevObj.str("text")
                    ?: sevObj.str("id")
                    ?: sevObj.str("level")
            )
            val count = sevObj.int("voteCount")
                ?: sevObj.int("votedFor")
                ?: sevObj.int("votes")
                ?: 0
            if (level != null) breakdowns.add(ImdbParentsGuideSeverity(level, count))
        }

        val votesObj = obj.obj("votes") ?: obj.obj("severitySummary")?.obj("votes")
        if (breakdowns.isEmpty() && votesObj != null) {
            listOf(
                "None" to (votesObj.int("noneVotes") ?: votesObj.int("none") ?: 0),
                "Mild" to (votesObj.int("mildVotes") ?: votesObj.int("mild") ?: 0),
                "Moderate" to (votesObj.int("moderateVotes") ?: votesObj.int("moderate") ?: 0),
                "Severe" to (votesObj.int("severeVotes") ?: votesObj.int("severe") ?: 0)
            ).forEach { (lvl, cnt) ->
                if (cnt > 0) breakdowns.add(ImdbParentsGuideSeverity(lvl, cnt))
            }
        }

        val summaryLevel = normalizeSeverity(
            obj.obj("severitySummary")?.str("severity")
                ?: obj.obj("severitySummary")?.str("severityLevel")
                ?: obj.obj("severitySummary")?.obj("severityLevel")?.str("text")
                ?: obj.obj("severitySummary")?.obj("severityLevel")?.str("id")
                ?: obj.str("severity")
                ?: obj.obj("severity")?.str("text")
                ?: obj.obj("severity")?.str("id")
        )
        if (breakdowns.isEmpty() && summaryLevel != null) {
            val total = obj.obj("severitySummary")?.int("voteCount")
                ?: obj.obj("severity")?.int("votedFor")
                ?: obj.int("totalSeverityVotes")
                ?: 1
            breakdowns.add(ImdbParentsGuideSeverity(summaryLevel, total.coerceAtLeast(1)))
        } else if (summaryLevel != null && breakdowns.none { it.severityLevel.equals(summaryLevel, ignoreCase = true) }) {
            breakdowns.add(ImdbParentsGuideSeverity(summaryLevel, 1))
        }

        val reviews = mutableListOf<ImdbParentsGuideReview>()
        val itemContainers = listOfNotNull(
            obj.arr("guideItems"),
            obj.arr("items"),
            obj.arr("reviews"),
            obj.obj("guideItems")?.arr("edges"),
            obj.obj("items")?.arr("edges")
        )
        for (array in itemContainers) {
            for (el in array) {
                val rawItem = el.asObjOrNull() ?: continue
                val node = rawItem.obj("node") ?: rawItem
                val text = (
                    node.str("text")
                        ?: node.obj("text")?.str("plainText")
                        ?: node.obj("text")?.str("plaidHtml")
                        ?: node.str("description")
                    )?.let(::cleanHtmlText)?.takeIf { it.isNotBlank() } ?: continue
                val isSpoiler = node.bool("isSpoiler")
                    ?: node.bool("spoiler")
                    ?: false
                if (reviews.none { it.text == text }) {
                    reviews.add(ImdbParentsGuideReview(text = text, isSpoiler = isSpoiler))
                }
            }
        }

        return ImdbParentsGuideItem(
            category = canonical,
            severityBreakdowns = breakdowns,
            reviews = reviews
        )
    }

    private fun parseParentsGuideFromHtml(html: String): List<ImdbParentsGuideItem> {
        val sectionMap = listOf(
            "SEXUAL_CONTENT" to listOf("sub-section-nudity", "advisory-nudity", "sex-and-nudity", "Sex &amp; Nudity", "Sex & Nudity", "Sex and nudity"),
            "VIOLENCE" to listOf("sub-section-violence", "advisory-violence", "violence-and-gore", "Violence &amp; Gore", "Violence & Gore", "Violence and gore"),
            "PROFANITY" to listOf("sub-section-profanity", "advisory-profanity", "profanity", "Profanity"),
            "ALCOHOL_DRUGS" to listOf("sub-section-alcohol", "advisory-alcohol", "alcohol-drugs", "Alcohol, Drugs &amp; Smoking", "Alcohol, Drugs & Smoking", "Alcohol, drugs and smoking"),
            "FRIGHTENING_INTENSE_SCENES" to listOf("sub-section-frightening", "advisory-frightening", "frightening", "Frightening &amp; Intense", "Frightening & Intense", "Frightening and intense scenes")
        )

        val anchorPositions = sectionMap.mapNotNull { (catKey, markers) ->
            markers.firstNotNullOfOrNull { marker ->
                val idx = html.indexOf(marker, ignoreCase = true)
                if (idx != -1) catKey to idx else null
            }
        }.sortedBy { it.second }

        val result = mutableListOf<ImdbParentsGuideItem>()
        for (i in anchorPositions.indices) {
            val (catKey, startIdx) = anchorPositions[i]
            val nextCategoryIdx = anchorPositions.getOrNull(i + 1)?.second ?: (startIdx + 12000)
            val endIdx = nextCategoryIdx.coerceAtMost(startIdx + 12000).coerceAtMost(html.length)
            if (endIdx <= startIdx) continue
            val blockHtml = html.substring(startIdx, endIdx)

            val badgeRegex = Regex(
                """(?:ipc-signpost__text|ipl-status-pill|severity)[^>]{0,80}>\s*(None|Mild|Moderate|Severe)\b""",
                RegexOption.IGNORE_CASE
            )
            val sevMatch = badgeRegex.find(blockHtml)
                ?: Regex("""\b(None|Mild|Moderate|Severe)\b""", RegexOption.IGNORE_CASE).find(blockHtml.take(900))
            val sev = normalizeSeverity(sevMatch?.groupValues?.getOrNull(1))

            val noteRegex = Regex(
                """<(?:div[^>]*class=["'][^"']*ipc-html-content-inner-div[^"']*["']|li[^>]*class=["'][^"']*ipl-zebra-list__item[^"']*["']|div[^>]*data-testid=["']item-text["'])[^>]*>([\s\S]*?)</(?:div|li)>"""
            )
            val notes = noteRegex
                .findAll(blockHtml)
                .mapNotNull { m ->
                    cleanHtmlText(m.groupValues[1])
                        .takeIf { it.length > 8 && !it.startsWith("Edit", ignoreCase = true) }
                }
                .distinct()
                .take(15)
                .map { text -> ImdbParentsGuideReview(text = text, isSpoiler = false) }
                .toList()

            if (sev != null || notes.isNotEmpty()) {
                result.add(
                    ImdbParentsGuideItem(
                        category = catKey,
                        severityBreakdowns = listOfNotNull(sev?.let { ImdbParentsGuideSeverity(it, 1) }),
                        reviews = notes
                    )
                )
            }
        }
        return result
    }

    private fun extractRatingFromNextData(root: JsonObject): ImdbRating? {
        val aboveFold = root.obj("props")?.obj("pageProps")?.obj("aboveTheFoldData")
        val ratingObj = aboveFold?.obj("ratingsSummary") ?: findFirstObjectWithKeys(root, "aggregateRating", "voteCount")
        val score = ratingObj?.double("aggregateRating")?.takeIf { it > 0.0 } ?: return null
        val votes = ratingObj.int("voteCount") ?: 0
        return ImdbRating(aggregateRating = score, voteCount = votes)
    }

    private fun extractMetacriticFromNextData(root: JsonObject): ImdbMetacritic? {
        val metaObj = root.obj("props")?.obj("pageProps")?.obj("aboveTheFoldData")?.obj("metacritic")
            ?: findFirstObjectWithKeys(root, "metascore")
            ?: return null
        val score = metaObj.obj("metascore")?.int("score") ?: metaObj.int("score")
        val reviewsCount = metaObj.obj("reviews")?.int("total") ?: metaObj.int("reviewCount")
        val url = metaObj.str("url")
        if ((score ?: 0) <= 0 && (reviewsCount ?: 0) <= 0) return null
        return ImdbMetacritic(url = url, score = score, reviewCount = reviewsCount)
    }

    private fun extractAwardsFromNextData(
        awardsRoot: JsonObject?,
        mainRoot: JsonObject?
    ): ImdbAwardNominationsResponse? {
        val sources = listOfNotNull(awardsRoot, mainRoot)
        if (sources.isEmpty()) return null

        var winsTotal = 0
        var nomsTotal = 0
        val nominationsList = mutableListOf<ImdbAwardNomination>()

        for (src in sources) {
            val mainData = src.obj("props")?.obj("pageProps")?.obj("mainColumnData")
                ?: src.obj("props")?.obj("pageProps")?.obj("contentData")?.obj("entityMetadata")
            if (winsTotal == 0) {
                winsTotal = mainData?.obj("wins")?.int("total")
                    ?: findFirstObjectWithKeys(src, "wins", "nominations")?.obj("wins")?.int("total")
                    ?: mainData?.obj("prestigiousAwardSummary")?.int("wins")
                    ?: 0
            }
            if (nomsTotal == 0) {
                nomsTotal = mainData?.obj("nominations")?.int("total")
                    ?: findFirstObjectWithKeys(src, "wins", "nominations")?.obj("nominations")?.int("total")
                    ?: mainData?.obj("prestigiousAwardSummary")?.int("nominations")
                    ?: 0
            }
            if (nominationsList.isEmpty()) {
                collectAwardNominations(src, nominationsList)
            }
        }

        if (winsTotal == 0 && nomsTotal == 0 && nominationsList.isEmpty()) return null
        return ImdbAwardNominationsResponse(
            stats = ImdbAwardNominationStats(
                nominationCount = nomsTotal.coerceAtLeast(nominationsList.count { !it.isWinner }),
                winCount = winsTotal.coerceAtLeast(nominationsList.count { it.isWinner })
            ),
            awardNominations = nominationsList.distinctBy {
                "${it.event?.name}|${it.year}|${it.category}|${it.text}"
            }.take(40)
        )
    }

    private fun collectAwardNominations(element: JsonElement, out: MutableList<ImdbAwardNomination>) {
        if (out.size >= 40) return
        when {
            element.isJsonObject -> {
                val obj = element.asJsonObject
                val awardObj = obj.obj("award")
                if (awardObj != null) {
                    val eventName = awardObj.obj("event")?.str("text")
                        ?: awardObj.obj("event")?.str("name")
                        ?: obj.str("eventName")
                    val categoryText = awardObj.obj("category")?.str("text")
                        ?: awardObj.str("text")
                        ?: obj.obj("category")?.str("text")
                    val awardTitle = awardObj.str("text") ?: awardObj.str("name")
                    val year = awardObj.obj("eventEdition")?.int("year") ?: awardObj.int("year") ?: obj.int("year")
                    val isWinner = obj.bool("isWinner") ?: awardObj.bool("isWinner") ?: false
                    val nominees = obj.arr("awardedEntities")?.let { arr ->
                        arr.mapNotNull { e ->
                            val o = e.asObjOrNull()
                            val n = o?.obj("name")?.obj("nameText")?.str("text")
                                ?: o?.str("displayName")
                            n?.takeIf { it.isNotBlank() }?.let { ImdbName(id = "", displayName = it) }
                        }
                    }
                    if (!eventName.isNullOrBlank() || !categoryText.isNullOrBlank()) {
                        out.add(
                            ImdbAwardNomination(
                                event = eventName?.let { ImdbAwardEvent(name = it) },
                                year = year,
                                text = categoryText ?: awardTitle,
                                category = awardTitle,
                                isWinner = isWinner,
                                nominees = nominees
                            )
                        )
                    }
                }
                for ((_, v) in obj.entrySet()) {
                    collectAwardNominations(v, out)
                }
            }
            element.isJsonArray -> {
                for (child in element.asJsonArray) {
                    collectAwardNominations(child, out)
                }
            }
        }
    }

    private fun extractCriticOutlets(root: JsonObject?): Pair<List<String>, Int> {
        if (root == null) return emptyList<String>() to 0
        val outlets = mutableListOf<String>()
        var total = 0

        fun visit(el: JsonElement) {
            when {
                el.isJsonObject -> {
                    val obj = el.asJsonObject
                    if (obj.has("externalReviews") && obj.get("externalReviews").isJsonObject) {
                        val er = obj.getAsJsonObject("externalReviews")
                        total = maxOf(total, er.int("total") ?: 0)
                    }
                    val reviewer = obj.str("reviewer") ?: obj.str("author")
                    val site = obj.str("reviewSite")
                        ?: obj.obj("reviewSite")?.str("title")
                        ?: obj.str("publication")
                        ?: obj.str("label")
                    if (!site.isNullOrBlank() && (obj.has("url") || obj.has("reviewUri"))) {
                        val formatted = if (!reviewer.isNullOrBlank() && !site.contains(reviewer, ignoreCase = true)) {
                            "$reviewer [$site]"
                        } else {
                            site
                        }
                        if (formatted.isNotBlank() && formatted !in outlets) {
                            outlets.add(formatted)
                        }
                    }
                    for ((_, v) in obj.entrySet()) visit(v)
                }
                el.isJsonArray -> el.asJsonArray.forEach(::visit)
            }
        }

        visit(root)
        return outlets.take(8) to total.coerceAtLeast(outlets.size)
    }

    private fun extractCriticOutletsFromHtml(html: String): Pair<List<String>, Int> {
        val outlets = mutableListOf<String>()
        val anchorRegex = Regex(
            """<a[^>]*href=["'][^"']*(?:offsite|external)[^"']*["'][^>]*>([\s\S]*?)</a>""",
            RegexOption.IGNORE_CASE
        )
        for (m in anchorRegex.findAll(html)) {
            val label = cleanHtmlText(m.groupValues[1])
            if (label.length in 3..80 && label !in outlets && !label.contains("IMDb", ignoreCase = true)) {
                outlets.add(label)
                if (outlets.size >= 8) break
            }
        }
        val countMatch = Regex("""(\d+)\s+external\s+reviews?""", RegexOption.IGNORE_CASE).find(html)
        val total = countMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: outlets.size
        return outlets to total
    }

    private fun extractBoxOfficeFromNextData(root: JsonObject): ImdbBoxOffice? {
        val mainData = root.obj("props")?.obj("pageProps")?.obj("mainColumnData") ?: root
        fun extractMoney(obj: JsonObject?): ImdbMoney? {
            val target = obj?.obj("total") ?: obj ?: return null
            val amount = target.double("amount")?.toLong() ?: return null
            if (amount <= 0L) return null
            return ImdbMoney(
                amount = amount.toString(),
                currency = target.str("currency") ?: "USD"
            )
        }

        val budget = extractMoney(mainData.obj("productionBudget")?.obj("budget"))
        val domestic = extractMoney(mainData.obj("lifetimeGross"))
        val worldwide = extractMoney(mainData.obj("worldwideGross"))
        val openingObj = mainData.obj("openingWeekendGross")
        val openingGross = extractMoney(openingObj?.obj("gross"))?.let { gross ->
            val rawDate = openingObj?.str("weekendEndDate")
            val parts = rawDate?.split("-")?.mapNotNull { it.toIntOrNull() }
            val date = ImdbPrecisionDate(
                year = parts?.getOrNull(0) ?: 0,
                month = parts?.getOrNull(1),
                day = parts?.getOrNull(2)
            )
            ImdbOpeningWeekendGross(gross = gross, weekendEndDate = date)
        }

        if (budget == null && domestic == null && worldwide == null && openingGross == null) return null
        return ImdbBoxOffice(
            domesticGross = domestic,
            worldwideGross = worldwide,
            openingWeekendGross = openingGross,
            productionBudget = budget
        )
    }

    private fun extractCertificatesFromNextData(root: JsonObject): List<ImdbCertificate> {
        val aboveFold = root.obj("props")?.obj("pageProps")?.obj("aboveTheFoldData")
        val certObj = aboveFold?.obj("certificate")
        val rating = certObj?.str("rating")?.trim()?.takeIf { it.isNotBlank() }
            ?: return emptyList()
        val countryObj = certObj.obj("country")
        val country = ImdbCountry(
            code = countryObj?.str("id") ?: countryObj?.str("code") ?: "US",
            name = countryObj?.str("text") ?: countryObj?.str("name") ?: "United States"
        )
        return listOf(ImdbCertificate(rating = rating, country = country))
    }

    fun mergeParentsGuideLists(
        primary: List<ImdbParentsGuideItem>,
        secondary: List<ImdbParentsGuideItem>
    ): List<ImdbParentsGuideItem> {
        if (primary.isEmpty()) return secondary
        if (secondary.isEmpty()) return primary
        val merged = linkedMapOf<String, ImdbParentsGuideItem>()
        for (item in primary + secondary) {
            val key = mapCategoryName(item.category) ?: item.category.trim().uppercase(Locale.US)
            val existing = merged[key]
            merged[key] = if (existing == null) item.copy(category = key) else mergeParentsGuideItem(existing, item)
        }
        return merged.values.toList()
    }

    private fun mergeParentsGuideItem(
        a: ImdbParentsGuideItem,
        b: ImdbParentsGuideItem
    ): ImdbParentsGuideItem {
        val mergedBreakdowns = (a.severityBreakdowns.orEmpty() + b.severityBreakdowns.orEmpty())
            .groupBy { it.severityLevel.trim().lowercase(Locale.US) }
            .mapNotNull { (_, group) -> group.maxByOrNull { it.voteCount } }
        val mergedReviews = (a.reviews.orEmpty() + b.reviews.orEmpty())
            .distinctBy { it.text }
        return a.copy(
            severityBreakdowns = mergedBreakdowns,
            reviews = mergedReviews
        )
    }

    private fun mapCategoryName(raw: String): String? {
        val lower = raw.trim().lowercase(Locale.US)
        return when {
            lower == "sexual_content" || lower == "nudity" || lower.contains("sex") || lower.contains("nudity") -> "SEXUAL_CONTENT"
            lower == "violence" || lower.contains("viol") || lower.contains("gore") -> "VIOLENCE"
            lower == "profanity" || lower.contains("profan") -> "PROFANITY"
            lower == "alcohol_drugs" || lower == "alcohol" || lower.contains("alcohol") || lower.contains("drug") || lower.contains("smok") -> "ALCOHOL_DRUGS"
            lower == "frightening_intense_scenes" || lower == "frightening" || lower.contains("fright") || lower.contains("intense") -> "FRIGHTENING_INTENSE_SCENES"
            else -> null
        }
    }

    private fun normalizeSeverity(raw: String?): String? {
        val s = raw?.trim()?.lowercase(Locale.US) ?: return null
        return when {
            s == "none" -> "None"
            s == "mild" -> "Mild"
            s == "moderate" -> "Moderate"
            s == "severe" -> "Severe"
            else -> null
        }
    }

    private fun cleanHtmlText(input: String): String {
        return input
            .replace(Regex("""<[^>]+>"""), " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun findFirstObjectWithKeys(root: JsonElement, vararg keys: String): JsonObject? {
        when {
            root.isJsonObject -> {
                val obj = root.asJsonObject
                if (keys.all { obj.has(it) }) return obj
                for ((_, v) in obj.entrySet()) {
                    findFirstObjectWithKeys(v, *keys)?.let { return it }
                }
            }
            root.isJsonArray -> {
                for (child in root.asJsonArray) {
                    findFirstObjectWithKeys(child, *keys)?.let { return it }
                }
            }
        }
        return null
    }

    private fun JsonElement.asObjOrNull(): JsonObject? = if (isJsonObject) asJsonObject else null
    private fun JsonObject.obj(key: String): JsonObject? = get(key)?.takeIf { it.isJsonObject }?.asJsonObject
    private fun JsonObject.arr(key: String): JsonArray? = get(key)?.takeIf { it.isJsonArray }?.asJsonArray
    private fun JsonObject.str(key: String): String? = get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
    private fun JsonObject.int(key: String): Int? = get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asInt
    private fun JsonObject.double(key: String): Double? = get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asDouble
    private fun JsonObject.bool(key: String): Boolean? = get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean
}
