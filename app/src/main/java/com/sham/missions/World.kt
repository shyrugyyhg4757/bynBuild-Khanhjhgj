package com.sham.missions

import kotlin.math.*
import kotlin.random.Random

class Obj(val mesh: Int, val m: FloatArray, val color: Int, val mat: Int, val r: Float)
class Block(val x0: Float, val z0: Float, val x1: Float, val z1: Float) {
    fun hit(x: Float, z: Float, pad: Float) = x > x0 - pad && x < x1 + pad && z > z0 - pad && z < z1 + pad
}

/** يبني مدينة المحافظة إجرائيًا، أو إطلالة اللوبي من الجبل */
class World(val gov: Int, vista: Boolean = false) {
    val objs = ArrayList<Obj>()
    val blocks = ArrayList<Block>()
    private val rnd = Random(gov * 977 + 13)
    private val pen = Pen(object : Sink {
        override fun draw(mesh: Int, m: FloatArray, color: Int, mat: Int) {
            val sx = sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2])
            val sy = sqrt(m[4] * m[4] + m[5] * m[5] + m[6] * m[6])
            val sz = sqrt(m[8] * m[8] + m[9] * m[9] + m[10] * m[10])
            objs.add(Obj(mesh, m.copyOf(), color, mat, maxOf(sx, sy, sz)))
        }
    })

    private fun solid(x: Float, z: Float, w: Float, d: Float) = blocks.add(Block(x - w / 2, z - d / 2, x + w / 2, z + d / 2))
    private fun box(x: Float, y: Float, z: Float, w: Float, h: Float, d: Float, c: Int, mat: Int = PLAIN) =
        pen.box(x, y, z, w, h, d, c, mat)
    private fun hill(x: Float, y: Float, z: Float, w: Float, h: Float, d: Float, c: Int) =
        pen.part(TERRAIN, x, y, z, w, h, d, c, ROCK)

    private val green = when (gov) { 12 -> 0xA08A3E; 9, 2 -> 0x5F7038; 4 -> 0x4F4A38; else -> 0x77723F }

    init {
        pen.origin(0f, 0f, 0f)
        if (vista) vista() else city()
    }

    private fun vista() {
        hill(0f, -9.2f, -1f, 17f, 9.3f, 8f, 0x8A7658)
        box(0f, -0.09f, -3.4f, 14f, 0.16f, 8.2f, 0x8F7C60, SOIL)
        for (i in 0..220) {
            val x = rnd.nextFloat() * 14 - 7; val z = rnd.nextFloat() * 6.5f - 5.9f
            if (abs(x) > 0.5f || abs(z) > 0.5f) pen.part(GRASS, x, -0.02f, z, 0.45f, 0.22f + rnd.nextFloat() * 0.18f, 0.45f, 0x8C8A45, LEAF)
        }
        box(0f, -46f, 150f, 900f, 1f, 600f, 0x8A8250, SOIL)
        for (i in -14..14) for (j in 0..20) {
            if (rnd.nextInt(5) == 0) continue
            val x = i * 6f + rnd.nextFloat() * 3
            val z = 55f + j * 7f + rnd.nextFloat() * 3
            val h = 3f + rnd.nextFloat() * rnd.nextFloat() * 9f
            box(x, -45.5f + h / 2, z, 3.5f + rnd.nextFloat() * 1.5f, h, 4f, intArrayOf(0xD8C6A4, 0xBBA98C, 0xE4DACA)[rnd.nextInt(3)], HOUSE)
        }
        for (i in 0..2) { // مئذنة وقبة في قلب المدينة
            val x = -22f + i * 22
            pen.part(TUBE, x, -35f, 80f + i * 12, 1.6f, 21f, 1.6f, 0xE8DCC0, ABLAQ)
            pen.part(CONE, x, -23f, 80f + i * 12, 2.4f, 4f, 2.4f, 0x3F6F63, METAL)
        }
        pen.part(BALL, -10f, -41f, 92f, 11f, 9f, 11f, 0x7E979B, METAL)
        hill(-190f, -47f, 260f, 170f, 66f, 90f, 0x8B7458)
        hill(20f, -47f, 330f, 200f, 52f, 80f, 0x927C62)
        hill(200f, -47f, 250f, 160f, 75f, 90f, 0x84705A)
    }

    private fun city() {
        val ground = when (gov) { 12 -> 0xB89A48; 9, 2 -> 0x75794A; 4 -> 0x665A4C; else -> 0x9C8660 }
        box(0f, -0.55f, 0f, 300f, 1f, 300f, ground, SOIL)
        box(0f, -0.02f, 0f, 37f, 0.08f, 37f, 0xA8977A, TILES)
        for (s in intArrayOf(-1, 1)) {
            box(0f, 0f, 22f * s, 51f, 0.06f, 7f, 0x2E2E31, ASPHALT)
            box(22f * s, 0f, 0f, 7f, 0.07f, 37f, 0x2E2E31, ASPHALT)
            for (e in intArrayOf(-1, 1)) { // أرصفة وأطاريف
                box(0f, 0.06f, 22f * s + 3.65f * e, 51f + e * s * 7f, 0.14f, 0.3f, 0xB9B3A6, TILES)
                box(22f * s + 3.65f * e, 0.06f, 0f, 0.3f, 0.14f, 37f + e * s * 7f, 0xB9B3A6, TILES)
            }
            var t = -20f
            while (t <= 20f) {
                box(t, 0.04f, 22f * s, 2.4f, 0.02f, 0.16f, 0xD9B23C)
                box(22f * s, 0.045f, t, 0.16f, 0.02f, 2.4f, 0xD9B23C)
                t += 5f
            }
        }
        fountain()
        houses()
        for (i in 0 until 16) {
            val a = i * PI.toFloat() / 8 + 0.2f
            tree(cos(a) * 16f, sin(a) * 16f, i % 4 == 0)
        }
        for (x in intArrayOf(-18, -6, 6, 18)) for (z in intArrayOf(-18, 18)) lamp(x.toFloat(), z.toFloat())
        stall(-12f, -6f, 0x8E2A2A); stall(12f, -6f, 0x2D5F45); stall(-12f, 6f, 0xB98A2C)
        grassField()
        landmark()
    }

    private fun tuft(x: Float, z: Float, h: Float) =
        pen.part(GRASS, x, -0.06f, z, 1f, h, 1f, green, LEAF, ry = rnd.nextFloat() * 360)

    private fun grassField() {
        var n = 0
        while (n < 650) {
            val x = rnd.nextFloat() * 90 - 45; val z = rnd.nextFloat() * 90 - 45
            if (maxOf(abs(x), abs(z)) < 26.2f || (gov in 7..8 && z > 28)) continue
            tuft(x, z, 0.25f + rnd.nextFloat() * 0.35f); n++
        }
    }

    private fun fountain() {
        for (s in intArrayOf(-1, 1)) {
            box(0f, 0.3f, 3.2f * s, 6.8f, 0.6f, 0.4f, 0xD6C9AC, ABLAQ)
            box(3.2f * s, 0.3f, 0f, 0.4f, 0.6f, 6f, 0xD6C9AC, ABLAQ)
            box(0f, 0.63f, 3.2f * s, 7f, 0.08f, 0.55f, 0xE4DAC4)
            box(3.2f * s, 0.63f, 0f, 0.55f, 0.08f, 6.4f, 0xE4DAC4)
        }
        box(0f, 0.3f, 0f, 6f, 0.1f, 6f, 0x1D6F86, POOL)
        pen.part(TUBE, 0f, 0.8f, 0f, 0.45f, 1.3f, 0.45f, 0xDCCFB2, TILES)
        pen.part(BALL, 0f, 1.45f, 0f, 1.7f, 0.35f, 1.7f, 0xDCCFB2)
        pen.part(CONE, 0f, 1.85f, 0f, 0.2f, 0.6f, 0.2f, 0xE9C46A, METAL)
        solid(0f, 0f, 6.8f, 6.8f)
    }

    private fun houses() {
        val colors = if (gov == 4) intArrayOf(0x35332F, 0x45413C) else intArrayOf(0xD6BE94, 0xC49A74, 0xE2D6BC, 0xB89A80, 0xC9C2B2, 0xD3A988)
        var t = -33f
        while (t <= 33f) {
            for (side in 0..3) {
                if (side == 0 && abs(t) < 20f) continue // مكان المعلم شمالًا
                if (side == 1 && gov in 7..8) continue // البحر جنوبًا
                val w = 5.4f + rnd.nextFloat() * 0.9f
                val h = 5f + rnd.nextInt(4) * 1.9f
                val x = if (side < 2) t else if (side == 2) -31f else 31f
                val z = if (side == 0) -31f else if (side == 1) 31f else t
                if (side >= 2 && abs(t) > 27f) continue
                house(x, z, w, h, colors[rnd.nextInt(colors.size)], side)
            }
            t += 7f
        }
    }

    private fun house(x: Float, z: Float, w: Float, h: Float, c: Int, side: Int) {
        box(x, h / 2, z, w, h, w, c, HOUSE)
        // كورنيش وسور سطح وخزانات
        box(x, h + 0.08f, z, w + 0.34f, 0.16f, w + 0.34f, 0xD6CAB0, TILES)
        for (s in intArrayOf(-1, 1)) {
            box(x, h + 0.42f, z + s * (w / 2 - 0.07f), w, 0.55f, 0.14f, c, SOIL)
            box(x + s * (w / 2 - 0.07f), h + 0.42f, z, 0.14f, 0.55f, w - 0.28f, c, SOIL)
        }
        box(x, 3.1f, z, w + 0.2f, 0.16f, w + 0.2f, 0xCBBB9A, TILES)
        for (i in 0..rnd.nextInt(2)) {
            val tx = x - 1.4f + i * 1.3f
            box(tx, h + 0.5f, z - 1f, 0.8f, 0.7f, 0.8f, 0x44474A, METAL)
            pen.part(TUBE, tx, h + 1.4f, z - 1f, 0.95f, 1.1f, 0.95f, if (rnd.nextBoolean()) 0x9E2F25 else 0xE2E0DA, METAL)
        }
        pen.part(BALL, x + 1.5f, h + 0.95f, z + 0.9f, 0.9f, 0.9f, 0.15f, 0xD0D0D0, METAL, rx = -30f)
        // الواجهة المطلة على الشارع
        val yaw = when (side) { 0 -> 0f; 1 -> 180f; 2 -> 90f; else -> -90f }
        val wood = intArrayOf(0x4A2C17, 0x1F4A38, 0x23405C, 0x5C241C)[rnd.nextInt(4)]
        val shop = rnd.nextInt(5) < 3
        pen.at(x, 0f, z, ry = yaw) {
            val f = w / 2
            // باب بقوس حجري
            pen.box(0f, 1.15f, f + 0.03f, 1.15f, 2.3f, 0.08f, wood, CLOTH)
            pen.part(TUBE, 0f, 2.3f, f + 0.03f, 1.15f, 0.08f, 1.15f, wood, CLOTH, rx = 90f)
            for (i in 0..8) {
                val a = i * PI.toFloat() / 8
                pen.part(CUBE, cos(a) * 0.68f, 2.3f + sin(a) * 0.68f, f + 0.09f, 0.3f, 0.2f, 0.14f, if (i % 2 == 0) 0x3A3632 else 0xD6C6A2, TILES, rz = i * 22.5f - 90f)
            }
            for (s in intArrayOf(-1, 1)) {
                pen.box(s * 0.68f, 1.15f, f + 0.09f, 0.2f, 2.3f, 0.14f, 0xCBBB9A, TILES)
                pen.box(s * 0.06f, 1.1f, f + 0.09f, 0.04f, 0.14f, 0.04f, 0xC9A84C, METAL)
                val wx = s * 1.85f
                if (shop) { // محل: غلق معدني ولافتة وتندة
                    pen.box(wx, 1.2f, f + 0.04f, 1.6f, 2.2f, 0.06f, 0x6F747A, METAL)
                    for (k in 0..9) pen.box(wx, 0.2f + k * 0.2f, f + 0.08f, 1.6f, 0.05f, 0.03f, 0x4B5056, METAL)
                    pen.box(wx, 2.5f, f + 0.1f, 1.7f, 0.34f, 0.08f, wood, CLOTH)
                    for (k in 0..5) pen.box(wx - 0.55f + k * 0.22f, 2.5f, f + 0.15f, 0.13f, 0.1f + (k % 3) * 0.04f, 0.02f, 0xF0E6C8)
                    pen.part(CUBE, wx, 2.78f, f + 0.48f, 1.75f, 0.05f, 0.95f, if (s > 0) 0x7C2C25 else 0x2C4A63, CLOTH, rx = 18f)
                } else { // شباك أرضي بحديد
                    pen.box(wx, 1.55f, f + 0.02f, 1.05f, 1.25f, 0.06f, 0x121A22, GLASS)
                    pen.box(wx, 2.25f, f + 0.08f, 1.3f, 0.16f, 0.16f, 0xD6C6A2, TILES)
                    pen.box(wx, 0.86f, f + 0.1f, 1.3f, 0.12f, 0.2f, 0xD6C6A2, TILES)
                    for (k in -3..3) pen.box(wx + k * 0.16f, 1.55f, f + 0.11f, 0.02f, 1.25f, 0.02f, 0x151515, METAL)
                    for (k in -1..1) pen.box(wx, 1.55f + k * 0.4f, f + 0.12f, 1.05f, 0.025f, 0.02f, 0x151515, METAL)
                }
            }
            pen.box(-f + 0.18f, h / 2, f + 0.08f, 0.09f, h, 0.09f, 0x5A5D60, METAL)
            val bay = rnd.nextInt(3) == 0 && h > 6f
            if (bay) { // مشربية خشبية دمشقية
                pen.box(0f, 4.3f, f + 0.4f, 2.5f, 1.9f, 0.8f, wood, CLOTH)
                pen.box(0f, 5.32f, f + 0.45f, 2.8f, 0.16f, 1f, 0x6A4A2C, CLOTH)
                pen.box(0f, 3.3f, f + 0.42f, 2.65f, 0.14f, 0.92f, 0x6A4A2C, CLOTH)
                for (k in -1..1) {
                    pen.box(k * 0.78f, 4.45f, f + 0.81f, 0.6f, 1.2f, 0.02f, 0x14202C, GLASS)
                    for (m in -1..1) pen.box(k * 0.78f + m * 0.15f, 4.45f, f + 0.83f, 0.025f, 1.2f, 0.02f, 0xC9B28A, CLOTH)
                    pen.box(k * 0.78f, 4.45f, f + 0.835f, 0.6f, 0.03f, 0.02f, 0xC9B28A, CLOTH)
                }
                for (s in intArrayOf(-1, 1)) pen.part(CUBE, s * 0.9f, 3.0f, f + 0.25f, 0.14f, 0.14f, 0.8f, 0x6A4A2C, CLOTH, rx = -40f)
            }
            var y = if (bay) 6.25f else 3.95f
            while (y < h - 1f) {
                if (rnd.nextInt(3) < 2) {
                    pen.box(0f, y - 0.62f, f + 0.45f, w * 0.66f, 0.14f, 0.9f, 0xCBBB9A, TILES)
                    pen.box(0f, y + 0.24f, f + 0.88f, w * 0.66f, 0.06f, 0.06f, 0x1C1C1E, METAL)
                    for (i in -7..7) pen.box(i * w * 0.0455f, y - 0.17f, f + 0.88f, 0.025f, 0.8f, 0.025f, 0x1C1C1E, METAL)
                    for (s in intArrayOf(-1, 1)) pen.box(s * w * 0.3f, y - 0.8f, f + 0.2f, 0.14f, 0.24f, 0.4f, 0xCBBB9A, TILES)
                    if (rnd.nextBoolean()) {
                        pen.box(w * 0.22f, y - 0.4f, f + 0.65f, 0.3f, 0.3f, 0.3f, 0x9A5B38, SOIL)
                        pen.part(LEAVES, w * 0.22f, y - 0.05f, f + 0.65f, 0.55f, 0.55f, 0.55f, 0x4B6B2E, LEAF)
                    }
                }
                if (rnd.nextBoolean()) {
                    pen.box(w * 0.38f, y + 0.55f, f + 0.16f, 0.66f, 0.42f, 0.3f, 0xD9D9D6, METAL)
                    pen.part(TUBE, w * 0.38f - 0.12f, y + 0.55f, f + 0.32f, 0.3f, 0.02f, 0.3f, 0x3A3D40, METAL, rx = 90f)
                }
                y += 2.3f
            }
        }
        solid(x, z, w, w)
    }

    private fun tree(x: Float, z: Float, cypress: Boolean) {
        if (cypress) {
            pen.part(TRUNK, x, 0f, z, 0.9f, 2f, 0.9f, 0x4C3624, CLOTH)
            for (i in 0..4) pen.part(LEAVES, x, 1.6f + i * 0.85f, z, 1.7f - i * 0.27f, 1.7f, 1.7f - i * 0.27f, 0x2B4A30, LEAF, ry = i * 67f)
        } else {
            val leaf = if (gov == 9) 0x6B7A4C else 0x4B6B2E
            pen.part(TRUNK, x, 0f, z, 1.3f, 3f, 1.3f, 0x5A4030, CLOTH)
            pen.part(LEAVES, x, 3.5f, z, 3.2f, 2.4f, 3.2f, leaf, LEAF)
            for (i in 0..3) pen.part(LEAVES, x + cos(i * 1.6f) * 1f, 2.9f + rnd.nextFloat() * 0.8f, z + sin(i * 1.6f) * 1f,
                2.1f, 1.7f, 2.1f, leaf, LEAF, ry = i * 80f)
        }
        box(x, 0.06f, z, 1.5f, 0.1f, 1.5f, 0x5C4632, SOIL)
        for (i in 0..3) pen.part(GRASS, x + (i % 2) * 0.6f - 0.3f, 0.08f, z + (i / 2) * 0.6f - 0.3f, 0.6f, 0.28f, 0.6f, green, LEAF, ry = i * 71f)
        solid(x, z, 0.5f, 0.5f)
    }

    private fun lamp(x: Float, z: Float) {
        pen.part(TUBE, x, 2.1f, z, 0.13f, 4.2f, 0.13f, 0x1B1D1F, METAL)
        pen.box(x, 4.22f, z, 0.55f, 0.08f, 0.55f, 0x1B1D1F, METAL)
        pen.part(BALL, x, 4.1f, z, 0.34f, 0.26f, 0.34f, 0xFFC977, GLOW)
        solid(x, z, 0.2f, 0.2f)
    }

    private fun stall(x: Float, z: Float, c: Int) {
        box(x, 0.5f, z, 2.6f, 1f, 1.2f, 0x6E4A2A, CLOTH)
        for (i in -1..1 step 2) box(x + i * 1.2f, 1.5f, z - 0.5f, 0.1f, 2f, 0.1f, 0x4A2F1C)
        pen.part(CUBE, x, 2.55f, z, 3f, 0.08f, 1.9f, c, CLOTH, rx = 14f)
        for (i in 0..29) pen.part(BALL, x - 1.15f + (i % 10) * 0.25f, 1.08f + (i / 20) * 0.1f, z - 0.3f + (i / 10) * 0.26f, 0.2f, 0.2f, 0.2f,
            if (i % 10 < 4) 0xD98A12 else if (i % 10 < 7) 0x9E2A1E else 0x5E7A22, SKIN)
        solid(x, z, 2.6f, 1.2f)
    }

    private fun dome(x: Float, y: Float, z: Float, s: Float, c: Int) {
        pen.part(TUBE, x, y, z, s * 1.02f, s * 0.2f, s * 1.02f, 0xD9CBA8, ABLAQ)
        pen.part(BALL, x, y + s * 0.12f, z, s, s * 0.85f, s, c, METAL)
        pen.part(CONE, x, y + s * 0.7f, z, s * 0.07f, s * 0.35f, s * 0.07f, 0xE9C46A, METAL)
    }

    private fun minaret(x: Float, z: Float, h: Float) {
        box(x, h / 2, z, 2f, h, 2f, 0xD2C19C, ABLAQ)
        pen.part(TUBE, x, h + 0.2f, z, 3f, 0.4f, 3f, 0xBFA98A)
        for (i in 0..11) pen.box(x + cos(i * PI.toFloat() / 6) * 1.4f, h + 0.75f, z + sin(i * PI.toFloat() / 6) * 1.4f, 0.1f, 0.75f, 0.1f, 0x8C7861)
        pen.part(TUBE, x, h + 1.4f, z, 1.4f, 2.2f, 1.4f, 0xD2C19C, ABLAQ)
        pen.part(CONE, x, h + 3.8f, z, 1.6f, 2.8f, 1.6f, 0x3F6F63, METAL)
        pen.part(BALL, x, h + 1.4f, z + 0.72f, 0.4f, 0.8f, 0.1f, 0x7CFFB2, GLOW)
        solid(x, z, 2f, 2f)
    }

    private fun wheel(x: Float, z: Float) {
        for (i in 0 until 24) {
            pen.at(x, 5f, z, rz = i * 15f) {
                pen.box(0f, 4.6f, 0f, 1.25f, 0.3f, 1f, 0x5A3E26, CLOTH)
                pen.box(0f, 2.3f, 0f, 0.14f, 4.6f, 0.2f, 0x76502E, CLOTH)
            }
        }
        box(x, 2.5f, z - 1f, 2.5f, 5f, 1f, 0xA8916E, ABLAQ)
        solid(x, z, 10f, 2f)
    }

    private fun landmark() {
        val z = -38f
        hill(-95f, -1.5f, -135f, 90f, 30f, 55f, 0x8B7458)
        hill(15f, -1.5f, -160f, 120f, if (gov == 0) 50f else 26f, 60f, 0x8F7A5E)
        hill(120f, -1.5f, -110f, 75f, 30f, 60f, 0x84705A)
        hill(-150f, -1.5f, 30f, 60f, 26f, 110f, 0x8B7458)
        hill(150f, -1.5f, 20f, 60f, 22f, 110f, 0x8F7A5E)
        when (gov) {
            0 -> { // الجامع الأموي وقاسيون
                box(0f, 4f, z, 26f, 8f, 9f, 0xD6C29C, ABLAQ); solid(0f, z, 26f, 9f)
                box(0f, 9f, z, 9f, 3f, 9.6f, 0xC9B48A, HOUSE)
                dome(0f, 11f, z, 7f, 0x768689)
                minaret(-15f, z + 3, 13f); minaret(15f, z + 3, 13f); minaret(9f, z - 6, 17f)
                for (i in -5..5) {
                    pen.part(BALL, i * 2.3f, 2.6f, z + 4.52f, 1.5f, 1.6f, 0.1f, 0x2A1C12)
                    box(i * 2.3f, 1.3f, z + 4.52f, 1.5f, 2.6f, 0.08f, 0x2A1C12)
                    pen.part(TUBE, i * 2.3f + 1.15f, 1.9f, z + 4.75f, 0.32f, 3.8f, 0.32f, 0xE4DAC4)
                }
                for (i in 0..90) pen.part(BALL, rnd.nextFloat() * 130 - 50, 2f + rnd.nextFloat() * 9, -108f - rnd.nextFloat() * 5, 0.45f, 0.45f, 0.45f, 0xFFC76B, GLOW)
            }
            10 -> { // قلعة حلب
                hill(0f, -1f, z - 18, 26f, 15f, 18f, 0x9C8466)
                box(0f, 10f, z - 18, 18f, 6f, 10f, 0xBFA27A, HOUSE)
                for (i in -1..1) box(i * 10f, 11f, z - 14, 4f, 9f, 4f, 0xB09468, ABLAQ)
                box(0f, 3f, z + 2, 6f, 6f, 4f, 0xBFA27A, ABLAQ); solid(0f, z - 10, 40f, 22f)
            }
            5 -> { // ساعة حمص وأعمدة تدمر
                box(0f, 6f, z, 3f, 12f, 3f, 0x2F2C2A, ABLAQ); solid(0f, z, 3f, 3f)
                pen.part(TUBE, 0f, 10f, z + 1.55f, 2f, 0.1f, 2f, 0xFFF4D6, GLOW, rx = 90f)
                for (i in -6..6) if (abs(i) > 1) {
                    pen.part(TUBE, i * 3f, 3f, z - 2, 0.9f, 6f, 0.9f, 0xC6A678, TILES)
                    box(i * 3f, 6.2f, z - 2, 1.5f, 0.5f, 1.5f, 0xB89668)
                    solid(i * 3f, z - 2, 1f, 1f)
                }
            }
            6 -> { wheel(-7f, z); wheel(8f, z); box(0f, 0.04f, z + 3, 40f, 0.05f, 6f, 0x2A6F6F, SEA) }
            3 -> { // مدرج بصرى
                for (row in 0..6) for (i in -10..10) {
                    val a = i * 0.14f
                    pen.part(CUBE, sin(a) * (10f + row * 1.4f), 0.4f + row * 0.7f, -30f - cos(a) * (2f + row * 1.4f),
                        1.7f + row * 0.2f, 0.8f, 1.4f, 0x47423D, ABLAQ, ry = -i * 8f)
                }
                solid(0f, -40f, 34f, 16f)
            }
            13 -> { // الجسر المعلق
                box(0f, 0.04f, z - 4, 80f, 0.05f, 12f, 0x2A5F6A, SEA)
                box(0f, 2.5f, z - 4, 36f, 0.4f, 3f, 0x7D8794, METAL)
                for (s in intArrayOf(-1, 1)) {
                    box(s * 10f, 6f, z - 4, 1f, 12f, 1f, 0xB0B7C3, METAL)
                    for (i in -8..8) box(s * 10f + i, 3f + abs(i) * 1.05f, z - 4, 1.1f, 0.15f, 0.15f, 0x555555, METAL)
                }
                solid(0f, z - 4, 40f, 12f)
            }
            11 -> {
                for (s in intArrayOf(-1, 1)) { box(s * 7f, 4f, z, 8f, 8f, 3f, 0xB88A5E, HOUSE); solid(s * 7f, z, 8f, 3f) }
                box(0f, 7f, z, 6f, 2f, 3f, 0xB88A5E, ABLAQ)
                box(0f, 0.04f, z - 10, 90f, 0.05f, 9f, 0x2A6F7F, SEA)
            }
            else -> {
                if (gov == 1) for (i in -3..3) { // صخور وبيوت معلولا
                    hill(i * 9f, -0.5f, z - 14, 8f, 11f + rnd.nextFloat() * 6, 7f, 0xB59572)
                    box(i * 7f, 2f + (i and 1) * 2.5f, z - 7, 3f, 3f, 2.5f, 0x93B4CC, HOUSE)
                }
                box(0f, 3f, z, 14f, 6f, 7f, if (gov == 4) 0x33302D else 0xC9B794, HOUSE); solid(0f, z, 14f, 7f)
                dome(0f, 6.2f, z, 5f, 0xD8D1C0); minaret(11f, z, 9f)
                if (gov == 12) for (i in 0..200) tuft(rnd.nextFloat() * 44 - 22, -27f - rnd.nextFloat() * 6, 0.9f)
                if (gov == 9) for (i in -5..5) tree(i * 4f, -29f, false)
            }
        }
        if (gov in 7..8) {
            box(0f, -0.02f, 90f, 300f, 0.12f, 120f, 0x17586E, SEA)
            blocks.add(Block(-150f, 29f, 150f, 150f))
        }
    }
}
