package com.sham.missions

import kotlin.math.*
import kotlin.random.Random

class Look(var model: Int = 0) {
    val female get() = isFemaleModel(model)
}

class Person(var x: Float, var z: Float, var yaw: Float, val look: Look, val name: String) {
    /** مكان الخطوة ضمن دورة المشي (من 0 لـ1 وبيتكرر) */
    var phase = 0f
    var walk = 0f
    /** walk بعد التنعيم: 0 واقف، 1 ماشي، 1.3 راكض */
    var gait = 0f
    var talk = false
    val path = ArrayList<FloatArray>()
    var next = 0

    /** يقدّم الخطوة حسب المسافة حتى ما تتزحلق الأقدام */
    fun stepped(distance: Float) {
        val run = ((gait - 1f) / 0.3f).coerceIn(0f, 1f)
        val stride = Humans.stride(look.model, WALK) * (1 - run) + Humans.stride(look.model, RUN) * run
        phase = (phase + distance / stride) % 1f
    }
}

class Car(var x: Float, var z: Float, var yaw: Float, var color: Int) {
    var speed = 0f
    var spin = 0f
}

interface GameUi {
    fun dialog(name: String, text: String, done: () -> Unit)
    fun toast(text: String)
}

enum class Mode { LOBBY, PLAY, BUS }

class Game(val save: Save) {
    lateinit var ui: GameUi
    @Volatile var mode = Mode.LOBBY
    @Volatile var paused = false
    @Volatile var joyX = 0f
    @Volatile var joyY = 0f
    @Volatile var running = false
    @Volatile var view = 0 // 0 خلفي، 1 أول شخص، 2 أمامي، 3 علوي
    var camYaw = PI.toFloat()
    var camPitch = 0.28f
    var zoom = 1f
    var lookIdle = 9f
    var time = 0f

    @Volatile var world = World(save.current)
    val player = Person(0f, 9f, PI.toFloat(), Look(), "")
    @Volatile var people = listOf<Person>()
    @Volatile var traffic = listOf<Car>()
    var car = Car(-6f, 20.2f, PI.toFloat() / 2, 0x8E0F16)
    @Volatile var driving = false

    /** 0 = روح لصاحب المهمة، 1 = الهدف، 2 = ارجع لصاحب المهمة */
    @Volatile var step = 0
    @Volatile var giver: Person? = null
    @Volatile var target: Person? = null

    @Volatile var crouch = false
    @Volatile var lights = false
    /** شخصية عم تنعرض باللوبي قبل الشراء، -1 = شخصيتي */
    @Volatile var preview = -1
    /** حركة اللوبي، -1 = وقفة */
    @Volatile var emote = -1
    @Volatile var showCar = false
    private var talker: Person? = null
    var jumpY = 0f
    private var jumpV = 0f
    val vista by lazy { World(0, true) }
    private val lobbyGuy = Person(0f, 0f, 0f, Look(), "")
    private val lobbyCar = Car(0f, 0f, 0f, 0)

    fun jump() { if (jumpY == 0f && !driving) { jumpV = 4.2f; crouch = false } }

    var busTime = 0f
    private var busLine = -1
    @Volatile var busText = ""
    var onArrive: () -> Unit = {}

    init { dress(); load(save.current) }

    /** يلبّس اللاعب شخصيته ولون سيارته */
    fun dress() {
        player.look.model = save.hero.coerceAtLeast(0)
        car.color = CAR_COLORS[save.car]
    }

    /** نفس الاسم بياخد نفس الشكل دايمًا */
    private fun modelFor(name: String): Int {
        val pool = when {
            name.startsWith("الشيخ") || name.startsWith("الحاج") -> intArrayOf(9)
            name.startsWith("العم") -> intArrayOf(8)
            name.startsWith("أم ") || name.startsWith("خالة") || name.startsWith("الخالة") -> intArrayOf(4, 12)
            isFemale(name) -> intArrayOf(13, 7, 6, 5)
            else -> intArrayOf(10, 11, 3, 1, 2, 0)
        }
        val free = pool.filter { it != save.hero }.ifEmpty { pool.toList() }
        return free[name.sumOf { it.code } % free.size]
    }

    fun newGame() { dress(); load(0) }

