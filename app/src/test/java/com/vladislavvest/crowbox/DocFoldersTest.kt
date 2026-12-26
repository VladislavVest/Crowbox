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
}
