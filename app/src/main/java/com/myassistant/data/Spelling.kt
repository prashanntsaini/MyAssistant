package com.myassistant.data

/** Proper English spelling for names and English words that speech recognition returns in Devanagari. */
object Spelling {
    val brands = mapOf(
        "स्पॉटिफाई" to "Spotify",
        "स्पॉटिफ़ाई" to "Spotify",
        "स्पोटिफाई" to "Spotify",
        "व्हाट्सएप" to "WhatsApp",
        "व्हाट्सऐप" to "WhatsApp",
        "वॉट्सऐप" to "WhatsApp",
        "वाट्सएप" to "WhatsApp",
        "यूट्यूब" to "YouTube",
        "इंस्टाग्राम" to "Instagram",
        "फेसबुक" to "Facebook",
        "टेलीग्राम" to "Telegram",
        "स्नैपचैट" to "Snapchat",
        "गूगल" to "Google",
        "जीमेल" to "Gmail",
        "क्रोम" to "Chrome",
        "नेटफ्लिक्स" to "Netflix",
        "अमेज़न" to "Amazon",
        "अमेजन" to "Amazon",
        "फ्लिपकार्ट" to "Flipkart",
        "पेटीएम" to "Paytm",
        "ट्विटर" to "Twitter",
        "जेमिनी" to "Gemini"
    )
    private val words = mapOf(
        "ऐप" to "app",
        "एप" to "app",
        "फ़ोन" to "phone",
        "फोन" to "phone",
        "कॉल" to "call",
        "मैसेज" to "message",
        "अलार्म" to "alarm",
        "टाइमर" to "timer",
        "कैलेंडर" to "calendar",
        "वाईफाई" to "Wi-Fi",
        "ब्लूटूथ" to "Bluetooth",
        "टॉर्च" to "torch",
        "वीडियो" to "video",
        "म्यूजिक" to "music",
        "म्यूज़िक" to "music",
        "सेटिंग" to "setting",
        "सेटिंग्स" to "settings",
        "कैमरा" to "camera",
        "फाइल" to "file",
        "फ़ाइल" to "file",
        "अपलोड" to "upload",
        "डाउनलोड" to "download",
        "कोड" to "code",
        "बग" to "bug",
        "एडिट" to "edit",
        "नंबर" to "number",
        "गेम" to "game",
        "स्कोर" to "score",
        "बिल" to "bill",
        "पासवर्ड" to "password",
        "पार्किंग" to "parking",
        "क्लास" to "class",
        "रिमाइंडर" to "reminder",
        "स्क्रॉल" to "scroll",
        "ओपन" to "open",
        "प्ले" to "play",
        "सर्च" to "search",
        "नोटिफिकेशन" to "notification",
        "बैटरी" to "battery",
        "वॉल्यूम" to "volume",
        "ब्राइटनेस" to "brightness",
        "प्लीज" to "please",
        "टीम" to "team",
        "गुड" to "good",
        "मॉर्निंग" to "morning",
        "नाइट" to "night",
        "ऑन" to "on",
        "ऑफ" to "off",
        "लिस्ट" to "list"
    )
    private val devanagari = Regex("[\\u0900-\\u0963\\u0971-\\u097F]+")

    fun of(word: String): String? = brands[word] ?: words[word]

    /** Only app and brand names, so Hindi command words stay as they were heard. */
    fun fixNames(text: String): String = devanagari.replace(text) { brands[it.value] ?: it.value }
}