    fun load(g: Int) {
        save.current = g
        world = World(g)
        val r = Random(g + 5)
        val men = intArrayOf(0, 1, 2, 3, 8, 9, 10, 11).filter { it != save.hero }.shuffled(r)
        val women = intArrayOf(4, 5, 6, 7, 12, 13).filter { it != save.hero }.shuffled(r)
        people = (0 until 14).map { i ->
            val s = 5.5f + (i % 3) * 2f
            val pts = listOf(floatArrayOf(-s, -s), floatArrayOf(s, -s), floatArrayOf(s, s), floatArrayOf(-s, s))
            val start = pts[i % 4]
            val nx = pts[(i + 1) % 4]
            val f = r.nextFloat()
            Person(start[0] + (nx[0] - start[0]) * f, start[1] + (nx[1] - start[1]) * f, 0f,
                Look(if (i % 3 == 1) women[i / 3 % women.size] else men[(i - (i + 2) / 3) % men.size]),
                if (i % 3 == 1) "صبية من ${GOVS[g].name}" else "زلمة من ${GOVS[g].name}").apply { path.addAll(pts); next = (i + 1) % 4 }
        }
        traffic = listOf(Car(0f, -23.5f, 0f, 0xC99A1E), Car(10f, 23.5f, 0f, 0xD8DADD), Car(-23.5f, 0f, 0f, 0x16253F))
        car = Car(-6f, 20.2f, PI.toFloat() / 2, CAR_COLORS[save.car])
        driving = false
        player.x = 0f; player.z = 9f; player.yaw = PI.toFloat(); camYaw = PI.toFloat()
        setupMission()
    }

    fun mission(): Mission? = GOVS[save.current].missions.getOrNull(save.done(save.current))

    private fun setupMission() {
        step = 0
        target = null
        val m = mission()
        if (m == null) { giver = null; return }
        val spot = arrayOf(floatArrayOf(-7f, 8f), floatArrayOf(10f, 11f), floatArrayOf(7f, -12f))[m.kind]
        giver = Person(spot[0], spot[1], 0f, Look(modelFor(m.giver)), m.giver)
    }

    private fun targetSpot(kind: Int) = when (kind) {
        0 -> floatArrayOf(13f, 2f)
        1 -> floatArrayOf(-13f, -12f)
        else -> floatArrayOf(22f, -15f)
    }

    /** إحداثيات الهدف الحالي للأسهم والخريطة */
    fun goal(): FloatArray? {
        val m = mission() ?: return null
        val g = giver ?: return null
        return if (step == 1) targetSpot(m.kind) else floatArrayOf(g.x, g.z)
    }

    fun objective(): String {
        val m = mission() ?: return "خلصت مهمات ${GOVS[save.current].name}. افتح الخريطة واركب الباص"
        return when {
            step == 0 -> "روح احكي مع ${m.giver}"
            step == 2 -> "ارجع لعند ${m.giver}"
            m.kind == 0 -> "دوّر على ${m.target}"
            m.kind == 1 -> "جيب: ${m.target}"
            else -> "سوق السيارة الحمرا إلى: ${m.target}"
        }
    }

    private fun near(x: Float, z: Float, d: Float) = hypot(player.x - x, player.z - z) < d

    fun carNear() = !driving && near(car.x, car.z, 3.8f)

    fun toggleCar() {
        if (driving) {
            if (abs(car.speed) > 3f) { ui.toast("خفّف السرعة أول"); return }
            for (side in intArrayOf(1, -1)) {
                val x = car.x + cos(car.yaw) * 2f * side
                val z = car.z - sin(car.yaw) * 2f * side
                if (free(x, z, 0.35f)) { player.x = x; player.z = z; driving = false; car.speed = 0f; return }
            }
            ui.toast("ما في مجال تنزل هون")
        } else if (carNear()) { driving = true; crouch = false; jumpY = 0f; jumpV = 0f }
    }

    /** وقفة اللوبي وسط الساحة */
    fun rest() {
        driving = false; car.speed = 0f; crouch = false; jumpY = 0f
        player.x = 0f; player.z = 9f; player.yaw = PI.toFloat(); camYaw = PI.toFloat(); camPitch = 0.28f
    }

