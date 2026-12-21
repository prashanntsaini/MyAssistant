import com.myassistant.control.*
import com.myassistant.control.ScreenBrain.Snap
fun main() {
    main2()
    var fails = 0
    fun check(name: String, ok: Boolean) { println((if (ok) "PASS " else "FAIL ") + name); if (!ok) fails++ }
    // WebSites
    check("spotify url", WebSites.siteOf("https://open.spotify.com/search/x")?.key == "spotify")
    check("cut bar url", WebSites.siteOf("open.spotify.com/sea…")?.key == "spotify")
    check("telegram url", WebSites.siteOf("web.telegram.org/k/#@abc")?.key == "telegram")
    check("youtube m", WebSites.siteOf("m.youtube.com/watch?v=1")?.key == "youtube")
    check("other none", WebSites.siteOf("https://example.com") == null)
    check("lookalike host", WebSites.siteOf("https://open.spotify.com.evil.io/x") == null)
    check("bank sensitive", WebSites.isSensitiveUrl("https://netbanking.hdfcbank.com/x"))
    check("spotify not sensitive", !WebSites.isSensitiveUrl("https://open.spotify.com/search"))
    check("tg link", WebSites.telegramChatUrl("@durov") == "https://web.telegram.org/k/#@durov")
    check("tg bad", WebSites.telegramChatUrl("a b") == null)
    check("spotify search url", WebSites.spotifySearchUrl("ve maahi") == "https://open.spotify.com/search/ve%20maahi/tracks")
    check("play label", WebSites.label("spotify","play")!!.containsMatchIn("Play Ve Maahi by Arijit"))
    check("pause not play", !WebSites.label("spotify","play")!!.containsMatchIn("Pause"))
    // ScreenBrain
    val chat = listOf(
        Snap(0, text="Rahul", top=60,bottom=120), Snap(1, text="hey kaha ho", top=800,bottom=860),
        Snap(2, text="10:42", top=870,bottom=890), Snap(3, text="aa raha hu", top=950,bottom=1000),
        Snap(4, text="10:43", top=1010,bottom=1030),
        Snap(5, text="Message", desc="Message", id="entry", editable=true, top=2200,bottom=2260),
        Snap(6, desc="Send", clickable=true, top=2200,bottom=2260))
    val r1 = ScreenBrain.analyze("com.whatsapp", chat, 2400)
    check("chat kind", r1.kind == ScreenBrain.Kind.CHAT); check("chat composer", r1.composer == 5)
    check("chat msgs", r1.messages.containsAll(listOf("hey kaha ho","aa raha hu")) && r1.messages.none{ it=="10:42"})
    val list = listOf(Snap(0,text="WhatsApp",top=50,bottom=100),
        Snap(1,text="Rahul",clickable=true,top=300,bottom=360),Snap(2,text="10:42",top=300,bottom=330),Snap(3,text="2",top=340,bottom=370),
        Snap(4,text="Mom",clickable=true,top=500,bottom=560),Snap(5,text="Yesterday",top=500,bottom=530),
        Snap(6,text="Dad",clickable=true,top=700,bottom=760),Snap(7,text="09:10",top=700,bottom=730))
    val r2 = ScreenBrain.analyze("com.whatsapp", list, 2400)
    check("chat list", r2.kind == ScreenBrain.Kind.CHAT_LIST); check("unread", r2.unread == 1)
    val login = listOf(Snap(0,text="Your phone number",top=500,bottom=560), Snap(1,desc="Enter code",editable=true,top=700,bottom=760))
    check("login", ScreenBrain.analyze("org.telegram.messenger", login, 2400).kind == ScreenBrain.Kind.LOGIN)
    val web = listOf(Snap(0,desc="Log in",clickable=true,top=60,bottom=110), Snap(1,desc="Sign up",clickable=true,top=60,bottom=110))
    check("spotify login wall", ScreenBrain.analyze("com.android.chrome", web, 2400, url="open.spotify.com/search").kind == ScreenBrain.Kind.LOGIN)
    val mp = listOf(Snap(0,desc="Previous",clickable=true,top=2000,bottom=2100),Snap(1,desc="Pause",clickable=true,top=2000,bottom=2100),
        Snap(2,desc="Next",clickable=true,top=2000,bottom=2100),Snap(3,desc="Shuffle",clickable=true,top=2000,bottom=2100),Snap(4,text="Ve Maahi",top=1500,bottom=1560))
    check("music player web", ScreenBrain.analyze("com.android.chrome", mp, 2400, url="https://open.spotify.com/track/1").kind == ScreenBrain.Kind.MUSIC_PLAYER)
    check("music player app", ScreenBrain.analyze("com.spotify.music", mp, 2400).kind == ScreenBrain.Kind.MUSIC_PLAYER)
    val vp = listOf(Snap(0,desc="Pause",clickable=true,top=300,bottom=360),Snap(1,desc="Full screen",clickable=true,top=300,bottom=360),Snap(2,desc="Captions",clickable=true,top=300,bottom=360),Snap(3,text="Title",top=700,bottom=760))
    check("video player", ScreenBrain.analyze("com.google.android.youtube", vp, 2400).kind == ScreenBrain.Kind.VIDEO_PLAYER)
    val res = listOf(Snap(0,text="Songs",top=500,bottom=540),Snap(1,text="Artists",top=900,bottom=940),Snap(2,text="Top result",top=300,bottom=340),Snap(3,desc="Play Ve Maahi",clickable=true,top=400,bottom=450))
    check("results", ScreenBrain.analyze("com.android.chrome", res, 2400, url="open.spotify.com/search/x/tracks").kind == ScreenBrain.Kind.SEARCH_RESULTS)
    val pop = listOf(Snap(0,text="Get the app",top=900,bottom=950),Snap(1,desc="Not now",clickable=true,top=1100,bottom=1150),Snap(2,desc="Continue in browser",clickable=true,top=1200,bottom=1250))
    val rp = ScreenBrain.analyze("com.android.chrome", pop, 2400, url="open.spotify.com")
    check("popup", rp.kind == ScreenBrain.Kind.POPUP && rp.next.first().contains("node 1"))
    check("empty", ScreenBrain.analyze("x.y", emptyList(), 2400).kind == ScreenBrain.Kind.EMPTY)
    println(r1.toMap())
    println("fails=$fails"); if (fails > 0) kotlin.system.exitProcess(1)
}
