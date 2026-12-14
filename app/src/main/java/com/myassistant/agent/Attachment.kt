package com.myassistant.agent

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.util.Base64
import java.io.ByteArrayOutputStream
import android.net.Uri
import android.provider.OpenableColumns
import java.io.InputStream
import java.util.zip.ZipInputStream

private const val MAX_CHARS = 60_000
private const val MARKER = "\n\n[Attached file: "

/** A text or code file (or the text files inside a zip) the owner picked for the assistant to read. */
data class Attachment(
    val name: String,
    val text: String,
    val cut: Boolean,
    /** Photos or PDF pages as data URLs, for models that can see. */
    val images: List<String> = emptyList(),
    val photo: Uri? = null
) {

    fun addTo(command: String): String {
        val note = if (cut) "\n[Only the first part fits. Say so if it matters.]" else ""
        return "$command$MARKER$name]\n<<<FILE\n$text\nFILE>>>$note"
    }

    companion object {
        private val textTypes = ("kt kts java py js ts jsx tsx html css json xml yml yaml md txt csv c h cpp cs go rs php " +
            "rb swift sql sh gradle properties toml ini dart vue").split(" ").toSet()

        /** The command without the file, so chat history stays small. */
        fun strip(command: String) = command.substringBefore(MARKER)

        fun read(context: Context, uri: Uri): Attachment {
            val resolver = context.contentResolver
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "file"
            val type = resolver.getType(uri).orEmpty()
            if (type.startsWith("image/")) {
                require(android.os.Build.VERSION.SDK_INT >= 28) { "Photos need Android 9 or newer." }
                return Attachment(name, "(photo attached)", false, listOf(dataUrl(loadBitmap(context, uri))), uri)
            }
            if (type == "application/pdf" || name.endsWith(".pdf", ignoreCase = true)) return pdf(context, uri, name)
            val out = StringBuilder()
            var cut = false
            (resolver.openInputStream(uri) ?: error("Could not open the file.")).use { input ->
                if (name.endsWith(".zip", ignoreCase = true)) {
                    val zip = ZipInputStream(input)
                    while (!cut) {
                        val entry = zip.nextEntry ?: break
                        if (entry.isDirectory || entry.name.substringAfterLast('.').lowercase() !in textTypes) continue
                        out.append("\n=== ").append(entry.name).append(" ===\n")
                        cut = append(zip, out)
                    }
                } else {
                    cut = append(input, out)
                }
            }
            require(out.isNotBlank() && '\u0000' !in out) { "Only text, code and zip files can be read." }
            return Attachment(name, out.toString(), cut)
        }

        /** The picture, scaled down while decoding so a large photo does not run out of memory. */
        fun loadBitmap(context: Context, uri: Uri): Bitmap {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val largest = maxOf(info.size.width, info.size.height)
                if (largest > 2000) decoder.setTargetSampleSize((largest + 1999) / 2000)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }

        private fun dataUrl(bitmap: Bitmap): String {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
            return "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }

        private fun pdf(context: Context, uri: Uri, name: String): Attachment {
            val file = context.contentResolver.openFileDescriptor(uri, "r") ?: error("Could not open the file.")
            return file.use {
                PdfRenderer(it).use { renderer ->
                    val pages = (0 until minOf(renderer.pageCount, 5)).map { index ->
                        renderer.openPage(index).use { page ->
                            val height = (1200L * page.height / page.width).toInt().coerceIn(1, 2400)
                            val bitmap = Bitmap.createBitmap(1200, height, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            dataUrl(bitmap).also { bitmap.recycle() }
                        }
                    }
                    Attachment(name, "(PDF pages attached as pictures)", renderer.pageCount > 5, pages)
                }
            }
        }

        /** Adds the stream's text up to the limit. True when something was left out. Does not close the stream. */
        private fun append(input: InputStream, out: StringBuilder): Boolean {
            val reader = input.reader()
            val buffer = CharArray(4096)
            while (true) {
                val n = reader.read(buffer)
                if (n < 0) return false
                val room = MAX_CHARS - out.length
                out.append(buffer, 0, minOf(n, maxOf(room, 0)))
                if (n > room) return true
            }
        }
    }
}