    fun interact() {
        if (paused) return
        val m = mission()
        val g = giver
        if (m != null && g != null) {
            if (step != 1 && near(g.x, g.z, 3f) && !driving) {
                chat(g)
                if (step == 0) ui.dialog(g.name, m.ask) {
                    step = 1
                    if (m.kind == 0) {
                        val p = targetSpot(0)
                        target = Person(p[0], p[1], -PI.toFloat() / 2, Look(modelFor(m.target)), m.target)
                    }
                } else finish(g.name)
                return
            }
            val p = targetSpot(m.kind)
            if (step == 1 && near(p[0], p[1], if (m.kind == 2) 5f else 3f)) {
                when (m.kind) {
                    0 -> { target?.let { chat(it) }; ui.dialog(m.target, "أهلين! وصلني الخبر. ارجع قول لـ${m.giver} إني ناطرهم.") { step = 2 } }
                    1 -> { step = 2; ui.toast("أخدت: ${m.target}") }
                    else -> if (driving) ui.dialog(m.target, "يسلمو إيديك، وصلت الأمانة.") { step = 2 }
                            else ui.toast("لازم توصل بالسيارة")
                }
                return
            }
        }
        val p = people.minByOrNull { hypot(player.x - it.x, player.z - it.z) }
        if (p != null && near(p.x, p.z, 3f)) { chat(p); ui.dialog(p.name, CHAT.random()) {} } else ui.toast("ما في حدا قريب")
    }

    private fun chat(p: Person) {
        talker = p
        p.talk = true
        p.walk = 0f
        p.yaw = atan2(player.x - p.x, player.z - p.z)
        player.yaw = atan2(p.x - player.x, p.z - player.z)
    }

    private fun finish(name: String) {
        val g = save.current
        val n = save.done(g)
        val reward = 100 + g * 25 + n * 50
        val last = n == 2
        val text = if (last) "عفاك! هي قطعة الخريطة رقم ${g + 1}، ومعها $reward ليرة." else "عفاك يا بطل! خود $reward ليرة."
        ui.dialog(name, text) {
            save.money += reward
            save.setDone(g, n + 1)
            if (last && g < GOVS.lastIndex && save.unlocked == g) {
                save.unlocked = g + 1
                ui.toast("انفتحت محافظة ${GOVS[g + 1].name}! افتح الخريطة")
            } else if (last && g == GOVS.lastIndex) ui.toast("خلصت القصة! جمعت خريطة جدّك كاملة")
            setupMission()
        }
    }

    fun startBus(dest: Int) {
        load(dest)
        busTime = 0f; busLine = -1; busText = ""; camYaw = 0f; camPitch = 0.15f; view = 0
        mode = Mode.BUS
    }

    private fun free(x: Float, z: Float, pad: Float) = abs(x) < 45f && abs(z) < 45f && world.blocks.none { it.hit(x, z, pad) }

    private fun turn(from: Float, to: Float, k: Float): Float {
        var d = to - from
        while (d > PI) d -= 2 * PI.toFloat()
        while (d < -PI) d += 2 * PI.toFloat()
        return from + d * k.coerceAtMost(1f)
    }

    fun update(dt: Float) {
        time += dt
        lookIdle += dt
        if (!paused) talker?.let { it.talk = false; talker = null }
        // انتقال ناعم بين الوقوف والمشي والركض
        fun ease(p: Person) { p.gait += (p.walk - p.gait) * (dt * 8f).coerceAtMost(1f) }
        ease(player); people.forEach(::ease)
        if (mode == Mode.BUS) {
            busTime += dt
            val lines = listOf("السائق: يلا يا جماعة، عالبركة!", "الراكب: أول مرة بتروح على ${GOVS[save.current].name}؟",
                "الختيارة: خود سندويشة زعتر يا ابني.", "السائق: قرّبنا، جهّزوا حالكم.")
            val i = (busTime / 5).toInt()
            if (i != busLine && i < lines.size) { busLine = i; busText = lines[i] }
            if (busTime > 21f) { mode = Mode.PLAY; camYaw = PI.toFloat(); camPitch = 0.28f; onArrive() }
            return
        }
        if (mode != Mode.PLAY || paused) { player.walk = 0f; return }
        if (driving) drive(dt) else walk(dt)
        if (jumpY > 0f || jumpV > 0f) {
            jumpY = max(0f, jumpY + jumpV * dt)
            jumpV = if (jumpY == 0f) 0f else jumpV - 12f * dt
        }
        for (p in people) {
            val t = p.path[p.next]
            val dx = t[0] - p.x
            val dz = t[1] - p.z
            val d = hypot(dx, dz)
            if (d < 0.3f) { p.next = (p.next + 1) % p.path.size; continue }
            if (near(p.x, p.z, 1.1f)) { p.walk = 0f; continue }
            p.yaw = turn(p.yaw, atan2(dx, dz), dt * 6)
            p.x += dx / d * 1.1f * dt; p.z += dz / d * 1.1f * dt
            p.walk = 1f; p.stepped(1.1f * dt)
        }
        for (c in traffic) traffic(c, dt)
    }

