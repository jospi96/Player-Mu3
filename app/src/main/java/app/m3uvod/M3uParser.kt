package app.m3uvod

enum class Kind { LIVE, MOVIE, SERIES }

data class Entry(
    val name: String,
    val url: String,
    val logo: String,
    val group: String,
    val kind: Kind,
    val show: String = "",
    val season: Int = 0,
    val episode: Int = 0,
    val epTitle: String = "",
    val src: String = "",
)

object M3uParser {
    private val attr = Regex("""([\w-]+)="([^"]*)"""")
    private val se1 = Regex("""^(.*?)[\s._-]*[\[(]?\bS(?:tagione|eason)?[\s._-]?(\d{1,2})[\s._-]*(?:E|Ep|x)[\s._-]?(\d{1,3})\b[\])]?[\s._:-]*(.*)$""", RegexOption.IGNORE_CASE)
    private val se2 = Regex("""^(.*?)[\s._-]*\b(\d{1,2})x(\d{1,3})\b[\s._:-]*(.*)$""", RegexOption.IGNORE_CASE)
    private val vodWords = Regex("""\b(film|movie|vod|cinema)""")
    private val serieWords = Regex("""\b(serie|series|serial|tv show)""")
    private val liveWords = Regex("""\b(live|tv|canali)""")
    private val videoExt = Regex("""\.(mp4|mkv|avi|mov|webm|m4v)(\?|$)""")

    /** Scarta i flussi segnalati come geo-bloccati dalla lista di origine (non riproducibili senza aggirare il blocco). */
    private fun blocked(name: String) = name.contains("geo-blocked", ignoreCase = true)

    fun parse(text: String): List<Entry> {
        val out = ArrayList<Entry>()
        var name = ""; var logo = ""; var group = ""; var pending = false
        for (raw in text.lineSequence()) {
            val l = raw.trim()
            if (l.isEmpty()) continue
            if (l.startsWith("#EXTINF")) {
                val a = attr.findAll(l).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                name = l.substringAfterLast(',').trim().ifEmpty { a["tvg-name"] ?: "Senza nome" }
                logo = a["tvg-logo"] ?: ""
                group = a["group-title"] ?: ""
                pending = true
            } else if (l.startsWith("#EXTGRP:")) {
                if (group.isEmpty()) group = l.removePrefix("#EXTGRP:").trim()
            } else if (!l.startsWith("#")) {
                val n = if (pending) name else l
                if (!blocked(n)) out += classify(n, l, logo, group)
                pending = false; name = ""; logo = ""; group = ""
            }
        }
        return out
    }

    private fun classify(name: String, url: String, logo: String, group: String): Entry {
        val u = url.lowercase(); val g = group.lowercase()
        val m = se1.find(name) ?: se2.find(name)
        val isLivePath = "/live/" in u
        val seriesHint = "/series/" in u || serieWords.containsMatchIn(g)
        if (seriesHint || (m != null && !isLivePath && !liveWords.containsMatchIn(g) && !vodWords.containsMatchIn(g) && "/movie/" !in u)) {
            return if (m != null) Entry(name, url, logo, group, Kind.SERIES,
                m.groupValues[1].trim(' ', '.', '_', '-').ifEmpty { group.ifEmpty { "Serie" } },
                m.groupValues[2].toInt(), m.groupValues[3].toInt(), m.groupValues[4])
            else Entry(name, url, logo, group, Kind.SERIES, group.ifEmpty { name }, 1, 0, name)
        }
        if ("/movie/" in u || vodWords.containsMatchIn(g) || videoExt.containsMatchIn(u))
            return Entry(name, url, logo, group, Kind.MOVIE)
        return Entry(name, url, logo, group, Kind.LIVE)
    }
}

/** Un contenuto si considera concluso oltre il 93% della durata. */
fun isDone(p: Progress?) = p != null && p.dur > 0 && p.pos >= p.dur * 0.93

/** Episodio successivo della stessa serie (per stagione ed episodio), se esiste. */
fun nextEpisode(all: List<Entry>, e: Entry): Entry? =
    all.filter { it.kind == Kind.SERIES && it.show == e.show }
        .sortedWith(compareBy({ it.season }, { it.episode }))
        .dropWhile { it.url != e.url }.drop(1).firstOrNull()
