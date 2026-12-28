package com.vladislavvest.crowbox.scan

import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile
import javax.xml.parsers.SAXParserFactory

/**
 * Текст из файлов Word (.docx и старый .doc) и Excel (.xlsx), без библиотек и интернета.
 * Тип файла узнаём по содержимому, а не по названию. PDF читает DocReader: ему нужен Android.
 */
object DocText {
    enum class Kind(val label: String, val ext: String, val mime: String) {
        PDF("PDF", "pdf", "application/pdf"),
        DOCX("Word", "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
        DOC("Word", "doc", "application/msword"),
        XLSX("Excel", "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

        companion object {
            fun ofFile(name: String): Kind? = entries.firstOrNull { name.endsWith("." + it.ext, ignoreCase = true) }
        }
    }

    /** Файл не разобрать, причина понятна человеку. */
    class Unsupported(val reason: Reason) : Exception(reason.name)
    enum class Reason { OLD_EXCEL, PASSWORD, UNKNOWN }

    /** Больше текста карточке не нужно: и поиску хватает, и телефону легко. */
    const val MAX_TEXT = 20_000
    private const val MAX_XML = 30L * 1024 * 1024

    fun kind(f: File): Kind {
        val head = ByteArray(1024)
        val n = f.inputStream().use { it.read(head) }
        if (n < 8) throw Unsupported(Reason.UNKNOWN)
        return when {
            String(head, 0, n, Charsets.ISO_8859_1).contains("%PDF-") -> Kind.PDF
            head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() ->
                runCatching {
                    ZipFile(f).use { z ->
                        when {
                            z.getEntry("word/document.xml") != null -> Kind.DOCX
                            z.getEntry("xl/workbook.xml") != null -> Kind.XLSX
                            else -> null
                        }
                    }
                }.getOrNull() ?: throw Unsupported(Reason.UNKNOWN)
            Ole.isOle(head) -> {
                val names = runCatching { Ole(f.readBytes()).names }.getOrDefault(emptySet())
                when {
                    "WordDocument" in names -> Kind.DOC
                    "Workbook" in names || "Book" in names -> throw Unsupported(Reason.OLD_EXCEL)
                    "EncryptedPackage" in names -> throw Unsupported(Reason.PASSWORD)
                    else -> throw Unsupported(Reason.UNKNOWN)
                }
            }
            else -> throw Unsupported(Reason.UNKNOWN)
        }
    }

    fun read(f: File, kind: Kind): String = tidy(
        when (kind) {
            Kind.DOCX -> docx(f)
            Kind.XLSX -> xlsx(f)
            Kind.DOC -> doc(f.readBytes())
            Kind.PDF -> error("PDF читает DocReader")
        }
    )

    /** Лишние пробелы и пустые строки убираем, длину ограничиваем. */
    fun tidy(s: String): String = s.replace('\u00A0', ' ').replace("\u00AD", "").lines()
        .map { it.replace(Regex("[ \\t]+"), " ").trim() }.filter { it.isNotEmpty() }
        .joinToString("\n").take(MAX_TEXT)

    // ---------- docx, xlsx: это zip с xml внутри ----------

    /** Достаточно текста: дальше не читаем. */
    private class Enough : org.xml.sax.SAXException("enough")

    private fun parse(input: InputStream, h: DefaultHandler) {
        try {
            SAXParserFactory.newInstance().newSAXParser().parse(Limited(input), h)
        } catch (_: Enough) {
        }
    }

    /** Защита от «архивной бомбы»: больше [MAX_XML] не распаковываем. */
    private class Limited(private val src: InputStream) : InputStream() {
        private var left = MAX_XML
        override fun read(): Int = if (left-- <= 0) throw java.io.IOException("too big") else src.read()
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) throw java.io.IOException("too big")
            return src.read(b, off, len).also { if (it > 0) left -= it }
        }
        override fun close() = src.close()
    }

    private fun local(q: String) = q.substringAfter(':')

    private fun docx(f: File): String = ZipFile(f).use { z ->
        val sb = StringBuilder()
        val parts = listOf("word/document.xml") +
            // шапка бланка часто держит реквизиты
            z.entries().asSequence().map { it.name }.filter { it.matches(Regex("word/(header|footer)\\d*\\.xml")) }.sorted()
        for (p in parts) {
            val e = z.getEntry(p) ?: continue
            z.getInputStream(e).use { parse(it, WordXml(sb)) }
            sb.append('\n')
        }
        sb.toString()
    }

    private class WordXml(val out: StringBuilder) : DefaultHandler() {
        private var inText = false
        private var cells = 0
        private var fallback = 0
        override fun startElement(u: String?, l: String?, q: String, a: Attributes?) {
            when (local(q)) {
                "Fallback" -> fallback++
                "t" -> inText = fallback == 0
                "tc" -> cells++
                "tab" -> out.append(' ')
                "br", "cr" -> out.append(if (cells > 0) ' ' else '\n')
            }
        }
        override fun endElement(u: String?, l: String?, q: String) {
            when (local(q)) {
                "Fallback" -> fallback--
                "t" -> inText = false
                "tc" -> { cells--; out.append(' ') }
                "tr" -> out.append('\n')
                "p" -> { out.append(if (cells > 0) ' ' else '\n'); if (out.length > MAX_TEXT * 2) throw Enough() }
            }
        }
        override fun characters(ch: CharArray, s: Int, n: Int) { if (inText) out.append(ch, s, n) }
    }