    private fun traffic(c: Car, dt: Float) {
        // حلقة سير على الشارع المربع
        val l = 23.2f
        val onTop = c.z <= -l + 0.6f && c.x < l - 0.3f
        val onRight = c.x >= l - 0.6f && c.z < l - 0.3f
        val onBottom = c.z >= l - 0.6f && c.x > -l + 0.3f
        val tx: Float
        val tz: Float
        when {
            onTop -> { tx = l; tz = -l }
            onRight -> { tx = l; tz = l }
            onBottom -> { tx = -l; tz = l }
            else -> { tx = -l; tz = -l }
        }
        val dx = tx - c.x
        val dz = tz - c.z
        val d = hypot(dx, dz).coerceAtLeast(0.01f)
        val blocked = hypot(player.x - (c.x + dx / d * 3), player.z - (c.z + dz / d * 3)) < 2.5f
        c.speed = if (blocked) 0f else 6f
        val s = min(c.speed * dt, d)
        c.x += dx / d * s; c.z += dz / d * s
        c.yaw = turn(c.yaw, atan2(dx, dz), dt * 8)
        c.spin += s * 140f
    }

    private fun walk(dt: Float) {
        val mag = hypot(joyX, joyY).coerceAtMost(1f)
        if (mag < 0.1f) { player.walk = 0f; return }
        val viewYaw = if (view == 2) camYaw + PI.toFloat() else camYaw
        val dx = sin(viewYaw) * -joyY - cos(viewYaw) * joyX
        val dz = cos(viewYaw) * -joyY + sin(viewYaw) * joyX
        val speed = if (crouch) 1f else if (running) 4.6f else 1.7f
        val heading = atan2(dx, dz)
        player.yaw = turn(player.yaw, heading, dt * 10)
        val nx = player.x + sin(heading) * speed * mag * dt
        val nz = player.z + cos(heading) * speed * mag * dt
        val ox = player.x
        val oz = player.z
        if (free(nx, player.z, 0.3f)) player.x = nx
        if (free(player.x, nz, 0.3f)) player.z = nz
        player.walk = if (running && !crouch) 1.3f else mag
        player.stepped(hypot(player.x - ox, player.z - oz))
    }

    private fun drive(dt: Float) {
        car.speed += -joyY * 9f * dt
        car.speed *= 1f - dt * if (abs(joyY) < 0.1f) 1.4f else 0.25f
        car.speed = car.speed.coerceIn(-5f, if (running) 18f else 11f)
        car.yaw -= joyX * dt * 1.9f * (car.speed / 7f).coerceIn(-1f, 1f)
        val nx = car.x + sin(car.yaw) * car.speed * dt
        val nz = car.z + cos(car.yaw) * car.speed * dt
        val hitCar = traffic.any { hypot(it.x - nx, it.z - nz) < 2.6f && hypot(it.x - nx, it.z - nz) < hypot(it.x - car.x, it.z - car.z) }
        if (free(nx, nz, 1.35f) && !hitCar) { car.x = nx; car.z = nz } else car.speed *= -0.25f
        car.spin += car.speed * dt * 140f
        player.x = car.x; player.z = car.z; player.yaw = car.yaw
        if (lookIdle > 1.5f && view != 2) camYaw = turn(camYaw, car.yaw, dt * 3)
    }

