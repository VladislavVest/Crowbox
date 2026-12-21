package com.vladislavvest.crowbox.scan

import com.vladislavvest.crowbox.tr

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Ссылка из «Поделиться»: ворон на секунду заглядывает на страницу
 * и берёт оттуда название, описание и картинку-превью.
 */
object LinkPreview {
    data class Preview(val title: String, val description: String, val image: String, val site: String)

    private val urlRe = Regex("""(?i)https?://\S+""")

    /** Присланный текст — это по сути одна ссылка (без своих слов рядом)? Тогда вернём её. */
    fun onlyLink(text: String): String? = sharedLink(text)?.first

    /**
     * Ссылка и короткая подпись рядом с ней (многие приложения присылают название ролика вместе со ссылкой).
     * null — это обычный текст, а не ссылка.
     */
    fun sharedLink(text: String): Pair<String, String>? {
        val urls = urlRe.findAll(text).map { it.value.trimEnd('.', ',', ')') }.toList()
        if (urls.isEmpty()) return null
        val rest = urlRe.replace(text, " ").replace(Regex("\\s+"), " ").trim()
        if (rest.length > 160) return null
        val hint = rest.trim(' ', '-', '|', ':', '—').takeIf { h -> h.count { it.isLetter() } >= 3 }.orEmpty()
        return urls.first() to hint
    }

    fun host(url: String): String =
        runCatching { URL(url).host.removePrefix("www.").removePrefix("m.") }.getOrDefault("")

    fun isYoutube(url: String) = host(url).let { it == "youtube.com" || it == "youtu.be" || it.endsWith(".youtube.com") }

    /** Красивое имя сайта для кнопки и названия-заглушки. */
    fun siteName(url: String): String {
        val h = host(url)
        return when {
            isYoutube(url) -> "YouTube"
            h.startsWith("t.me") -> "Telegram"
            h.contains("vk.com") || h.contains("vkvideo") -> tr("ВКонтакте", "VK")
            h.contains("instagram") -> "Instagram"
            h.contains("tiktok") -> "TikTok"
            h.contains("rutube") -> "Rutube"
            h.contains("pinterest") -> "Pinterest"
            else -> h
        }
    }

    /** Название-заглушка, пока нет интернета. */
    fun placeholder(url: String): String = when {
        isYoutube(url) -> tr("Видео с YouTube", "YouTube video")
        else -> tr("Ссылка: ", "Link: ") + siteName(url)
    }

    /** Ссылка без хвоста с метками (?si=…, &surface=…). */
    fun tidyUrl(url: String): String {
        if (!isYoutube(url)) return url
        val base = url.substringBefore('?')
        val v = Regex("""[?&]v=([\w-]+)""").find(url)?.groupValues?.get(1)
        return if (v != null) "$base?v=$v" else base
    }

    private fun attr(tag: String, name: String): String? =
        Regex("""(?is)\b$name\s*=\s*(["'])(.*?)\1""").find(tag)?.groupValues?.get(2)