    private fun xlsx(f: File): String = ZipFile(f).use { z ->
        val shared = ArrayList<String>()
        z.getEntry("xl/sharedStrings.xml")?.let { e -> z.getInputStream(e).use { parse(it, SharedXml(shared)) } }
        val sheets = z.entries().asSequence().map { it.name }.filter { it.matches(Regex("xl/worksheets/sheet\\d+\\.xml")) }
            .sortedBy { it.filter(Char::isDigit).toIntOrNull() ?: 0 }.take(5).toList()
        val sb = StringBuilder()
        for (s in sheets) {
            z.getInputStream(z.getEntry(s)).use { parse(it, SheetXml(shared, sb)) }
            sb.append('\n')
            if (sb.length > MAX_TEXT * 2) break
        }
        sb.toString()
    }

    private class SharedXml(val out: MutableList<String>) : DefaultHandler() {
        private val cur = StringBuilder()
        private var inText = false
        private var phonetic = false
        override fun startElement(u: String?, l: String?, q: String, a: Attributes?) {
            when (local(q)) { "si" -> cur.setLength(0); "rPh" -> phonetic = true; "t" -> inText = !phonetic }
        }
        override fun endElement(u: String?, l: String?, q: String) {
            when (local(q)) {
                "si" -> { out += cur.toString(); if (out.size > 50_000) throw Enough() }
                "rPh" -> phonetic = false
                "t" -> inText = false
            }
        }
        override fun characters(ch: CharArray, s: Int, n: Int) { if (inText) cur.append(ch, s, n) }
    }

    private class SheetXml(val shared: List<String>, val out: StringBuilder) : DefaultHandler() {
        private val v = StringBuilder()
        private var type: String? = null
        private var inValue = false
        override fun startElement(u: String?, l: String?, q: String, a: Attributes?) {
            when (local(q)) {
                "c" -> { type = a?.getValue("t"); v.setLength(0) }
                "v", "t" -> inValue = true
            }
        }
        override fun endElement(u: String?, l: String?, q: String) {
            when (local(q)) {
                "v", "t" -> inValue = false
                "c" -> cell()?.let { out.append(it.replace('\n', ' ')).append(' ') }
                "row" -> { out.append('\n'); if (out.length > MAX_TEXT * 2) throw Enough() }
            }
        }
        private fun cell(): String? {
            val s = v.toString()
            if (s.isBlank()) return null
            return when (type) {
                "s" -> s.trim().toIntOrNull()?.let(shared::getOrNull)
                "inlineStr", "str" -> s
                "b", "e" -> null
                // 1499.9900000000002 → 1499.99
                else -> s.toBigDecimalOrNull()?.setScale(2, java.math.RoundingMode.HALF_UP)?.stripTrailingZeros()?.toPlainString() ?: s
            }
        }
        override fun characters(ch: CharArray, s: Int, n: Int) { if (inValue) v.append(ch, s, n) }
    }

    // ---------- старый .doc: файл-контейнер OLE, текст лежит кусками (piece table) ----------

    private fun doc(bytes: ByteArray): String {
        val ole = Ole(bytes)
        val main = ole.stream("WordDocument") ?: throw Unsupported(Reason.UNKNOWN)
        val b = ByteBuffer.wrap(main).order(ByteOrder.LITTLE_ENDIAN)
        if (main.size < 0x1AA || (b.getShort(0).toInt() and 0xFFFF) != 0xA5EC) throw Unsupported(Reason.UNKNOWN)
        // Word 95 и старше устроены иначе
        if ((b.getShort(2).toInt() and 0xFFFF) < 0xC1) throw Unsupported(Reason.UNKNOWN)
        val flags = b.getShort(0x0A).toInt()
        if (flags and 0x0100 != 0) throw Unsupported(Reason.PASSWORD)
        val table = ole.stream(if (flags and 0x0200 != 0) "1Table" else "0Table") ?: throw Unsupported(Reason.UNKNOWN)
        val t = ByteBuffer.wrap(table).order(ByteOrder.LITTLE_ENDIAN)
        var p = b.getInt(0x01A2)
        val end = p + b.getInt(0x01A6)
        if (p < 0 || end > table.size) throw Unsupported(Reason.UNKNOWN)
        while (p < end && table[p].toInt() == 1) p += 3 + (t.getShort(p + 1).toInt() and 0xFFFF)
        if (p >= end || table[p].toInt() != 2) throw Unsupported(Reason.UNKNOWN)
        val n = (t.getInt(p + 1) - 4) / 12
        val cps = p + 5
        val pcds = cps + (n + 1) * 4
        val sb = StringBuilder()
        for (i in 0 until n) {
            val chars = t.getInt(cps + (i + 1) * 4) - t.getInt(cps + i * 4)
            val fc = t.getInt(pcds + i * 8 + 2)
            val oneByte = fc and 0x40000000 != 0
            val off = if (oneByte) (fc and 0x3FFFFFFF) / 2 else fc
            val len = if (oneByte) chars else chars * 2
            if (chars <= 0 || off < 0 || off >= main.size) continue
            sb.append(String(main, off, minOf(len, main.size - off), if (oneByte) charset("windows-1252") else Charsets.UTF_16LE))
            if (sb.length > MAX_TEXT * 3) break
        }
        return plain(sb)
    }

