package com.sham.missions

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import kotlin.math.*
import kotlin.random.Random

interface Host {
    fun speak(text: String)
    fun hush()
    fun horn()
    fun quit()
    fun onGl(f: () -> Unit)
    fun open(url: String)
}

enum class Screen { LOADING, WELCOME, MENU, MAP, OPTIONS, HELP, PLAY, PAUSE, BUS }
/** النافذة المفتوحة فوق اللوبي */
private enum class Panel { NONE, HERO, CAR, MISSIONS, WALLET, ABOUT }

private const val YOUTUBE = "https://youtube.com/@xp_gaminj-47?si=sru7WwlbhkhlhMjv"

private const val GOLD = 0xFFE9B949.toInt()
private const val INK = 0xD90C1014.toInt()

/** كل الواجهة مرسومة يدويًا: القوائم والأزرار والأيقونات والخريطة والنقود */
class Ui(context: Context, private val game: Game, private val save: Save, private val host: Host) : View(context) {
    @Volatile var screen = Screen.LOADING
    var progress = 0
    var error: String? = null

    private class Hit(val id: String, val l: Float, val t: Float, val r: Float, val b: Float, val tap: (Float) -> Unit)

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hits = ArrayList<Hit>()
    private val pressed = HashMap<Int, Hit>()
    private var s = 1f
    private var w = 800f
    private var h = 360f
    private var padId = -1
    private var lookId = -1
    private var padX = 0f
    private var padY = 0f
    private var lx = 0f
    private var ly = 0f
    private var pinch = 0f

    private var panel = Panel.NONE
    private var hidden = false
    private var wantColor = -1
    private val images = HashMap<String, Bitmap?>()
    private var picked = -1
    private var mapTap: (Float, Float) -> Unit = { _, _ -> }
    private var back = Screen.MENU
    private var speaker: String? = null
    private var line = ""
    private var after: () -> Unit = {}
    private var note = ""
    private var noteUntil = 0L

    // ---------- أحداث ----------
    fun say(name: String, text: String, done: () -> Unit) {
        speaker = name; line = forHero(text.replace("يا سامر", "يا ${save.heroName}"), save.female); after = done
        reset(); host.speak(line)
    }

    fun toast(text: String) { note = forHero(text, save.female); noteUntil = System.currentTimeMillis() + 2600 }

    fun go(to: Screen) {
        reset(); speaker = null; picked = -1; hidden = false
        closePanel()
        host.hush()
        screen = to
        game.paused = to == Screen.PAUSE || to == Screen.MAP || (to == Screen.OPTIONS && back == Screen.PAUSE)
        if (to == Screen.MENU) { game.mode = Mode.LOBBY; host.onGl { game.rest() } }
        if (to == Screen.PLAY) game.mode = Mode.PLAY
    }

    fun onBack(): Unit = when (screen) {
        Screen.LOADING, Screen.WELCOME -> host.quit()
        Screen.MENU -> when {
            hidden -> hidden = false
            panel != Panel.NONE && save.hero >= 0 -> closePanel()
            else -> host.quit()
        }
        Screen.PLAY -> go(Screen.PAUSE)
        Screen.PAUSE -> go(Screen.PLAY)
        Screen.MAP, Screen.OPTIONS -> go(back)
        Screen.BUS -> {}
        else -> go(Screen.MENU)
    }

    fun reset() { padId = -1; lookId = -1; pinch = 0f; pressed.clear(); game.joyX = 0f; game.joyY = 0f }

    // ---------- أدوات الرسم ----------
    private fun fill(color: Int) { p.style = Paint.Style.FILL; p.color = color }
    private fun stroke(color: Int, width: Float) { p.style = Paint.Style.STROKE; p.color = color; p.strokeWidth = width; p.strokeCap = Paint.Cap.ROUND }
    private fun rect(c: Canvas, l: Float, t: Float, r: Float, b: Float, color: Int, radius: Float = 0f) {
        fill(color); c.drawRoundRect(l, t, r, b, radius, radius, p)
    }
    private fun frame(c: Canvas, l: Float, t: Float, r: Float, b: Float, color: Int, radius: Float, width: Float = 1.5f) {
        stroke(color, width); c.drawRoundRect(l, t, r, b, radius, radius, p)
    }
    private fun line(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float) = c.drawLine(x0, y0, x1, y1, p)

    private fun text(c: Canvas, str: String, x: Float, y: Float, size: Float, color: Int = Color.WHITE,
                     align: Paint.Align = Paint.Align.CENTER, bold: Boolean = false) {
        fill(color)
        p.textSize = size; p.textAlign = align
        p.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        p.setShadowLayer(3f, 0f, 1.5f, 0xB0000000.toInt())
        c.drawText(str, x, y, p)
        p.setShadowLayer(0f, 0f, 0f, 0)
    }

    private fun wrap(str: String, size: Float, max: Float): List<String> {
        p.textSize = size
        val out = ArrayList<String>()
        var cur = ""
        for (word in str.split(" ")) {
            val next = if (cur.isEmpty()) word else "$cur $word"
            if (p.measureText(next) > max && cur.isNotEmpty()) { out.add(cur); cur = word } else cur = next
        }
        if (cur.isNotEmpty()) out.add(cur)
        return out
    }

    private fun hit(id: String, l: Float, t: Float, r: Float, b: Float, tap: (Float) -> Unit) = hits.add(Hit(id, l, t, r, b, tap))
    private fun down(id: String) = pressed.values.any { it.id == id }

    private fun button(c: Canvas, id: String, label: String, l: Float, t: Float, r: Float, b: Float, on: Boolean = false, tap: () -> Unit) {
        rect(c, l, t, r, b, if (on) 0xF2E9B949.toInt() else if (down(id)) 0x66FFFFFF else 0x99101418.toInt(), 8f)
        frame(c, l, t, r, b, 0x88FFFFFF.toInt(), 8f, 1f)
        text(c, label, (l + r) / 2, (t + b) / 2 + 5f, 14f, if (on) 0xFF15100A.toInt() else Color.WHITE, bold = true)
        hit(id, l, t, r, b) { tap() }
    }

    private fun round(c: Canvas, id: String, icon: String, x: Float, y: Float, r: Float, on: Boolean = false, tap: () -> Unit) {
        fill(if (on) 0xB0E9B949.toInt() else if (down(id)) 0x77FFFFFF else 0x55101418)
        c.drawCircle(x, y, r, p)
        stroke(0xB0FFFFFF.toInt(), 1.6f); c.drawCircle(x, y, r, p)
        icon(c, icon, x, y, r * 0.5f)
        hit(id, x - r, y - r, x + r, y + r) { tap() }
    }

