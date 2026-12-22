package app.m3uvod

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class Source(val id: Long, val name: String, val url: String?)
data class Progress(val pos: Long, val dur: Long, val at: Long)

class Store(private val ctx: Context) {
    companion object { const val DEFAULT_URL = "https://iptv-org.github.io/iptv/countries/it.m3u" }
    private val p = ctx.getSharedPreferences("m3u", Context.MODE_PRIVATE)

    fun sources(): List<Source> {
        val a = JSONArray(p.getString("sources", "[]"))
        return (0 until a.length()).map { val o = a.getJSONObject(it); Source(o.getLong("id"), o.getString("name"), o.optString("url").ifEmpty { null }) }
    }
    private fun saveSources(l: List<Source>) = p.edit().putString("sources",
        JSONArray(l.map { JSONObject().put("id", it.id).put("name", it.name).put("url", it.url ?: "") }).toString()).apply()

    fun addUrl(name: String, url: String) { saveSources(sources() + Source(System.currentTimeMillis(), name, url)) }
    fun addText(name: String, text: String) {
        val id = System.currentTimeMillis()
        File(ctx.filesDir, "list_$id.m3u").writeText(text)
        saveSources(sources() + Source(id, name, null))
    }
    fun remove(s: Source) { File(ctx.filesDir, "list_${s.id}.m3u").delete(); saveSources(sources().filter { it.id != s.id }) }

    fun fetch(s: Source): String =
        if (s.url == null) File(ctx.filesDir, "list_${s.id}.m3u").readText() else download(s.url)

    fun download(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = 60000; c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) M3UVodPlayer")
        return c.inputStream.bufferedReader().use { it.readText() }
    }

    fun favs(): Set<String> = p.getStringSet("favs", emptySet())!!.toSet()
    fun toggleFav(url: String): Set<String> {
        val f = favs().toMutableSet(); if (!f.add(url)) f.remove(url)
        p.edit().putStringSet("favs", f).apply(); return f
    }

    fun progress(): Map<String, Progress> {
        val o = JSONObject(p.getString("prog", "{}"))
        return o.keys().asSequence().associateWith { val x = o.getJSONObject(it); Progress(x.getLong("p"), x.getLong("d"), x.getLong("a")) }
    }
    fun saveProgress(url: String, pos: Long, dur: Long) {
        val o = JSONObject(p.getString("prog", "{}"))
        o.put(url, JSONObject().put("p", pos).put("d", dur).put("a", System.currentTimeMillis()))
        p.edit().putString("prog", o.toString()).apply()
    }

    data class Site(val name: String, val url: String)
    fun sites(): List<Site> {
        val a = JSONArray(p.getString("sites", "[]"))
        return (0 until a.length()).map { val o = a.getJSONObject(it); Site(o.getString("n"), o.getString("u")) }
    }
    fun addSite(name: String, url: String) {
        val l = sites().filter { it.url != url } + Site(name.ifBlank { url }, url)
        p.edit().putString("sites", JSONArray(l.map { JSONObject().put("n", it.name).put("u", it.url) }).toString()).apply()
    }
    fun removeSite(url: String) {
        val l = sites().filter { it.url != url }
        p.edit().putString("sites", JSONArray(l.map { JSONObject().put("n", it.name).put("u", it.url) }).toString()).apply()
    }
}
