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

/** Photos, files and camera pictures together: no more than this many can wait in one message. */
const val MAX_ATTACHMENTS = 20

/** What the model can take in one message: text for all files together, and the size of all pictures together. */
private const val TOTAL_CHARS = 150_000
private const val IMAGE_BUDGET = 12_000_000
private const val MAX_IMAGES = 40

/** A text or code file (or the text files inside a zip), photo or PDF the owner picked for the assistant to read. */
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

        /**
         * Several files as one: every file's text under its own heading, and all pictures in order.
         * The text and the pictures are kept within what a single request can carry; the rest is left out and marked as cut.
         */
        fun bundle(files: List<Attachment>): Attachment {
            if (files.size == 1) return files[0]
            val text = StringBuilder("The owner attached ${files.size} files. Pictures follow this message in the order named below.")
            val images = ArrayList<String>()
            var used = 0
            var cut = false
            files.forEachIndexed { i, f ->
                text.append("\n\n=== File ${i + 1} of ${files.size}: ${f.name} ===\n")
                if (f.cut) cut = true
                if (f.images.isEmpty()) {
                    val room = (TOTAL_CHARS - text.length).coerceAtLeast(0)
                    text.append(f.text.take(room))
                    if (f.text.length > room) cut = true
                } else {
                    val first = images.size + 1
                    for (url in f.images) {
                        if (images.size >= MAX_IMAGES || used + url.length > IMAGE_BUDGET) { cut = true; break }
                        used += url.length
                        images.add(url)
                    }
                    val kept = images.size - first + 1
                    text.append(
                        when {
                            kept <= 0 -> "(too many pictures: this one was left out)"
                            kept == 1 -> "(${f.text.trim('(', ')')}: picture $first)"
                            else -> "(${f.text.trim('(', ')')}: pictures $first to ${first + kept - 1})"
                        }
                    )
                }
            }
            return Attachment("${files.size} files", text.toString(), cut, images, files.firstNotNullOfOrNull { it.photo })
        }

        /** The command without the file, so chat history stays small. */
        fun strip(command: String) = command.substringBefore(MARKER)

        fun displayName(context: Context, uri: Uri): String =
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }.getOrNull() ?: "file"

        /** [many] is true when more files are being attached: pictures are then kept smaller so that all of them fit. */
        fun read(context: Context, uri: Uri, many: Boolean = false): Attachment {
            val resolver = context.contentResolver
            val name = displayName(context, uri)
            val type = resolver.getType(uri).orEmpty()
            if (type.startsWith("image/")) {
                require(android.os.Build.VERSION.SDK_INT >= 28) { "Photos need Android 9 or newer." }
                val side = if (many) 1280 else 2000
                return Attachment(name, "(photo attached)", false, listOf(dataUrl(loadBitmap(context, uri, side), if (many) 75 else 80)), uri)
            }
            if (type == "application/pdf" || name.endsWith(".pdf", ignoreCase = true)) return pdf(context, uri, name, many)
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
        fun loadBitmap(context: Context, uri: Uri, maxSide: Int = 2000): Bitmap {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val largest = maxOf(info.size.width, info.size.height)
                if (largest > maxSide) decoder.setTargetSampleSize((largest + maxSide - 1) / maxSide)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }

        private fun dataUrl(bitmap: Bitmap, quality: Int = 80): String {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            return "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }

        private fun pdf(context: Context, uri: Uri, name: String, many: Boolean): Attachment {
            val file = context.contentResolver.openFileDescriptor(uri, "r") ?: error("Could not open the file.")
            val limit = if (many) 3 else 5
            val width = if (many) 1000 else 1200
            return file.use {
                PdfRenderer(it).use { renderer ->
                    val pages = (0 until minOf(renderer.pageCount, limit)).map { index ->
                        renderer.openPage(index).use { page ->
                            val height = (width.toLong() * page.height / page.width).toInt().coerceIn(1, 2400)
                            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            dataUrl(bitmap, if (many) 75 else 80).also { bitmap.recycle() }
                        }
                    }
                    Attachment(name, "(PDF pages attached as pictures)", renderer.pageCount > limit, pages)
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
