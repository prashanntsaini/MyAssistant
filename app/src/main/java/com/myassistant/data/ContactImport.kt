package com.myassistant.data

import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Im
import android.provider.ContactsContract.CommonDataKinds.Nickname
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.Website

/** Brings people into the contact book from the phone's contacts, a .vcf file or a .csv file. */
object ContactImport {
    private const val WHATSAPP_PROFILE = "vnd.android.cursor.item/vnd.com.whatsapp.profile"

    // ---- the phone's own contacts ----

    /** Name, nickname, first mobile number, and any Instagram, Telegram or WhatsApp entry the phone already holds. */
    fun fromDevice(context: Context): List<BookContact> {
        class Draft(var name: String = "", var nickname: String = "", var mobile: String = "", var anyPhone: String = "",
                    var instagram: String = "", var telegram: String = "", var whatsapp: String = "")

        val drafts = LinkedHashMap<Long, Draft>()
        val mimes = arrayOf(Phone.CONTENT_ITEM_TYPE, Nickname.CONTENT_ITEM_TYPE, Im.CONTENT_ITEM_TYPE,
            Website.CONTENT_ITEM_TYPE, WHATSAPP_PROFILE)
        val selection = "${ContactsContract.Data.MIMETYPE} IN (${mimes.joinToString(",") { "?" }})"
        context.contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(
                ContactsContract.Data.CONTACT_ID, ContactsContract.Data.DISPLAY_NAME, ContactsContract.Data.MIMETYPE,
                ContactsContract.Data.DATA1, ContactsContract.Data.DATA2, ContactsContract.Data.DATA5, ContactsContract.Data.DATA6
            ),
            selection, mimes, null
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val d = drafts.getOrPut(id) { Draft() }
                if (d.name.isEmpty()) d.name = c.getString(1).orEmpty()
                val value = c.getString(3).orEmpty().trim()
                if (value.isEmpty()) continue
                when (c.getString(2)) {
                    Phone.CONTENT_ITEM_TYPE -> {
                        if (d.anyPhone.isEmpty()) d.anyPhone = value
                        if (d.mobile.isEmpty() && c.getInt(4) == Phone.TYPE_MOBILE) d.mobile = value
                    }
                    Nickname.CONTENT_ITEM_TYPE -> if (d.nickname.isEmpty()) d.nickname = value
                    Im.CONTENT_ITEM_TYPE -> {
                        val label = (c.getString(6) ?: "").lowercase()
                        when {
                            "insta" in label || "instagram.com" in value.lowercase() -> if (d.instagram.isEmpty()) d.instagram = value
                            "telegram" in label || "t.me/" in value.lowercase() -> if (d.telegram.isEmpty()) d.telegram = value
                        }
                    }
                    Website.CONTENT_ITEM_TYPE -> {
                        val v = value.lowercase()
                        if ("instagram.com/" in v && d.instagram.isEmpty()) d.instagram = value
                        if (("t.me/" in v || "telegram.me/" in v) && d.telegram.isEmpty()) d.telegram = value
                    }
                    WHATSAPP_PROFILE -> if (d.whatsapp.isEmpty()) d.whatsapp = value.substringBefore('@')
                }
            }
        }
        return drafts.values.filter { it.name.isNotBlank() }.map {
            BookContact(
                name = it.name, nickname = it.nickname,
                mobile = it.mobile.ifEmpty { it.anyPhone },
                instagram = it.instagram, telegram = it.telegram, whatsapp = it.whatsapp
            )
        }
    }

    // ---- files ----

    /** Picks the right reader from the text itself, so a wrongly named file still works. */
    fun fromText(text: String): List<BookContact> {
        val body = text.removePrefix("\uFEFF")
        return if (body.contains("BEGIN:VCARD", ignoreCase = true)) fromVcf(body) else fromCsv(body)
    }

    /** vCard (.vcf): what Google Contacts, iPhone and most phones export. */
    fun fromVcf(text: String): List<BookContact> {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n')
            .replace(Regex("\n[ \t]"), "") // folded lines
            .split('\n')
        val result = mutableListOf<BookContact>()
        var card: MutableMap<String, String>? = null
        for (line in lines) {
            val upper = line.trim().uppercase()
            if (upper == "BEGIN:VCARD") { card = mutableMapOf(); continue }
            if (upper == "END:VCARD") {
                card?.let { c ->
                    val name = c["name"].orEmpty().ifBlank { c["n"].orEmpty() }
                    if (name.isNotBlank()) {
                        result.add(
                            BookContact(
                                name = name, nickname = c["nickname"].orEmpty(),
                                mobile = c["mobile"].orEmpty().ifEmpty { c["tel"].orEmpty() },
                                whatsapp = c["whatsapp"].orEmpty(),
                                instagram = c["instagram"].orEmpty(), telegram = c["telegram"].orEmpty()
                            )
                        )
                    }
                }
                card = null
                continue
            }
            val c = card ?: continue
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val head = line.substring(0, colon)
            val value = unescape(line.substring(colon + 1)).trim()
            if (value.isEmpty()) continue
            val parts = head.split(';')
            val key = parts[0].substringAfterLast('.').uppercase()
            val types = parts.drop(1).joinToString(";").uppercase()
            val low = value.lowercase()
            when (key) {
                "FN" -> c["name"] = value
                "N" -> {
                    val f = value.split(';')
                    val full = listOf(f.getOrNull(1), f.getOrNull(2), f.getOrNull(0)).filterNot { it.isNullOrBlank() }.joinToString(" ")
                    c.putIfAbsent("n", full)
                }
                "NICKNAME" -> c.putIfAbsent("nickname", value.substringBefore(','))
                "TEL" -> {
                    when {
                        "WHATSAPP" in types -> c.putIfAbsent("whatsapp", value)
                        "CELL" in types || "MOBILE" in types -> c.putIfAbsent("mobile", value)
                        else -> c.putIfAbsent("tel", value)
                    }
                }
                "X-WHATSAPP" -> c.putIfAbsent("whatsapp", value)
                "X-INSTAGRAM" -> c.putIfAbsent("instagram", value)
                "X-TELEGRAM" -> c.putIfAbsent("telegram", value)
                "URL", "X-SOCIALPROFILE", "IMPP", "X-SOCIAL-PROFILE" -> when {
                    "instagram" in low || "INSTAGRAM" in types -> c.putIfAbsent("instagram", value)
                    "t.me/" in low || "telegram" in low || "TELEGRAM" in types -> c.putIfAbsent("telegram", value)
                    "wa.me/" in low || "WHATSAPP" in types -> c.putIfAbsent("whatsapp", value.substringAfter("wa.me/").substringBefore('?'))
                }
            }
        }
        return result
    }

    private fun unescape(v: String) = v.replace("\\n", " ").replace("\\N", " ").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\")

    /** CSV (.csv): the first row names the columns. Both our own layout and Google Contacts' export work. */
    fun fromCsv(text: String): List<BookContact> {
        val rows = parseCsv(text)
        if (rows.size < 2) return emptyList()
        val header = rows[0].map { key(it) }

        fun col(vararg names: String): List<Int> = names.flatMap { n -> header.indices.filter { header[it] == n } }.distinct()
        val name = col("name", "fullname", "displayname", "contact", "contactname", "naam")
        val first = col("firstname", "givenname")
        val last = col("lastname", "familyname", "surname")
        val nick = col("nickname", "nick", "petname", "shortname")
        val insta = col("instagram", "insta", "ig", "instagramusername", "instagramid", "instagramhandle")
        val wa = col("whatsapp", "whatsappno", "whatsappnumber", "whatsappnum", "wa", "wano")
        val mobile = col("mobile", "mobileno", "mobilenumber", "phone", "phoneno", "phonenumber", "phone1value", "number", "tel", "cell", "contactno")
        val tg = col("telegram", "telegramusername", "telegramid", "tg", "telegramno")
        if (name.isEmpty() && first.isEmpty()) return emptyList()

        fun cell(row: List<String>, cols: List<Int>) = cols.firstNotNullOfOrNull { row.getOrNull(it)?.trim()?.takeIf { v -> v.isNotEmpty() } }.orEmpty()

        return rows.drop(1).mapNotNull { row ->
            val full = cell(row, name).ifEmpty { listOf(cell(row, first), cell(row, last)).filter { it.isNotEmpty() }.joinToString(" ") }
            if (full.isBlank()) null
            else BookContact(
                name = full, nickname = cell(row, nick), instagram = cell(row, insta),
                whatsapp = cell(row, wa), mobile = cell(row, mobile), telegram = cell(row, tg)
            )
        }
    }

    private fun key(header: String) = header.lowercase().filter { it.isLetterOrDigit() }

    /** Small CSV reader: quoted cells, doubled quotes, and a comma, semicolon or tab as separator. */
    internal fun parseCsv(text: String): List<List<String>> {
        val body = text.removePrefix("\uFEFF")
        val firstLine = body.lineSequence().firstOrNull().orEmpty()
        val sep = listOf(',', ';', '\t').maxByOrNull { s -> firstLine.count { it == s } }?.takeIf { s -> firstLine.contains(s) } ?: ','
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        fun endCell() { row.add(cell.toString()); cell.clear() }
        fun endRow() {
            endCell()
            if (row.any { it.isNotBlank() }) rows.add(row)
            row = mutableListOf()
        }
        while (i < body.length) {
            val ch = body[i]
            when {
                quoted && ch == '"' && body.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                ch == '"' -> quoted = !quoted
                !quoted && ch == sep -> endCell()
                !quoted && ch == '\n' -> endRow()
                !quoted && ch == '\r' -> Unit
                else -> cell.append(ch)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }
}
