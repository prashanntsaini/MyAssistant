import com.myassistant.agent.BrainKnowledge
import java.time.LocalDate
fun main2() {
    val today = LocalDate.of(2026, 12, 21) // Monday
    var fails = 0
    fun t(q: String, want: String?) { val a = BrainKnowledge.answer(q, today); val ok = if (want == null) a == null else a?.contains(want) == true
        println((if (ok) "PASS " else "FAIL ") + q + " -> " + a?.take(70)); if (!ok) fails++ }
    t("spotify web ka structure batao", "Spotify Web Player")
    t("telegram browser kaise dikhta hai", "Telegram Web")
    t("telegram app ka structure", "Telegram app")
    t("whatsapp ka structure samjhao", "WhatsApp app")
    t("youtube web layout", "YouTube in a browser")
    t("kal ki date", "Tuesday, 22 December 2026")
    t("parso din kya hai", "Wednesday, 23 December 2026")
    t("yesterday ki date", "Sunday, 20 December 2026")
    t("what is the date tomorrow", "22 December 2026")
    t("10 din baad ki date", "31 December 2026")
    t("5 days ago", "16 December 2026")
    t("naye saal mein kitne din bache", "11 days")
    t("is saal kitne din bache", "10 days")
    t("2028 leap year hai", "Yes")
    t("2027 leap year hai kya", "No")
    t("kaun sa week hai", "week 52")
    t("kaun sa mahina hai", "December 2026")
    t("weekend kab hai", "5 days")
    t("brain kitna bada hai", "apps are built")
    t("tum browser mein kya kya kar sakte ho", "websites")
    t("hello", null)
    t("spotify kholo", null)
    println("fails2=$fails")
    if (fails > 0) kotlin.system.exitProcess(1)
}
