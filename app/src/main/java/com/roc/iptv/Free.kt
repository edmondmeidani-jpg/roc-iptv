package com.roc.iptv

import org.json.JSONObject

/**
 * Free and legal content, no subscription needed:
 *  - Live: public channels of a country (iptv-org lists of streams their owners made public)
 *  - Films / Series: public-domain films and old TV shows of the Internet Archive (archive.org)
 */
class FreeSource(country: String) : Source {
    private val live = M3uSource("https://iptv-org.github.io/iptv/countries/${country.lowercase()}.m3u")

    private data class Shelf(val id: String, val name: String, val q: String)
    private val films = listOf(
        Shelf("pop", "Popular", "collection:feature_films"),
        Shelf("com", "Comedy", "collection:feature_films AND subject:comedy"),
        Shelf("dra", "Drama", "collection:feature_films AND subject:drama"),
        Shelf("hor", "Horror", "collection:feature_films AND subject:horror"),
        Shelf("sci", "Sci-Fi", "collection:feature_films AND subject:\"science fiction\""),
        Shelf("wes", "Western", "collection:feature_films AND subject:western"),
        Shelf("noir", "Film Noir", "collection:film_noir"),
        Shelf("cart", "Cartoons", "collection:animationandcartoons"),
        Shelf("sil", "Silent films", "collection:silent_films"),
    )
    private val shows = listOf(
        Shelf("tv", "Classic TV", "collection:classic_tv"),
        Shelf("ctv", "Cartoons", "collection:classic_cartoons"),
    )
    private fun shelves(s: Section) = if (s == Section.MOVIES) films else shows
    private val mem = java.util.concurrent.ConcurrentHashMap<String, List<Item>>()

    private fun search(q: String, rows: Int = 300) =
        "https://archive.org/advancedsearch.php?q=" + Net.enc("($q) AND mediatype:movies") +
            "&fl[]=identifier&fl[]=title&fl[]=year&fl[]=description&sort[]=downloads+desc&rows=$rows&page=1&output=json"

    override suspend fun login(): String { runCatching { live.login() }; return "" }

    override suspend fun categories(section: Section): List<Category> =
        if (section == Section.LIVE) live.categories(section) else shelves(section).map { Category(it.id, it.name) }

    override suspend fun items(section: Section, categoryId: String?): List<Item> {
        if (section == Section.LIVE) return live.items(section, categoryId)
        val shelf = shelves(section).firstOrNull { it.id == categoryId } ?: shelves(section).first()
        val key = section.name + shelf.id
        mem[key]?.let { return it }
        val docs = JSONObject(Net.get(search(shelf.q))).optJSONObject("response")?.optJSONArray("docs").objects()
        val l = docs.map { o ->
            val id = o.optString("identifier")
            val desc = o.optString("description").replace(Regex("<[^>]*>"), " ").replace(Regex("\\s+"), " ").trim().take(600)
            Item(id, o.optString("title").ifBlank { id }, section, shelf.id, "https://archive.org/services/img/$id",
                year = o.optString("year"), plot = desc)
        }
        mem[key] = l
        return l
    }

    override suspend fun count(section: Section): Int? =
        if (section == Section.LIVE) live.count(section)
        else runCatching {
            JSONObject(Net.get(search(shelves(section).first().q, 0))).optJSONObject("response")?.optInt("numFound")
        }.getOrNull()

    /** the playable video files of one archive.org item, best first */
    private suspend fun videos(id: String): List<Pair<String, String>> {
        val files = JSONObject(Net.get("https://archive.org/metadata/$id")).optJSONArray("files").objects()
        fun rank(f: JSONObject): Int {
            val n = f.optString("name").lowercase(); val fmt = f.optString("format").lowercase()
            return when {
                fmt.contains("h.264") && !n.contains("512kb") -> 0
                n.endsWith(".mp4") && !n.contains("512kb") -> 1
                n.endsWith(".mp4") -> 2
                n.endsWith(".mkv") || n.endsWith(".webm") || n.endsWith(".ogv") -> 3
                else -> 9
            }
        }
        return files.filter { rank(it) < 9 }.sortedWith(compareBy({ rank(it) }, { it.optString("name") }))
            .map { it.optString("name") to "https://archive.org/download/$id/" + it.optString("name").split('/').joinToString("/") { p -> Net.enc(p).replace("+", "%20") } }
    }

    override suspend fun episodes(series: Item): List<Episode> {
        // one item of a show can hold several episodes: one per video (the best copy of each)
        val seen = HashSet<String>()
        return videos(series.id).filter { (n, _) -> seen.add(n.substringBeforeLast('.').removeSuffix("_512kb").lowercase()) }
            .sortedBy { it.first }
            .mapIndexed { i, (n, url) -> Episode(n, n.substringAfterLast('/').substringBeforeLast('.').replace('_', ' '), 1, i + 1, n.substringAfterLast('.'), url = url) }
    }

    override suspend fun urls(item: Item): List<String> =
        if (item.section == Section.LIVE) live.urls(item) else videos(item.id).map { it.second }.take(3)

    override suspend fun episodeUrls(series: Item, ep: Episode): List<String> = listOf(ep.url)
    override suspend fun epg(item: Item): List<Epg> = emptyList()
    override suspend fun catchup(item: Item, e: Epg): List<String> = emptyList()
}