    private fun icon(c: Canvas, name: String, x: Float, y: Float, r: Float, color: Int = Color.WHITE) {
        stroke(color, r * 0.2f)
        fun l(a: Float, b: Float, d: Float, e: Float) = line(c, x + a * r, y + b * r, x + d * r, y + e * r)
        when (name) {
            "pause" -> { p.strokeWidth = r * 0.38f; l(-0.4f, -0.7f, -0.4f, 0.7f); l(0.4f, -0.7f, 0.4f, 0.7f) }
            "jump" -> { l(-0.8f, 0.2f, 0f, -0.6f); l(0f, -0.6f, 0.8f, 0.2f); l(-0.6f, 0.8f, 0.6f, 0.8f) }
            "crouch" -> { l(-0.8f, -0.4f, 0f, 0.4f); l(0f, 0.4f, 0.8f, -0.4f); l(-0.6f, 0.8f, 0.6f, 0.8f) }
            "run" -> for (o in floatArrayOf(-0.45f, 0.35f)) { l(o - 0.3f, -0.6f, o + 0.3f, 0f); l(o + 0.3f, 0f, o - 0.3f, 0.6f) }
            "hand" -> {
                for (i in 0..3) l(-0.45f + i * 0.3f, 0.2f, -0.45f + i * 0.3f, -0.75f + abs(i - 1.5f) * 0.14f)
                l(-0.8f, 0f, -0.45f, 0.45f)
                p.strokeWidth = r * 0.75f; l(-0.15f, 0.4f, 0.15f, 0.4f)
            }
            "wheel" -> { c.drawCircle(x, y, r * 0.9f, p); c.drawCircle(x, y, r * 0.22f, p); l(-0.9f, 0f, -0.22f, 0f); l(0.22f, 0f, 0.9f, 0f); l(0f, 0.22f, 0f, 0.9f) }
            "exit" -> { l(0.1f, -0.8f, -0.7f, -0.8f); l(-0.7f, -0.8f, -0.7f, 0.8f); l(-0.7f, 0.8f, 0.1f, 0.8f); l(-0.2f, 0f, 0.85f, 0f); l(0.45f, -0.4f, 0.85f, 0f); l(0.45f, 0.4f, 0.85f, 0f) }
            "horn" -> { l(-0.8f, -0.25f, -0.3f, -0.25f); l(-0.8f, 0.25f, -0.3f, 0.25f); l(-0.8f, -0.25f, -0.8f, 0.25f); l(-0.3f, -0.25f, 0.25f, -0.7f); l(-0.3f, 0.25f, 0.25f, 0.7f); l(0.25f, -0.7f, 0.25f, 0.7f); l(0.6f, -0.35f, 0.85f, -0.5f); l(0.65f, 0f, 0.95f, 0f); l(0.6f, 0.35f, 0.85f, 0.5f) }
            "light" -> { c.drawCircle(x - r * 0.35f, y, r * 0.45f, p); for (o in floatArrayOf(-0.5f, 0f, 0.5f)) l(0.3f, o, 0.9f, o * 1.3f) }
            "camera" -> { c.drawRoundRect(x - r * 0.9f, y - r * 0.45f, x + r * 0.9f, y + r * 0.65f, r * 0.2f, r * 0.2f, p); c.drawCircle(x, y + r * 0.1f, r * 0.33f, p); l(-0.35f, -0.45f, -0.15f, -0.75f); l(-0.15f, -0.75f, 0.35f, -0.75f); l(0.35f, -0.75f, 0.5f, -0.45f) }
            "map" -> { for (i in 0..3) l(-0.9f + i * 0.6f, if (i % 2 == 0) -0.6f else -0.85f, -0.9f + i * 0.6f, if (i % 2 == 0) 0.85f else 0.6f)
                for (i in 0..2) { val a = if (i % 2 == 0) -0.6f else -0.85f; val b = if (i % 2 == 0) -0.85f else -0.6f; l(-0.9f + i * 0.6f, a, -0.3f + i * 0.6f, b); l(-0.9f + i * 0.6f, a + 1.45f, -0.3f + i * 0.6f, b + 1.45f) } }
            "lock" -> { c.drawCircle(x, y - r * 0.25f, r * 0.42f, p); rect(c, x - r * 0.65f, y - r * 0.15f, x + r * 0.65f, y + r * 0.8f, color, r * 0.15f) }
            "pin" -> { fill(color); c.drawCircle(x, y - r * 0.4f, r * 0.55f, p); val t = Path(); t.moveTo(x - r * 0.5f, y - r * 0.2f); t.lineTo(x + r * 0.5f, y - r * 0.2f); t.lineTo(x, y + r * 0.85f); t.close(); c.drawPath(t, p); fill(INK); c.drawCircle(x, y - r * 0.4f, r * 0.2f, p) }
            "coin" -> { fill(GOLD); c.drawCircle(x, y, r, p); stroke(0xFF8A6414.toInt(), r * 0.16f); c.drawCircle(x, y, r * 0.68f, p); l(0f, -0.35f, 0f, 0.35f) }
            "back" -> { l(-0.3f, -0.7f, 0.4f, 0f); l(0.4f, 0f, -0.3f, 0.7f) }
            "next" -> { l(0.3f, -0.7f, -0.4f, 0f); l(-0.4f, 0f, 0.3f, 0.7f) }
            "close" -> { l(-0.6f, -0.6f, 0.6f, 0.6f); l(0.6f, -0.6f, -0.6f, 0.6f) }
            "gear" -> { c.drawCircle(x, y, r * 0.55f, p); c.drawCircle(x, y, r * 0.16f, p); for (k in 0..7) { val a = k * 0.7854f; l(cos(a) * 0.62f, sin(a) * 0.62f, cos(a), sin(a)) } }
            "help" -> { c.drawCircle(x, y, r, p); text(c, "؟", x, y + r * 0.5f, r * 1.4f, color, bold = true) }
            "info" -> { c.drawCircle(x, y, r, p); l(0f, -0.1f, 0f, 0.5f); l(0f, -0.5f, 0f, -0.45f) }
            "speaker", "mute" -> {
                l(-0.9f, -0.3f, -0.45f, -0.3f); l(-0.9f, 0.3f, -0.45f, 0.3f); l(-0.9f, -0.3f, -0.9f, 0.3f)
                l(-0.45f, -0.3f, 0.05f, -0.75f); l(-0.45f, 0.3f, 0.05f, 0.75f); l(0.05f, -0.75f, 0.05f, 0.75f)
                if (name == "speaker") { l(0.4f, -0.4f, 0.55f, 0f); l(0.55f, 0f, 0.4f, 0.4f); l(0.7f, -0.7f, 0.95f, 0f); l(0.95f, 0f, 0.7f, 0.7f) }
                else { l(0.35f, -0.35f, 0.95f, 0.35f); l(0.95f, -0.35f, 0.35f, 0.35f) }
            }
            "sun" -> { c.drawCircle(x, y, r * 0.4f, p); for (k in 0..7) { val a = k * 0.7854f; l(cos(a) * 0.65f, sin(a) * 0.65f, cos(a), sin(a)) } }
            "eye" -> { l(-1f, 0f, -0.45f, -0.5f); l(-0.45f, -0.5f, 0.45f, -0.5f); l(0.45f, -0.5f, 1f, 0f); l(-1f, 0f, -0.45f, 0.5f); l(-0.45f, 0.5f, 0.45f, 0.5f); l(0.45f, 0.5f, 1f, 0f); c.drawCircle(x, y, r * 0.24f, p) }
            "move" -> { c.drawCircle(x + r * 0.1f, y - r * 0.7f, r * 0.22f, p); l(0f, -0.4f, -0.1f, 0.2f); l(-0.1f, 0.2f, -0.5f, 0.9f); l(-0.1f, 0.2f, 0.4f, 0.45f); l(0.4f, 0.45f, 0.5f, 0.9f); l(-0.05f, -0.3f, -0.55f, 0.05f); l(-0.05f, -0.3f, 0.55f, -0.05f) }
            "person" -> { c.drawCircle(x, y - r * 0.45f, r * 0.4f, p); c.drawArc(x - r * 0.8f, y + r * 0.1f, x + r * 0.8f, y + r * 1.6f, 180f, 180f, false, p) }
            "car" -> { l(-0.9f, 0.3f, 0.9f, 0.3f); l(-0.9f, 0.3f, -0.85f, -0.1f); l(-0.85f, -0.1f, -0.5f, -0.15f); l(-0.5f, -0.15f, -0.25f, -0.6f); l(-0.25f, -0.6f, 0.35f, -0.6f); l(0.35f, -0.6f, 0.6f, -0.15f); l(0.6f, -0.15f, 0.9f, -0.05f); l(0.9f, -0.05f, 0.9f, 0.3f); c.drawCircle(x - r * 0.48f, y + r * 0.45f, r * 0.2f, p); c.drawCircle(x + r * 0.48f, y + r * 0.45f, r * 0.2f, p) }
            "list" -> for (o in floatArrayOf(-0.6f, 0f, 0.6f)) { l(-0.85f, o, 0.35f, o); l(0.7f, o, 0.82f, o) }
            "wallet" -> { c.drawRoundRect(x - r * 0.9f, y - r * 0.6f, x + r * 0.9f, y + r * 0.7f, r * 0.2f, r * 0.2f, p); l(-0.9f, -0.25f, 0.9f, -0.25f); l(0.3f, 0.25f, 0.55f, 0.25f) }
            "restart" -> { c.drawArc(x - r * 0.75f, y - r * 0.75f, x + r * 0.75f, y + r * 0.75f, -60f, 300f, false, p); l(0.38f, -0.65f, 0.85f, -0.75f); l(0.38f, -0.65f, 0.55f, -0.2f) }
        }
    }