    /** يعيد: موقع العين ثم النقطة المنظور إليها */
    fun camera(): FloatArray {
        if (mode == Mode.LOBBY) {
            player.yaw = PI.toFloat() + (camYaw - PI.toFloat()) + sin(time * 0.3f) * 0.12f
            // الشخصية على شمال الشاشة، والأزرار على اليمين
            return if (showCar) floatArrayOf(-2.1f, 2.2f, -9f, -2.1f, 0.4f, -1.8f)
                   else floatArrayOf(-0.62f, 1.4f, -3.5f, -0.62f, 0.94f, 0f)
        }
        if (mode == Mode.BUS) {
            val d = 2.6f
            return floatArrayOf(0.25f, 2.25f, -d, 0.25f + sin(camYaw) * 3, 1.5f - camPitch, -d + cos(camYaw) * 3)
        }
        // وقت الحكي: لقطة من فوق الكتف على وجه المتحدث
        talker?.takeIf { !driving }?.let { t ->
            val d = hypot(t.x - player.x, t.z - player.z).coerceAtLeast(0.1f)
            val fx = (t.x - player.x) / d
            val fz = (t.z - player.z) / d
            return floatArrayOf(player.x - fx * 1.1f - fz * 0.8f, 1.78f, player.z - fz * 1.1f + fx * 0.8f,
                t.x - fx * 0.2f, 1.3f, t.z - fz * 0.2f)
        }
        val h = if (driving) 1.3f else 1.5f
        if (view == 1) {
            val ey = if (driving) 1.55f else Humans.avatars[player.look.model].eyeY + sin(player.phase * 4 * PI.toFloat()) * 0.022f * player.gait
            val x = player.x + sin(camYaw) * 0.12f
            val z = player.z + cos(camYaw) * 0.12f
            val c = cos(camPitch)
            return floatArrayOf(x, ey, z, x + sin(camYaw) * c, ey - sin(camPitch), z + cos(camYaw) * c)
        }
        val pitch = if (view == 3) 1.25f else camPitch.coerceAtLeast(-0.05f)
        val dist = zoom * when { view == 2 -> 2.3f; view == 3 -> 18f; driving -> 7.5f; else -> 4.2f }
        val dir = if (view == 2) 1f else -1f
        var k = 0.15f
        // لا تخترق الكاميرا الجدران
        while (k < 1f && view != 3) {
            val x = player.x + sin(camYaw) * dir * dist * (k + 0.1f)
            val z = player.z + cos(camYaw) * dir * dist * (k + 0.1f)
            if (world.blocks.any { it.x1 - it.x0 > 1.5f && it.hit(x, z, 0.2f) }) break
            k += 0.1f
        }
        val d = dist * k.coerceAtMost(1f) * cos(pitch)
        return floatArrayOf(player.x + sin(camYaw) * dir * d, h + sin(pitch) * dist * k.coerceAtMost(1f) + 0.15f,
            player.z + cos(camYaw) * dir * d, player.x, h, player.z)
    }

    fun draw(pen: Pen) {
        if (mode == Mode.BUS) { bus(pen); return }
        if (mode == Mode.LOBBY) {
            if (showCar) Models.car(pen, lobbyCar.also { it.z = -1.8f; it.color = car.color; it.yaw = camYaw - PI.toFloat() + 2.35f }, false, save.time > 0)
            else {
                lobbyGuy.yaw = player.yaw
                lobbyGuy.look.model = if (preview >= 0) preview else player.look.model
                Models.human(pen, lobbyGuy, time, emote = emote)
            }
            return
        }
        fun show(p: Person) {
            val d = hypot(p.x - player.x, p.z - player.z)
            if (d < 40f) Models.human(pen, p, time)
        }
        for (p in people) show(p)
        giver?.let { show(it); if (step != 1) marker(pen, it.x, it.z, 2.3f) }
        target?.let { show(it) }
        mission()?.let {
            if (step == 1) {
                val s = targetSpot(it.kind)
                if (it.kind == 1) pen.origin(s[0], 0f, s[1], time * 60).box(0f, 0.3f, 0f, 0.42f, 0.42f, 0.42f, 0xC9962E, METAL)
                marker(pen, s[0], s[1], if (it.kind == 0) 2.3f else 1.5f)
            }
        }
        for (c in traffic) Models.car(pen, c, false, save.time > 0)
        Models.car(pen, car, driving && view == 1, lights)
        if (driving) return
        if (view == 1) hands(pen)
        else Models.human(pen, player, time, y = jumpY, crouch = crouch || jumpY > 0.25f)
    }

