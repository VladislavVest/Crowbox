package com.vladislavvest.crowbox

import com.vladislavvest.crowbox.scan.DocFolders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class DocFoldersTest {
    private val day = 86_400_000L
    private val now = System.currentTimeMillis()

    private fun File.put(path: String, daysAgo: Int = 1, text: String = "x") = File(this, path).apply {
        parentFile!!.mkdirs(); writeText(text); setLastModified(now - daysAgo * day)
    }

    @Test fun findsOnlyFinishedDocuments() {
        val root = Files.createTempDirectory("downloads").toFile()
        try {
            root.put("a.pdf", 1); root.put("Telegram/b.DOCX", 3); root.put("c.xlsx", 40)
            listOf("photo.jpg", "~\$a.docx", "d.pdf.crdownload", ".hidden/e.pdf", ".trashed-f.pdf", "1/2/3/4/5/deep.pdf").forEach { root.put(it) }
            root.put("empty.pdf", text = "")
            File(root, "now.pdf").apply { writeText("x"); setLastModified(now - 500) }
            val got = DocFolders.find(listOf(root, File(root, "нет")), now)
            assertEquals(listOf("a.pdf", "b.DOCX", "c.xlsx"), got.map { it.name })
            assertEquals(2, DocFolders.within(got, 7, now).size)
            assertEquals(3, DocFolders.within(got, 0, now).size)
            assertTrue(DocFolders.within(got, -1, now).isEmpty())
        } finally { root.deleteRecursively() }
    }

    @Test fun showsWhereElseDocumentsAre() {
        val phone = Files.createTempDirectory("phone").toFile()
        try {
            listOf("Download/a.pdf", "Work/b.pdf", "Work/c.docx", "Android/media/chat/Docs/d.pdf", "Android/data/app/e.pdf", ".hidden/f.pdf", "Pictures/g.jpg", "root.pdf").forEach { phone.put(it) }
            val base = listOf(File(phone, "Download"))
            assertEquals(listOf("Work" to 2, "Docs" to 1), DocFolders.elsewhere(emptyList(), phone, base).map { it.first.name to it.second })
            assertEquals(listOf("Docs"), DocFolders.elsewhere(listOf(File(phone, "Work").path), phone, base).map { it.first.name })
        } finally { phone.deleteRecursively() }
    }

    @Test fun pathFromPhonePicker() {
        val phone = File("/storage/emulated/0")
        fun path(id: String) = DocFolders.fromPicker(id, phone)?.path
        assertEquals("/storage/emulated/0/Work/Договоры", path("primary:Work/Договоры"))
        assertEquals("/storage/1A2B-3C4D/Work", path("1A2B-3C4D:Work"))
        assertEquals("/storage/emulated/0/Documents/x", path("home:x"))
        for (bad in listOf("primary:", "downloads", "msd:42", "primary:../../data")) assertEquals(bad, null, path(bad))
    }

    @Test fun ownFoldersDoNotRepeat() {
        val base = listOf(File("/s/Download"))
        assertTrue(DocFolders.covered(File("/s/Download/Telegram"), emptyList(), base))
        assertTrue(DocFolders.covered(File("/s/Work"), listOf("/s/Work"), base))
        assertTrue(!DocFolders.covered(File("/s/Work2"), listOf("/s/Work"), base))
        // папка сверху заменяет те, что внутри неё
        assertEquals(listOf("/s/A", "/s/Work"), DocFolders.plus(listOf("/s/Work/x", "/s/A"), File("/s/Work")))
    }
}