    // ---------- الشاشات ----------
    override fun onDraw(c: Canvas) {
        s = min(height / 360f, width / 760f)
        w = width / s; h = height / s
        c.save(); c.scale(s, s)
        hits.clear()
        when (screen) {
            Screen.LOADING -> loading(c)
            Screen.WELCOME -> welcome(c)
            Screen.MENU -> menu(c)
            Screen.MAP -> map(c)
            Screen.OPTIONS -> options(c)
            Screen.HELP -> help(c)
            Screen.PLAY -> hud(c)
            Screen.PAUSE -> pause(c)
            Screen.BUS -> bus(c)
        }
        if (noteUntil > System.currentTimeMillis() && screen != Screen.LOADING) {
            val rows = wrap(note, 14f, 380f)
            rect(c, w / 2 - 205, 92f, w / 2 + 205, 104f + rows.size * 20, INK, 10f)
            rows.forEachIndexed { i, r -> text(c, r, w / 2, 112f + i * 20, 14f) }
        }
        c.restore()
        postInvalidateDelayed(33)
    }

    private fun image(name: String) = images.getOrPut(name) {
        try { context.assets.open(name).use { BitmapFactory.decodeStream(it) } } catch (e: java.io.IOException) { null }
    }

    /** صورة غلاف اللعبة تعبّي الشاشة */
    private fun cover(c: Canvas) {
        rect(c, 0f, 0f, w, h, 0xFF07090B.toInt())
        val b = image("cover.jpg") ?: return
        val k = max(w / b.width, h / b.height)
        val dw = b.width * k
        val dh = b.height * k
        fill(Color.WHITE)
        c.drawBitmap(b, null, RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), p)
    }

    private fun loading(c: Canvas) {
        cover(c)
        rect(c, 0f, h - 112, w, h, 0xB0000000.toInt())
        text(c, "مهمات الشام", w / 2, h - 68, 40f, GOLD, bold = true)
        val err = error
        if (err != null) wrap(err, 13f, w - 60).forEachIndexed { i, r -> text(c, r, w / 2, h - 44 + i * 17, 13f) }
        else {
            text(c, "جاري التحميل  $progress%", w / 2, h - 36, 13f)
            rect(c, w / 2 - 200, h - 24, w / 2 + 200, h - 17, 0x44FFFFFF, 3f)
            rect(c, w / 2 - 200, h - 24, w / 2 - 200 + 4f * progress, h - 17, GOLD, 3f)
        }
    }

    private fun welcome(c: Canvas) {
        cover(c)
        rect(c, 0f, 0f, w, h, 0x66000000)
        rect(c, w / 2 - 250, 34f, w / 2 + 250, 326f, INK, 18f)
        frame(c, w / 2 - 250, 34f, w / 2 + 250, 326f, GOLD, 18f, 1.5f)
        text(c, "أهلا فيك بمهمات الشام", w / 2, 74f, 26f, GOLD, bold = true)
        listOf("مغامرة بمحافظات سوريا، وبكل محافظة 3 مهمات", "بتبلّش بصفر ليرة، والمصاري بتجمعها من المهمات",
            "اللعبة بتشتغل بلا إنترنت وما بتطلب أي صلاحية", "تقدّمك بينحفظ على جهازك فقط",
            "زر اليوتيوب بيفتح القناة خارج اللعبة وبدو إنترنت", "الشخصيات والحركات من Microsoft Rocketbox برخصة MIT")
            .forEachIndexed { i, t -> text(c, t, w / 2, 110f + i * 27, 14f) }
        button(c, "agree", "موافق وابدأ", w / 2 - 100, 276f, w / 2 + 100, 314f, true) { save.accepted = true; go(Screen.MENU) }
    }

    /** عناوين مايلة لقائمة الإيقاف */
    private fun title(c: Canvas, id: String, label: String, right: Float, y: Float, size: Float, tap: () -> Unit) {
        c.save(); c.rotate(-3f, right, y)
        text(c, label, right, y, size, if (down(id)) GOLD else Color.WHITE, Paint.Align.RIGHT, true)
        c.restore()
        hit(id, right - 170, y - size, right + 6, y + 10) { tap() }
    }

    private var wipeAsked = 0L

    private fun newGame() {
        if (System.currentTimeMillis() - wipeAsked > 3500) {
            wipeAsked = System.currentTimeMillis()
            toast("كل تقدمك رح ينمسح. اكبس مرة تانية للتأكيد")
            return
        }
        wipeAsked = 0
        save.reset()
        host.onGl { game.newGame() }
        toast("بلّشت من أول وجديد، ومعك صفر ليرة")
    }

    private fun open(to: Panel) {
        closePanel()
        panel = to
        game.showCar = to == Panel.CAR
        if (to == Panel.HERO) game.preview = save.hero.coerceAtLeast(0)
        if (to == Panel.CAR) wantColor = save.car
    }

    private fun closePanel() {
        panel = Panel.NONE
        game.preview = -1
        game.showCar = false
        game.emote = -1
        if (save.hero >= 0) host.onGl { game.dress() }
    }

    private fun tile(c: Canvas, id: String, icon: String, label: String, l: Float, t: Float, r: Float, b: Float, tap: () -> Unit) {
        rect(c, l, t, r, b, if (down(id)) 0xCC3A434C.toInt() else 0xC0121820.toInt(), 9f)
        rect(c, r - 4, t + 9, r - 1.5f, b - 9, GOLD, 1.5f)
        icon(c, icon, r - 23, (t + b) / 2, 10f, GOLD)
        text(c, label, r - 38, (t + b) / 2 + 5, 12.5f, align = Paint.Align.RIGHT, bold = true)
        hit(id, l, t, r, b) { tap() }
    }

    private fun youtube(c: Canvas, l: Float, t: Float, r: Float, b: Float) {
        rect(c, l, t, r, b, if (down("yt")) 0xFFB5160E.toInt() else 0xFFE1251B.toInt(), 11f)
        val x = l + 30
        val y = (t + b) / 2
        rect(c, x - 18, y - 13, x + 18, y + 13, Color.WHITE, 7f)
        fill(0xFFE1251B.toInt())
        val tri = Path(); tri.moveTo(x - 5, y - 7); tri.lineTo(x + 8, y); tri.lineTo(x - 5, y + 7); tri.close()
        c.drawPath(tri, p)
        text(c, "قناتي على يوتيوب", (x + 18 + r) / 2, y + 6, 16f, bold = true)
        hit("yt", l, t, r, b) { host.open(YOUTUBE) }
    }

    private fun menu(c: Canvas) {
        if (hidden) { round(c, "show", "eye", 34f, 34f, 19f) { hidden = false }; return }
        if (save.hero < 0 && panel != Panel.HERO) open(Panel.HERO)
        // المحفظة والمكان
        rect(c, 12f, 10f, 156f, 44f, 0xC0121820.toInt(), 17f)
        icon(c, "coin", 30f, 27f, 12f)
        text(c, "${save.money} ل.س", 50f, 33f, 16f, align = Paint.Align.LEFT, bold = true)
        hit("money", 12f, 10f, 156f, 44f) { if (save.hero >= 0) open(Panel.WALLET) }
        text(c, "${GOVS[save.current].name}  ${save.done(save.current)}/3", 22f, 62f, 12.5f, GOLD, Paint.Align.LEFT, true)

        val cx = w / 2 - 86 // مكان الشخصية على الشاشة
        if (save.hero >= 0) {
            round(c, "set", "gear", w - 30, 28f, 18f) { back = Screen.MENU; go(Screen.OPTIONS) }
            round(c, "how", "help", w - 74, 28f, 18f) { go(Screen.HELP) }
            round(c, "snd", if (save.voice) "speaker" else "mute", w - 118, 28f, 18f) {
                save.voice = !save.voice; if (!save.voice) host.hush()
                toast(if (save.voice) "صوت الكلام شغال" else "صوت الكلام مطفي")
            }
            round(c, "tod", "sun", w - 162, 28f, 18f) {
                save.time = (save.time + 1) % 3; toast("الوقت: ${listOf("نهار", "مغرب", "ليل")[save.time]}")
            }
            round(c, "about", "info", w - 206, 28f, 18f) { open(Panel.ABOUT) }
            round(c, "emote", "move", 34f, 150f, 20f) {
                val list = intArrayOf(-1, TALK, WALK, RUN, CROUCH)
                game.emote = list[(list.indexOf(game.emote) + 1) % list.size]
                if (panel == Panel.CAR) closePanel()
            }
            text(c, "حركة", 34f, 184f, 11f)
            round(c, "hide", "eye", 34f, 214f, 20f) { closePanel(); hidden = true }
            text(c, "إخفاء", 34f, 248f, 11f)
        }

        if (panel != Panel.CAR) {
            val shown = if (panel == Panel.HERO) game.preview.coerceAtLeast(0) else save.hero.coerceAtLeast(0)
            for ((id, step) in listOf("prev" to -1, "next" to 1)) {
                round(c, id, if (step < 0) "back" else "next", cx - step * 92, 190f, 17f) {
                    val from = if (panel == Panel.HERO) game.preview.coerceAtLeast(0) else save.hero.coerceAtLeast(0)
                    if (panel != Panel.HERO) open(Panel.HERO)
                    game.preview = (from + step + HEROES.size) % HEROES.size
                }
            }
            rect(c, cx - 62, h - 32, cx + 62, h - 7, 0xB0121820.toInt(), 12f)
            text(c, HEROES[shown].name, cx, h - 14, 14f, bold = true)
        }
        text(c, "مهمات الشام", 18f, h - 16, 27f, GOLD, Paint.Align.LEFT, true)

        when (panel) {
            Panel.NONE -> column(c)
            Panel.HERO -> heroes(c)
            Panel.CAR -> cars(c)
            Panel.MISSIONS -> missions(c)
            Panel.WALLET -> { header(c, "المحفظة"); c.save(); c.translate(w - 312, 18f); wallet(c); c.restore() }
            Panel.ABOUT -> about(c)
        }
    }

    private fun column(c: Canvas) {
        val l = w - 248
        val r = w - 12
        val mid = w - 130
        rect(c, l, 54f, r, 104f, if (down("play")) 0xFFFFD873.toInt() else GOLD, 11f)
        text(c, "العب", (l + r) / 2 + 12, 88f, 27f, 0xFF17110A.toInt(), bold = true)
        fill(0xFF17110A.toInt())
        val tri = Path(); tri.moveTo(l + 24, 67f); tri.lineTo(l + 45, 79f); tri.lineTo(l + 24, 91f); tri.close()
        c.drawPath(tri, p)
        hit("play", l, 54f, r, 104f) { go(Screen.PLAY) }
        tile(c, "t0", "person", "الشخصية", mid + 3, 110f, r, 156f) { open(Panel.HERO) }
        tile(c, "t1", "car", "السيارة", l, 110f, mid - 3, 156f) { open(Panel.CAR) }
        tile(c, "t2", "list", "المهمات", mid + 3, 162f, r, 208f) { open(Panel.MISSIONS) }
        tile(c, "t3", "map", "المحافظات", l, 162f, mid - 3, 208f) { back = Screen.MENU; go(Screen.MAP) }
        tile(c, "t4", "wallet", "المحفظة", mid + 3, 214f, r, 260f) { open(Panel.WALLET) }
        tile(c, "t5", "restart", "لعبة جديدة", l, 214f, mid - 3, 260f) { newGame() }
        youtube(c, l, 266f, r, 310f)
        button(c, "quit", "خروج", l, 316f, r, 346f) { host.quit() }
    }

    private fun header(c: Canvas, title: String, closable: Boolean = true) {
        rect(c, w - 312, 52f, w - 12, h - 8, 0xE00C1116.toInt(), 14f)
        text(c, title, w - 162, 78f, 18f, GOLD, bold = true)
        if (closable) round(c, "close", "close", w - 292, 72f, 14f) { closePanel() }
    }

    private fun heroes(c: Canvas) {
        val first = save.hero < 0
        header(c, if (first) "اختار شخصيتك" else "الشخصية", !first)
        val shown = game.preview.coerceAtLeast(0)
        HEROES.forEachIndexed { i, hero ->
            // الشباب بعمود والصبايا بعمود
            val l = if (i < 4) w - 160 else w - 304
            val t = 88f + (i % 4) * 52
            rect(c, l, t, l + 140, t + 48, if (shown == i) 0xFF3B3320.toInt() else 0xFF182028.toInt(), 9f)
            if (shown == i) frame(c, l, t, l + 140, t + 48, GOLD, 9f, 2f)
            image("faces/$i.jpg")?.let { fill(Color.WHITE); c.drawBitmap(it, null, RectF(l + 94, t + 3, l + 136, t + 45), p) }
            text(c, hero.name, l + 88, t + 21, 14f, align = Paint.Align.RIGHT, bold = true)
            val state = when { save.hero == i -> "شخصيتك"; save.ownsHero(i) -> hero.look; else -> "${hero.price} ل.س" }
            text(c, state, l + 88, t + 38, 9.5f, if (save.ownsHero(i)) 0xFFAAB4BD.toInt() else GOLD, Paint.Align.RIGHT)
            hit("h$i", l, t, l + 140, t + 48) { game.preview = i }
        }
        val owned = save.ownsHero(shown)
        val label = if (!owned) "اشتري ${HEROES[shown].name} بـ ${HEROES[shown].price} ل.س" else "اختيار ${HEROES[shown].name}"
        button(c, "take", label, w - 304, 304f, w - 20, 344f, true) {
            if (!save.ownsHero(shown)) {
                if (save.money < HEROES[shown].price) { toast("مصاريك ما بتكفي، خلّص مهمات"); return@button }
                save.money -= HEROES[shown].price
                save.buyHero(shown)
            }
            val first = save.hero < 0
            save.hero = shown
            closePanel()
            if (first) host.onGl { game.load(save.current) } // حتى ما يطلع شبيهك بين الناس
        }
    }

    private fun cars(c: Canvas) {
        header(c, "لون السيارة")
        CAR_COLORS.forEachIndexed { i, color ->
            val l = if (i % 2 == 0) w - 160 else w - 304
            val t = 92f + (i / 2) * 68
            rect(c, l, t, l + 140, t + 60, 0xFF182028.toInt(), 9f)
            if (wantColor == i) frame(c, l, t, l + 140, t + 60, GOLD, 9f, 2f)
            fill(color or (0xFF shl 24)); c.drawCircle(l + 112, t + 30, 18f, p)
            stroke(Color.WHITE, 1f); c.drawCircle(l + 112, t + 30, 18f, p)
            text(c, CAR_NAMES[i], l + 84, t + 27, 13f, align = Paint.Align.RIGHT, bold = true)
            val state = when { save.car == i -> "سيارتك"; save.ownsCar(i) -> "ملكك"; else -> "$CAR_PRICE ل.س" }
            text(c, state, l + 84, t + 45, 10.5f, GOLD, Paint.Align.RIGHT)
            hit("car$i", l, t, l + 140, t + 60) { wantColor = i; host.onGl { game.car.color = CAR_COLORS[i] } }
        }
        val owned = save.ownsCar(wantColor.coerceAtLeast(0))
        button(c, "paint", if (owned) "اعتمد اللون" else "اشتري اللون بـ $CAR_PRICE ل.س", w - 304, 304f, w - 20, 344f, true) {
            val i = wantColor.coerceAtLeast(0)
            if (!save.ownsCar(i)) {
                if (save.money < CAR_PRICE) { toast("مصاريك ما بتكفي، خلّص مهمات"); return@button }
                save.money -= CAR_PRICE
                save.buyCar(i)
            }
            save.car = i
            closePanel()
        }
    }

    private fun missions(c: Canvas) {
        header(c, "مهمات ${GOVS[save.current].name}")
        val done = save.done(save.current)
        GOVS[save.current].missions.forEachIndexed { i, m ->
            val t = 94f + i * 66
            rect(c, w - 304, t, w - 20, t + 58, 0xFF182028.toInt(), 9f)
            val kind = listOf("دوّر على", "جيب", "وصّل إلى")[m.kind]
            text(c, "${i + 1}. $kind ${m.target}", w - 30, t + 24, 13f, align = Paint.Align.RIGHT, bold = true)
            val state = when { i < done -> "منجزة"; i == done -> "المهمة الحالية، عند ${m.giver}"; else -> "مقفلة" }
            text(c, state, w - 30, t + 45, 11f, if (i <= done) GOLD else 0xFF8C969F.toInt(), Paint.Align.RIGHT)
            if (i > done) icon(c, "lock", w - 284, t + 30, 9f, 0xFF8C969F.toInt())
        }
        button(c, "go", "العب هلأ", w - 304, 304f, w - 20, 344f, true) { go(Screen.PLAY) }
    }

    private fun about(c: Canvas) {
        header(c, "عن اللعبة")
        listOf("مهمات الشام، نسخة 2.0", "مغامرات بمحافظات سوريا", "", "الشخصيات والحركات:", "Microsoft Rocketbox، رخصة MIT",
            "© 2020 Microsoft", "", "حدود الخريطة: Natural Earth").forEachIndexed { i, t ->
            text(c, t, w - 162, 108f + i * 22, 13f)
        }
        youtube(c, w - 296, 292f, w - 28, 340f)
    }

    /** أوراق نقدية مرسومة حسب محتوى المحفظة */
    private fun wallet(c: Canvas) {
        text(c, "معك ${save.money} ليرة", 156f, 82f, 12f, 0xFFAAB4BD.toInt(), bold = true)
        var rest = save.money
        val values = intArrayOf(500, 200, 100, 50, 25, 10)
        val colors = intArrayOf(0xFF3F6B8E.toInt(), 0xFF6E7F3E.toInt(), 0xFF9A7B3A.toInt(), 0xFFB0672F.toInt(), 0xFF7E4A66.toInt(), 0xFF3F7F6D.toInt())
        for ((i, v) in values.withIndex()) {
            val count = rest / v
            rest %= v
            val l = 24f + (i % 2) * 138
            val t = 90f + (i / 2) * 68
            val alpha = if (count == 0) 0x45 shl 24 else 0xFF shl 24
            rect(c, l, t, l + 126, t + 58, (colors[i] and 0xFFFFFF) or alpha, 4f)
            frame(c, l + 4, t + 4, l + 122, t + 54, 0x90FFFFFF.toInt(), 2f, 1f)
            stroke(0x66FFFFFF, 1f)
            for (k in 1..4) c.drawCircle(l + 30, t + 29, k * 5f, p)
            for (k in 0..11) line(c, l + 30, t + 29, l + 30 + cos(k * 0.5236f) * 20, t + 29 + sin(k * 0.5236f) * 20)
            text(c, "$v", l + 92, t + 30, 24f, bold = true)
            text(c, "ليرة سورية", l + 92, t + 47, 10f)
            text(c, "× $count", l + 30, t + 33, 13f, bold = true)
        }
        if (rest > 0) text(c, "فراطة: $rest ليرة", 156f, 308f, 12f)
    }

    private fun options(c: Canvas) {
        rect(c, w / 2 - 190, 40f, w / 2 + 190, 320f, INK, 16f)
        text(c, "الخيارات", w / 2, 78f, 24f, GOLD, bold = true)
        val rows = listOf(
            Triple("الجودة", listOf("خفيفة", "عالية", "كاملة")[save.quality]) { save.quality = (save.quality + 1) % 3 },
            Triple("الوقت", listOf("نهار", "مغرب", "ليل")[save.time]) { save.time = (save.time + 1) % 3 },
            Triple("صوت الكلام", if (save.voice) "شغال" else "مطفي") { save.voice = !save.voice })
        rows.forEachIndexed { i, r ->
            val y = 100f + i * 54
            text(c, r.first, w / 2 + 160, y + 25, 16f, align = Paint.Align.RIGHT)
            button(c, "o$i", r.second, w / 2 - 160, y, w / 2 - 20, y + 38) { r.third() }
        }
        button(c, "done", "رجوع", w / 2 - 70, 268f, w / 2 + 70, 306f, true) { go(back) }
    }

    private fun help(c: Canvas) {
        rect(c, w / 2 - 260, 34f, w / 2 + 260, 326f, INK, 16f)
        text(c, "مساعدة", w / 2, 70f, 24f, GOLD, bold = true)
        listOf("عصا الأسهم عالشمال للمشي والسواقة", "اسحب عاليمين لتدوير الكاميرا، وبإصبعين للتكبير",
            "زر الكف: احكي مع الناس وخلّص المهمة", "زر المقود: اركب السيارة، ووقت السواقة في زمور وضو",
            "المثلث الأصفر فوق الراس هو هدفك", "كل 3 مهمات بتفتح محافظة، وبتروحلها بالباص")
            .forEachIndexed { i, t -> text(c, t, w / 2, 106f + i * 29, 15f) }
        button(c, "done", "رجوع", w / 2 - 70, 282f, w / 2 + 70, 316f, true) { go(Screen.MENU) }
    }

    private fun pause(c: Canvas) {
        rect(c, 0f, 0f, w, h, 0xA0000000.toInt())
        text(c, "إيقاف مؤقت", w - 40, 70f, 22f, GOLD, Paint.Align.RIGHT, true)
        title(c, "p0", "متابعة", w - 40, 130f, 36f) { go(Screen.PLAY) }
        title(c, "p1", "الخريطة", w - 40, 180f, 36f) { back = Screen.PAUSE; go(Screen.MAP) }
        title(c, "p2", "الخيارات", w - 40, 230f, 36f) { back = Screen.PAUSE; go(Screen.OPTIONS) }
        title(c, "p3", "القائمة", w - 40, 280f, 36f) { go(Screen.MENU) }
    }

    private fun bus(c: Canvas) {
        rect(c, 0f, 0f, w, 26f, 0xFF000000.toInt()); rect(c, 0f, h - 52, w, h, 0xFF000000.toInt())
        text(c, "الطريق إلى ${GOVS[save.current].name}", w / 2, 50f, 20f, GOLD, bold = true)
        text(c, forHero(game.busText, save.female), w / 2, h - 20, 17f)
        button(c, "skip", "تخطي", 14f, 40f, 90f, 74f) { host.onGl { game.busTime = 99f } }
    }

    private fun hud(c: Canvas) {
        // الخريطة المصغرة وزر الإيقاف
        button(c, "pause", "", 14f, 14f, 56f, 56f) { go(Screen.PAUSE) }
        icon(c, "pause", 35f, 35f, 12f)
        minimap(c, 118f, 66f, 54f)
        round(c, "map", "map", 36f, 90f, 19f) { back = Screen.PLAY; go(Screen.MAP) }
        val views = arrayOf("خلف الظهر", "أول شخص", "وجه الشخصية", "من فوق")
        round(c, "cam", "camera", 36f, 136f, 19f) {
            game.view = (game.view + 1) % 4
            game.camPitch = if (game.view == 1) 0.12f else 0.22f
            toast("المنظور: ${views[game.view]}")
        }
        // المصاري والمهمة
        text(c, "${save.money} ل.س", w - 16, 42f, 30f, align = Paint.Align.RIGHT, bold = true)
        text(c, "${GOVS[save.current].name}  ${save.done(save.current)}/3", w - 16, 62f, 13f, GOLD, Paint.Align.RIGHT, true)
        val goal = game.goal()
        val dist = if (goal != null) "  (${hypot(goal[0] - game.player.x, goal[1] - game.player.z).toInt()} م)" else ""
        wrap(forHero(game.objective(), save.female) + dist, 13f, 260f).forEachIndexed { i, r -> text(c, r, w - 16, 82f + i * 18, 13f, align = Paint.Align.RIGHT) }

        val talking = speaker
        if (talking != null) { dialog(c, talking); return }
        dpad(c, 100f, h - 98)
        val x = w - 62
        val y = h - 70
        round(c, "act", "hand", x, y, 40f) { host.onGl { game.interact() } }
        if (game.driving) {
            round(c, "car", "exit", x - 84, y + 12, 30f) { host.onGl { game.toggleCar() } }
            round(c, "horn", "horn", x - 6, y - 80, 28f) { host.horn() }
            round(c, "light", "light", x - 72, y - 56, 28f, game.lights) { game.lights = !game.lights }
            round(c, "run", "run", x - 150, y + 20, 26f, game.running) { game.running = !game.running }
        } else {
            round(c, "jump", "jump", x - 84, y + 12, 30f) { host.onGl { game.jump() } }
            round(c, "run", "run", x - 6, y - 80, 28f, game.running) { game.running = !game.running }
            round(c, "crouch", "crouch", x - 72, y - 56, 28f, game.crouch) { game.crouch = !game.crouch }
            if (game.carNear()) round(c, "car", "wheel", x - 150, y + 20, 30f, true) { host.onGl { game.toggleCar() } }
        }
    }

    private fun dialog(c: Canvas, name: String) {
        val rows = wrap(line, 16f, 500f)
        val top = h - 92 - rows.size * 23
        rect(c, 0f, top - 30, w, h, 0xB8000000.toInt())
        text(c, name, w / 2, top, 18f, GOLD, bold = true)
        rows.forEachIndexed { i, r -> text(c, r, w / 2, top + 27 + i * 23, 16f) }
        button(c, "ok", "متابعة", w / 2 - 60, h - 48, w / 2 + 60, h - 14, true) {
            speaker = null; host.hush()
            val done = after
            host.onGl { done(); game.paused = false }
        }
    }

    private fun dpad(c: Canvas, x: Float, y: Float) {
        val color = if (padId >= 0) 0x66FFFFFF else 0x3CFFFFFF
        rect(c, x - 23, y - 70, x + 23, y + 70, color, 6f)
        rect(c, x - 70, y - 23, x - 23, y + 23, color, 6f)
        rect(c, x + 23, y - 23, x + 70, y + 23, color, 6f)
        fill(0xCCFFFFFF.toInt())
        for (k in 0..3) {
            c.save(); c.rotate(k * 90f, x, y)
            val t = Path(); t.moveTo(x, y - 62); t.lineTo(x - 9, y - 48); t.lineTo(x + 9, y - 48); t.close()
            c.drawPath(t, p); c.restore()
        }
        fill(if (padId >= 0) GOLD else 0x88FFFFFF.toInt())
        c.drawCircle(x + game.joyX * 34, y + game.joyY * 34, 13f, p)
    }

    private fun minimap(c: Canvas, cx: Float, cy: Float, r: Float) {
        val k = r / 30f
        val px = game.player.x
        val pz = game.player.z
        fill(0xC0202428.toInt()); c.drawCircle(cx, cy, r, p)
        fun inside(x: Float, z: Float, m: Float) = hypot((x - px) * k, (z - pz) * k) < r - m
        fun dot(x: Float, z: Float, color: Int, size: Float, clamp: Boolean = false) {
            var dx = (x - px) * k
            var dy = (z - pz) * k
            val len = hypot(dx, dy)
            if (len > r - 5) { if (!clamp) return; dx *= (r - 5) / len; dy *= (r - 5) / len }
            fill(color); c.drawCircle(cx + dx, cy + dy, size, p)
        }
        fill(0x55FFFFFF)
        for (b in game.world.blocks) {
            val hw = min((b.x1 - b.x0) / 2, 4f); val hd = min((b.z1 - b.z0) / 2, 4f)
            val mx = (b.x0 + b.x1) / 2; val mz = (b.z0 + b.z1) / 2
            if (hw > 1f && inside(mx, mz, hw * k + 2)) c.drawRect(cx + (mx - px - hw) * k, cy + (mz - pz - hd) * k, cx + (mx - px + hw) * k, cy + (mz - pz + hd) * k, p)
        }
        var t = -22f
        while (t <= 22f) {
            for (s in floatArrayOf(-22f, 22f)) { dot(t, s, 0x99C8CCD0.toInt(), 3.5f * k); dot(s, t, 0x99C8CCD0.toInt(), 3.5f * k) }
            t += 2f
        }
        game.people.forEach { dot(it.x, it.z, 0xFFB0B8C0.toInt(), 1.6f) }
        dot(game.car.x, game.car.z, 0xFFE04040.toInt(), 3.5f, true)
        game.goal()?.let { dot(it[0], it[1], GOLD, 4.5f, true) }
        stroke(0xCCFFFFFF.toInt(), 2f); c.drawCircle(cx, cy, r, p)
        c.save(); c.rotate(180f - Math.toDegrees(game.player.yaw.toDouble()).toFloat(), cx, cy)
        fill(Color.WHITE)
        val a = Path(); a.moveTo(cx, cy - 8); a.lineTo(cx + 6, cy + 6); a.lineTo(cx, cy + 3); a.lineTo(cx - 6, cy + 6); a.close()
        c.drawPath(a, p); c.restore()
    }

    // ---------- خريطة سوريا ----------
    private class Town(val gov: Int, val lon: Float, val lat: Float, val name: String)
    private val shapes = Array(GOVS.size) { ArrayList<FloatArray>() }
    private val towns = ArrayList<Town>()

    init {
        context.assets.open("map.txt").bufferedReader().forEachLine { row ->
            val f = row.split("|")
            if (f.size < 3) return@forEachLine
            val g = f[1].toInt()
            val n = f[2].split(" ").map { it.toFloat() }
            if (f[0] == "G") shapes[g].add(n.toFloatArray()) else towns.add(Town(g, n[0], n[1], f[3]))
        }
    }

    /** إسقاط الخريطة: مركز (طول، عرض) على نقطة الشاشة بمقياس k */
    private class View2(val lon: Float, val lat: Float, val cx: Float, val cy: Float, val k: Float) {
        fun x(v: Float) = cx + (v - lon) * k
        fun y(v: Float) = cy - (v - lat) * k * 1.22f
    }

    private fun gov(c: Canvas, g: Int, m: View2, color: Int, edge: Int, width: Float) {
        val paths = shapes[g].map { ring ->
            Path().apply {
                for (i in ring.indices step 2) if (i == 0) moveTo(m.x(ring[0]), m.y(ring[1])) else lineTo(m.x(ring[i]), m.y(ring[i + 1]))
                close()
            }
        }
        // الحدود أولًا ثم التعبئة فوقها، فتختفي الخطوط الداخلية بين أجزاء المحافظة
        stroke(edge, width); paths.forEach { c.drawPath(it, p) }
        fill(color); paths.forEach { c.drawPath(it, p) }
    }

    private fun inGov(g: Int, lon: Float, lat: Float) = shapes[g].any { r ->
        var inside = false
        var j = r.size - 2
        for (i in r.indices step 2) {
            if ((r[i + 1] > lat) != (r[j + 1] > lat) && lon < (r[j] - r[i]) * (lat - r[i + 1]) / (r[j + 1] - r[i + 1]) + r[i]) inside = !inside
            j = i
        }
        inside
    }

    private fun shade(g: Int) = when {
        g > save.unlocked -> if (g % 2 == 0) 0xFF2B353E.toInt() else 0xFF35414B.toInt()
        save.done(g) >= 3 -> 0xFF2F6B4C.toInt()
        else -> 0xFFA87B1C.toInt()
    }

    private fun map(c: Canvas) {
        rect(c, 0f, 0f, w, h, 0xFF0B1218.toInt())
        val sel = if (picked < 0) save.current else picked
        val panel = w - 290
        val whole = View2(39f, 34.75f, panel / 2, h / 2 + 8, min((panel - 20) / 6.9f, (h - 40) / 6.3f))
        val order = GOVS.indices.sortedBy { if (it == 0) 2 else if (it == sel) 1 else 0 }
        order.forEach { gov(c, it, whole, shade(it), if (it == sel) GOLD else 0xFF93A0AA.toInt(), if (it == sel) 5f else 2.2f) }
        GOVS.forEachIndexed { i, g ->
            val x = whole.x(g.lon) + if (i == 1) 16 else 0
            val y = whole.y(g.lat) - if (i == 0) 10 else 0
            if (i > save.unlocked) icon(c, "lock", x, y - 9, 5f, 0xFFC9D0D6.toInt())
            else if (i == save.current) icon(c, "pin", x, y - 11, 8f, 0xFFFF5A4E.toInt())
            text(c, g.name, x, y + 7, 10.5f, if (i == sel) GOLD else Color.WHITE, bold = true)
        }
        // الضغط على أي محافظة يعرض خريطتها
        hit("map", 0f, 0f, panel, h) {}
        mapTap = { tx, ty ->
            val lon = whole.lon + (tx - whole.cx) / whole.k
            val lat = whole.lat - (ty - whole.cy) / (whole.k * 1.22f)
            val near = hypot(tx - whole.x(GOVS[0].lon), ty - whole.y(GOVS[0].lat)) < 12f
            val g = if (near) 0 else GOVS.indices.firstOrNull { it != 0 && inGov(it, lon, lat) }
            if (g != null) picked = g
        }
        details(c, sel, panel)
        button(c, "back", "رجوع", 14f, 14f, 90f, 48f) { go(back) }
        text(c, "الحدود: Natural Earth، ومواقع المدن تقريبية", 14f, h - 10, 10f, 0x99FFFFFF.toInt(), Paint.Align.LEFT)
    }

    /** خريطة المحافظة المختارة مع مدنها ومعلمها */
    private fun details(c: Canvas, g: Int, l: Float) {
        val r = w - 10
        rect(c, l, 8f, r, h - 8, 0xF2141C24.toInt(), 14f)
        val mid = (l + r) / 2
        text(c, "محافظة ${GOVS[g].name}", mid, 34f, 20f, GOLD, bold = true)

        var x0 = 180f; var x1 = -180f; var y0 = 90f; var y1 = -90f
        for (ring in shapes[g]) for (i in ring.indices step 2) {
            x0 = min(x0, ring[i]); x1 = max(x1, ring[i]); y0 = min(y0, ring[i + 1]); y1 = max(y1, ring[i + 1])
        }
        val top = 44f
        val bottom = h - 100
        val zoom = View2((x0 + x1) / 2, (y0 + y1) / 2, mid, (top + bottom) / 2,
            min((r - l - 40) / (x1 - x0), (bottom - top - 24) / ((y1 - y0) * 1.22f)))
        c.save(); c.clipRect(l + 8, top, r - 8, bottom)
        rect(c, l + 8, top, r - 8, bottom, 0xFF0B1218.toInt())
        for (other in GOVS.indices) if (other != g) gov(c, other, zoom, 0xFF1D262E.toInt(), 0xFF46525C.toInt(), 2f)
        gov(c, g, zoom, shade(g), 0xFFFFFFFF.toInt(), 3f)
        val used = ArrayList<FloatArray>()
        for (town in towns) if (town.gov == g) {
            val x = zoom.x(town.lon)
            val y = zoom.y(town.lat)
            fill(Color.WHITE); c.drawCircle(x, y, 2.6f, p)
            p.textSize = 11f
            val tw = p.measureText(town.name) + 4
            // أول مكان فاضي حول النقطة
            for ((dx, dy) in listOf(0f to -6f, 0f to 14f, tw / 2 + 4 to 4f, -tw / 2 - 4 to 4f, 0f to -19f, 0f to 27f)) {
                val box = floatArrayOf(x + dx - tw / 2, y + dy - 10, x + dx + tw / 2, y + dy + 3)
                if (box[0] < l + 8 || box[2] > r - 8 || box[1] < top || box[3] > bottom) continue
                if (used.any { box[0] < it[2] && box[2] > it[0] && box[1] < it[3] && box[3] > it[1] }) continue
                used.add(box)
                text(c, town.name, x + dx, y + dy, 11f, bold = true)
                break
            }
        }
        c.restore()

        text(c, "المعلم: ${GOVS[g].landmark}", mid, h - 80, 13f)
        text(c, "المهمات المنجزة: ${save.done(g)}/3", mid, h - 62, 13f)
        if (g > save.unlocked) {
            icon(c, "lock", mid, h - 40, 8f, 0xFFC9D0D6.toInt())
            text(c, forHero("خلّص مهمات ${GOVS[save.unlocked].name} لتنفتح", save.female), mid, h - 18, 12f, 0xFFC9D0D6.toInt())
        } else if (g == save.current) button(c, "play", "العب هون", mid - 80, h - 48, mid + 80, h - 16, true) { go(Screen.PLAY) }
        else button(c, "travel", "سافر بالباص", mid - 80, h - 48, mid + 80, h - 16, true) {
            go(Screen.BUS); host.onGl { game.startBus(g) }
        }
    }

    // ---------- اللمس ----------
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex
        val id = e.getPointerId(i)
        val x = e.getX(i) / s
        val y = e.getY(i) / s
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val target = hits.lastOrNull { x in it.l..it.r && y in it.t..it.b }
                if (target != null) pressed[id] = target
                else if (screen == Screen.PLAY && speaker == null && x < 200f && y > h - 200 && padId < 0) { padId = id; move(x, y) }
                else if (lookId < 0) { lookId = id; lx = x; ly = y }
                else pinch = 0f
            }
            MotionEvent.ACTION_MOVE -> for (n in 0 until e.pointerCount) {
                val pid = e.getPointerId(n)
                val mx = e.getX(n) / s
                val my = e.getY(n) / s
                if (pid == padId) move(mx, my)
                else if (pid == lookId) {
                    val other = (0 until e.pointerCount).firstOrNull { val o = e.getPointerId(it); o != padId && o != lookId && o !in pressed }
                    if (other != null) {
                        val dist = hypot(mx - e.getX(other) / s, my - e.getY(other) / s)
                        if (pinch > 0f && dist > 0f) game.zoom = (game.zoom * pinch / dist).coerceIn(0.6f, 2.5f)
                        pinch = dist
                    } else {
                        game.camYaw -= (mx - lx) * 0.007f
                        game.camPitch = (game.camPitch + (my - ly) * 0.005f).coerceIn(-0.5f, 1.2f)
                        game.lookIdle = 0f
                    }
                    lx = mx; ly = my
                } else pressed[pid]?.let { if (it.id.startsWith("hue")) it.tap(mx) }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                if (id == padId) { padId = -1; game.joyX = 0f; game.joyY = 0f }
                if (id == lookId) lookId = -1
                pinch = 0f
                pressed.remove(id)?.let { if (x in it.l - 8..it.r + 8 && y in it.t - 8..it.b + 8) { if (it.id == "map") mapTap(x, y) else it.tap(x) } }
            }
            MotionEvent.ACTION_CANCEL -> reset()
        }
        invalidate()
        return true
    }

    private fun move(x: Float, y: Float) {
        game.joyX = ((x - 100f) / 45f).coerceIn(-1f, 1f)
        game.joyY = ((y - (h - 98)) / 45f).coerceIn(-1f, 1f)
    }
}
