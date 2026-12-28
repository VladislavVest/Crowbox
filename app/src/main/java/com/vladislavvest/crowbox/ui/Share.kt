package com.vladislavvest.crowbox.ui

import com.vladislavvest.crowbox.tr

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.vladislavvest.crowbox.data.Card
import java.io.File

object Share {
    fun text(card: Card): String = buildString {
        append(com.vladislavvest.crowbox.CrowApp.instance.catOf(card.category).emoji).append(' ').append(card.title).append('\n')
        if (card.summary.isNotBlank()) append(card.summary).append('\n')
        if (card.details.isNotBlank()) append('\n').append(card.details).append('\n')
        if (card.link.isNotBlank()) append('\n').append(card.link).append('\n')
        append(signature())
    }

    /** «Сохранено в Crowbox» со ссылкой; выключается в Меню ☰ → Вид и звук. */
    fun signature(): String {
        if (!com.vladislavvest.crowbox.CrowApp.instance.prefs.shareSignature) return ""
        val link = if (com.vladislavvest.crowbox.BuildConfig.SELF_UPDATE) com.vladislavvest.crowbox.CrowApp.DOWNLOAD_URL else com.vladislavvest.crowbox.CrowApp.RUSTORE_URL
        return tr("\n🪶 Сохранено в Crowbox: $link", "\n🪶 Saved in Crowbox: $link")
    }

    /** Сам присланный документ (null, если файла уже нет). */
    private fun docUri(ctx: Context, card: Card): Uri? = (if (card.file.startsWith("/")) File(card.file) else File(ctx.filesDir, "docs/" + card.file)).takeIf { card.file.isNotBlank() && it.isFile }
        ?.let { runCatching { FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", it) }.getOrNull() }

    private fun docMime(card: Card) = com.vladislavvest.crowbox.scan.DocText.Kind.ofFile(card.file)?.mime ?: "*/*"

    /** Открыть документ в приложении, которое его понимает (Word, просмотр PDF). */
    fun openFile(ctx: Context, card: Card) {
        val uri = docUri(ctx, card)
        val ok = uri != null && runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, docMime(card)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }.isSuccess
        if (!ok) android.widget.Toast.makeText(
            ctx, if (uri == null) tr("Файла уже нет", "The file is gone") else tr("Нет приложения, чтобы это открыть", "No app to open this"), android.widget.Toast.LENGTH_SHORT,
        ).show()
    }

    fun send(ctx: Context, card: Card, withImage: Boolean) {
        docUri(ctx, card)?.takeIf { withImage }?.let { uri ->
            val i = Intent(Intent.ACTION_SEND).setType(docMime(card)).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            ctx.startActivity(Intent.createChooser(i, tr("Поделиться файлом", "Share file")))
            return
        }
        val intent = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, text(card))
        var image: Uri? = null
        if (withImage && card.imageUri.isNotBlank()) {
            image = runCatching {
                val dir = File(ctx.cacheDir, "shared").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                val f = File(dir, "crowbox_${card.id}.png")
                ctx.contentResolver.openInputStream(Uri.parse(card.imageUri))!!.use { inp ->
                    f.outputStream().use { inp.copyTo(it) }
                }
                FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
            }.getOrNull()
        }
        if (image != null) {
            intent.type = "image/*"
            intent.putExtra(Intent.EXTRA_STREAM, image)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else {
            intent.type = "text/plain"
        }
        ctx.startActivity(Intent.createChooser(intent, tr("Поделиться карточкой", "Share card")))
    }
}