    private fun marker(pen: Pen, x: Float, z: Float, y: Float) {
        pen.origin(x, y + sin(time * 3) * 0.1f, z, time * 90).part(CONE, 0f, 0f, 0f, 0.26f, -0.4f, 0.26f, 0xFFC400, GLOW)
    }

    private fun hands(pen: Pen) =
        Models.arms(pen, player, time, camYaw, camPitch, sin(player.phase * 2 * PI.toFloat()) * 0.02f * player.gait)

    private fun bus(pen: Pen) {
        val shake = sin(time * 17) * 0.005f
        pen.origin(0f, shake, 0f).at(0f, 0f, 0f) {
            pen.box(0f, 0.55f, 0f, 3.2f, 0.1f, 11f, 0x2C2C2E, ASPHALT)
            pen.box(0f, 3.25f, 0f, 3.2f, 0.1f, 11f, 0xCFC8B8, CLOTH)
            for (s in intArrayOf(-1, 1)) {
                pen.box(s * 1.6f, 1.1f, 0f, 0.08f, 1.1f, 11f, 0x274B5C, METAL)
                for (i in -3..3) pen.box(s * 1.6f, 2.4f, i * 1.7f, 0.1f, 1.6f, 0.12f, 0x1C2226, METAL)
                pen.box(s * 1.57f, 1.68f, 0f, 0.1f, 0.06f, 11f, 0x9AA0A6, METAL)
                pen.box(s * 0.7f, 3.18f, 0f, 0.1f, 0.03f, 10f, 0xFFE3AE, GLOW)
                pen.part(TUBE, s * 0.28f, 2.75f, 0f, 0.035f, 10f, 0.035f, 0xC9CED4, METAL, rx = 90f)
            }
            pen.box(0f, 1.25f, 5.45f, 3.2f, 1.3f, 0.1f, 0x274B5C, METAL)
        }
        for (row in -1..3) for (x in floatArrayOf(-1.1f, -0.55f, 0.55f, 1.1f)) {
            val z = row * 1.2f - 0.5f
            pen.origin(x, shake, z).box(0f, 1.08f, -0.27f, 0.48f, 0.74f, 0.11f, 0x5B2333, CLOTH)
            pen.part(TUBE, 0f, 1.45f, -0.27f, 0.11f, 0.48f, 0.11f, 0x6E2C3E, CLOTH, rz = 90f)
            pen.box(0f, 0.93f, 0.02f, 0.5f, 0.14f, 0.52f, 0x5B2333, CLOTH)
            pen.box(0f, 0.72f, 0f, 0.4f, 0.3f, 0.3f, 0x222222, METAL)
        }
        Models.human(pen, Person(0.55f, -0.55f, 0f, player.look, ""), time, true, 0.52f + shake)
        people.take(8).forEachIndexed { i, p ->
            val q = Person(if (i % 2 == 0) -1.1f else -0.55f, (i / 2) * 1.2f - 0.55f, 0f, p.look, "")
            Models.human(pen, q, time, true, 0.52f + shake)
        }
        Models.human(pen, Person(0.8f, 4.3f, 0f, Look(if (save.hero == 10) 11 else 10), ""), time, true, 0.52f + shake)
        // المناظر المتحركة بالخارج
        pen.origin(0f, 0f, 0f).box(0f, -0.3f, 0f, 300f, 0.2f, 300f, 0x9C8660, SOIL)
        pen.box(0f, -0.18f, 0f, 8f, 0.05f, 300f, 0x2E2E31, ASPHALT)
        for (i in 0 until 30) {
            val z = ((i * 6f - busTime * 14f) % 180f + 180f) % 180f - 60f
            val side = if (i % 2 == 0) -1f else 1f
            val x = side * (7f + i % 5)
            pen.part(TRUNK, x, -0.2f, z, 1f, 2.4f, 1f, 0x4C3624, CLOTH)
            pen.part(LEAVES, x, 2.8f, z, 2.6f, 2.6f, 2.6f, 0x4B6B2E, LEAF)
            pen.part(GRASS, side * 5f, -0.2f, z, 2f, 0.5f, 2f, 0x77723F, LEAF)
        }
        for (side in intArrayOf(-1, 1)) pen.part(TERRAIN, side * 85f, -1f, 80f, 55f, 26f, 110f, 0x8B7458, ROCK)
    }
}
