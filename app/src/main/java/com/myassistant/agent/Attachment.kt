package com.myassistant.agent

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.InputStream
import java.util.zip.ZipInputStream

private const val MAX_CHARS = 60_000
private const val MARKER = "\n\n[Attached file: "

/** A text or code file (or the text files inside a zip) the owner picked for the assistant to read. */
data class Attachment(val name: String, val text: String, val cut: Boolean) {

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