    private fun unescape(s: String): String = s
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&#x27;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
        .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value }
        .replace(Regex("\\s+"), " ").trim()

    /** Достаёт og:title / og:description / og:image (или <title>) из HTML. */
    fun parseMeta(html: String, url: String): Preview? {
        val metas = Regex("""(?is)<meta\b[^>]*>""").findAll(html).map { it.value }.toList()
        fun meta(vararg keys: String): String {
            for (k in keys) {
                val tag = metas.firstOrNull { t ->
                    (attr(t, "property") ?: attr(t, "name") ?: attr(t, "itemprop"))?.equals(k, true) == true
                } ?: continue
                val v = attr(tag, "content")?.let(::unescape)
                if (!v.isNullOrBlank()) return v
            }
            return ""
        }
        val title = meta("og:title", "twitter:title", "title").ifBlank {
            Regex("""(?is)<title[^>]*>(.*?)</title>""").find(html)?.groupValues?.get(1)?.let(::unescape).orEmpty()
        }
        val desc = meta("og:description", "twitter:description", "description")
        val image = meta("og:image", "twitter:image", "thumbnailUrl")
        val clean = cleanTitle(title, url)
        // без названия страница ничего толком не рассказала (часто это общая заглушка сайта или окно согласия)
        if (clean.isBlank() || clean.contains("Before you continue", true) || clean.startsWith("Прежде чем перейти")) return null
        return Preview(clean, desc, image, siteName(url))
    }

    /** Убирает « - YouTube», «| ВКонтакте» и подобные хвосты. */
    fun cleanTitle(title: String, url: String): String {
        var t = title.trim()
        val site = siteName(url)
        t = t.replace(Regex("""\s*[-|–—]\s*(YouTube|$site)\s*$""", RegexOption.IGNORE_CASE), "")
        return if (t.equals("YouTube", true) || t.equals(site, true)) "" else t
    }

    /** Ответ YouTube oEmbed: {"title":"…","author_name":"…","thumbnail_url":"…"} */
    fun parseOembed(json: String, url: String): Preview? {
        fun field(k: String) = Regex("\"$k\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"").find(json)?.groupValues?.get(1)
            ?.replace("\\/", "/")?.replace("\\\"", "\"")
            ?.replace(Regex("\\\\u([0-9a-fA-F]{4})")) { m -> m.groupValues[1].toInt(16).toChar().toString() }
            ?.replace("\\n", " ")
        val title = field("title").orEmpty()
        if (title.isBlank()) return null
        return Preview(title, field("author_name")?.let { tr("Канал: ", "Channel: ") + it }.orEmpty(), field("thumbnail_url").orEmpty(), siteName(url))
    }

    private fun get(url: String, maxBytes: Int): String? = runCatching {
        var u = URL(url)
        var hops = 0
        var conn: HttpURLConnection
        while (true) {
            conn = (u.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 6_000
                readTimeout = 8_000
                // как обычный браузер, иначе часть сайтов не отдаёт превью
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36")
                setRequestProperty("Accept-Language", "ru,en;q=0.8")
            }
            if (conn.responseCode in 300..399 && hops++ < 5) {
                u = URL(u, conn.getHeaderField("Location")); conn.disconnect(); continue
            }
            break
        }
        if (conn.responseCode !in 200..299) return null
        conn.inputStream.use { inp ->
            val buf = java.io.ByteArrayOutputStream()
            val b = ByteArray(16 * 1024)
            while (buf.size() < maxBytes) {
                val n = inp.read(b); if (n < 0) break; buf.write(b, 0, n)
            }
            buf.toString("UTF-8")
        }
    }.getOrNull()

    /** Сходить за превью. null — нет интернета или страница ничего не рассказала. */
    fun fetch(url: String): Preview? {
        if (isYoutube(url) && !url.contains("/post/")) {
            val u = URLEncoder.encode(tidyUrl(url), "UTF-8")
            get("https://www.youtube.com/oembed?format=json&url=$u", 64_000)?.let { parseOembed(it, url) }?.let { return it }
            // запасной путь, если сам YouTube не ответил
            get("https://noembed.com/embed?url=$u", 64_000)?.let { parseOembed(it, url) }?.let { return it }
        }
        return get(url, 600_000)?.let { parseMeta(it, url) }
    }

    /** Скачать картинку-превью в файл. */
    fun downloadImage(imageUrl: String, dir: File): File? = runCatching {
        if (!imageUrl.startsWith("http")) return null
        val conn = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6_000; readTimeout = 10_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13)")
        }
        if (conn.responseCode !in 200..299) return null
        dir.mkdirs()
        val f = File(dir, "link_${System.nanoTime()}.img")
        conn.inputStream.use { inp -> f.outputStream().use { out -> inp.copyTo(out) } }
        if (f.length() < 500 || f.length() > 5_000_000) { f.delete(); null } else f
    }.getOrNull()
}