    /** Служебные знаки Word: конец абзаца, ячейки, поля («HYPERLINK …» показывать не надо). */
    private fun plain(s: CharSequence): String {
        val out = StringBuilder()
        val fields = ArrayDeque<Boolean>() // true — сейчас идёт скрытая команда поля
        for (c in s) when (c.code) {
            0x13 -> fields.addLast(true)
            0x14 -> if (fields.isNotEmpty()) { fields.removeLast(); fields.addLast(false) }
            0x15 -> fields.removeLastOrNull()
            0x0D, 0x0B, 0x0C -> out.append('\n')
            0x07, 0x09 -> out.append(' ')
            else -> if (c.code >= 0x20 && fields.none { it }) out.append(c)
        }
        return out.toString()
    }

    /** Минимальное чтение контейнера OLE2 (Compound File). */
    private class Ole(private val d: ByteArray) {
        private val b = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN)
        private val size = 1 shl b.getShort(30).toInt().also { require(it in 9..12) }
        private val mini = 1 shl b.getShort(32).toInt().also { require(it in 4..9) }
        private val cutoff = b.getInt(56)
        private val fat: IntArray
        private val miniFat: IntArray
        private val dirs = HashMap<String, Pair<Int, Int>>()
        private val miniStream: ByteArray

        val names: Set<String> get() = dirs.keys

        init {
            val fatSectors = ArrayList<Int>()
            for (i in 0 until 109) b.getInt(76 + i * 4).let { if (it >= 0) fatSectors += it }
            var next = b.getInt(68)
            var guard = 0
            while (next >= 0 && guard++ < 10_000) {
                val at = pos(next)
                for (i in 0 until size / 4 - 1) b.getInt(at + i * 4).let { if (it >= 0) fatSectors += it }
                next = b.getInt(at + size - 4)
            }
            fat = ints(fatSectors.map { d.copyOfRange(pos(it), pos(it) + size) })
            miniFat = b.getInt(60).let { if (it < 0) IntArray(0) else ints(listOf(chain(it))) }
            val dir = chain(b.getInt(48))
            val db = ByteBuffer.wrap(dir).order(ByteOrder.LITTLE_ENDIAN)
            var root = -1 to 0
            for (o in 0..dir.size - 128 step 128) {
                val nameLen = db.getShort(o + 64).toInt()
                if (nameLen !in 2..64) continue
                val name = String(dir, o, nameLen - 2, Charsets.UTF_16LE)
                val entry = db.getInt(o + 116) to db.getInt(o + 120)
                when (dir[o + 66].toInt()) { 5 -> root = entry; 2 -> dirs.putIfAbsent(name, entry) }
            }
            miniStream = if (root.first < 0) ByteArray(0) else chain(root.first)
        }

        private fun pos(sector: Int): Int = (sector + 1) * size

        private fun ints(parts: List<ByteArray>): IntArray {
            val out = IntArray(parts.sumOf { it.size / 4 })
            var i = 0
            parts.forEach { p -> val x = ByteBuffer.wrap(p).order(ByteOrder.LITTLE_ENDIAN); repeat(p.size / 4) { out[i++] = x.getInt() } }
            return out
        }

        private fun chain(start: Int): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            var s = start
            var guard = 0
            while (s >= 0 && s < fat.size && guard++ <= fat.size) {
                val from = pos(s)
                if (from >= d.size) break
                out.write(d, from, minOf(size, d.size - from))
                s = fat[s]
            }
            return out.toByteArray()
        }

        fun stream(name: String): ByteArray? {
            val (start, len) = dirs[name] ?: return null
            if (len >= cutoff) return chain(start).let { it.copyOf(minOf(len, it.size)) }
            val out = java.io.ByteArrayOutputStream()
            var s = start
            var guard = 0
            while (s >= 0 && s < miniFat.size && guard++ <= miniFat.size && (s + 1) * mini <= miniStream.size) {
                out.write(miniStream, s * mini, mini)
                s = miniFat[s]
            }
            return out.toByteArray().let { it.copyOf(minOf(len, it.size)) }
        }

        companion object {
            private val magic = intArrayOf(0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1)
            fun isOle(h: ByteArray) = magic.indices.all { h[it] == magic[it].toByte() }
        }
    }
}
