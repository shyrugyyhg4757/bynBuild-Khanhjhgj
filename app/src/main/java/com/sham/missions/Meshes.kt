package com.sham.missions

import kotlin.math.*
import kotlin.random.Random

/** رأس المثلث: موقع، ناظم، وزن العظمة الثانية */
class MeshData(val v: FloatArray, val i: ShortArray)

const val CUBE = 0
const val BALL = 1
const val TUBE = 2
const val CONE = 3
const val CARBODY = 4
const val CARGLASS = 5
const val TIRE = 6
const val RIM = 7
const val TERRAIN = 8
const val LEAVES = 9
const val GRASS = 10
const val TRUNK = 11
const val MESHES = 12

private const val TAU = (2 * PI).toFloat()

private class Builder {
    val p = ArrayList<Float>()
    val n = ArrayList<Float>()
    val w = ArrayList<Float>()
    val idx = ArrayList<Int>()
    val size get() = w.size

    fun vert(x: Float, y: Float, z: Float, weight: Float = 0f, nx: Float = 0f, ny: Float = 0f, nz: Float = 0f): Int {
        p.add(x); p.add(y); p.add(z); n.add(nx); n.add(ny); n.add(nz); w.add(weight)
        return size - 1
    }

    fun tri(a: Int, b: Int, c: Int) { idx.add(a); idx.add(b); idx.add(c) }

    /** شبكة حلقات مغلقة مع غطاءين */
    fun grid(rows: Int, cols: Int, flip: Boolean, caps: Boolean = true, at: (Int, Int) -> FloatArray) {
        val base = size
        for (r in 0 until rows) for (c in 0 until cols) {
            val q = at(r, c)
            vert(q[0], q[1], q[2], if (q.size > 3) q[3] else 0f)
        }
        fun quad(a: Int, b: Int, c: Int, d: Int) {
            if (flip) { tri(a, c, b); tri(a, d, c) } else { tri(a, b, c); tri(a, c, d) }
        }
        for (r in 0 until rows - 1) for (c in 0 until cols) {
            val a = base + r * cols + c
            val b = base + r * cols + (c + 1) % cols
            quad(a, a + cols, b + cols, b)
        }
        if (caps) for (end in intArrayOf(0, rows - 1)) {
            var x = 0f; var y = 0f; var z = 0f; var k = 0f
            for (c in 0 until cols) {
                val v = base + end * cols + c
                x += p[v * 3]; y += p[v * 3 + 1]; z += p[v * 3 + 2]; k += w[v]
            }
            val m = vert(x / cols, y / cols, z / cols, k / cols)
            for (c in 0 until cols) {
                val a = base + end * cols + c
                val b = base + end * cols + (c + 1) % cols
                if ((end == 0) != flip) tri(m, a, b) else tri(m, b, a)
            }
        }
    }

    fun build(): MeshData {
        val sum = FloatArray(size * 3)
        for (t in idx.indices step 3) {
            val a = idx[t]; val b = idx[t + 1]; val c = idx[t + 2]
            val ux = p[b * 3] - p[a * 3]; val uy = p[b * 3 + 1] - p[a * 3 + 1]; val uz = p[b * 3 + 2] - p[a * 3 + 2]
            val vx = p[c * 3] - p[a * 3]; val vy = p[c * 3 + 1] - p[a * 3 + 1]; val vz = p[c * 3 + 2] - p[a * 3 + 2]
            val nx = uy * vz - uz * vy; val ny = uz * vx - ux * vz; val nz = ux * vy - uy * vx
            for (i in intArrayOf(a, b, c)) { sum[i * 3] += nx; sum[i * 3 + 1] += ny; sum[i * 3 + 2] += nz }
        }
        val out = FloatArray(size * 7)
        for (i in 0 until size) {
            var nx = n[i * 3]; var ny = n[i * 3 + 1]; var nz = n[i * 3 + 2]
            if (nx == 0f && ny == 0f && nz == 0f) { nx = sum[i * 3]; ny = sum[i * 3 + 1]; nz = sum[i * 3 + 2] }
            val l = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-9f)
            for (k in 0..2) out[i * 7 + k] = p[i * 3 + k]
            out[i * 7 + 3] = nx / l; out[i * 7 + 4] = ny / l; out[i * 7 + 5] = nz / l
            out[i * 7 + 6] = w[i]
        }
        return MeshData(out, ShortArray(idx.size) { idx[it].toShort() })
    }
}

/** تنعيم نقاط التحكم (Catmull-Rom) */
private fun smooth(c: Array<FloatArray>, count: Int): List<FloatArray> = (0 until count).map { k ->
    val t = k * (c.size - 1f) / (count - 1)
    val i = t.toInt().coerceAtMost(c.size - 2)
    val f = t - i
    val a = c[maxOf(i - 1, 0)]; val b = c[i]; val d = c[i + 1]; val e = c[minOf(i + 2, c.size - 1)]
    FloatArray(b.size) {
        0.5f * (2 * b[it] + (d[it] - a[it]) * f + (2 * a[it] - 5 * b[it] + 4 * d[it] - e[it]) * f * f +
            (3 * b[it] - a[it] - 3 * d[it] + e[it]) * f * f * f)
    }
}

/** حلقات بيضوية على المحور العمودي: (y, rx, rz, cz) */
private fun Builder.loft(ctrl: Array<FloatArray>, rows: Int = 24, cols: Int = 24, cx: Float = 0f,
                         weight: (Float) -> Float = { 0f }, deform: (FloatArray) -> Unit = {}) {
    val r = smooth(ctrl, rows)
    val up = ctrl.last()[0] > ctrl.first()[0]
    grid(rows, cols, !up) { i, j ->
        val a = j * TAU / cols
        val q = r[i]
        val v = floatArrayOf(cx + cos(a) * q[1], q[0], q[3] + sin(a) * q[2], 0f)
        v[3] = weight(q[0])
        deform(v)
        v
    }
}

private fun mesh(f: Builder.() -> Unit) = Builder().apply(f).build()
private fun ring(y: Float, rx: Float, rz: Float, cz: Float = 0f) = floatArrayOf(y, rx, rz, cz)
/** جسم سيارة على المحور الأمامي: لكل محطة (z, نصف العرض, أسفل, أعلى) */
private fun shell(ctrl: Array<FloatArray>, rows: Int, taper: Float, arches: Boolean) = mesh {
    val r = smooth(ctrl, rows)
    grid(rows, 56, false) { i, j ->
        val q = r[i]
        var bottom = q[2]
        if (arches) for (wz in floatArrayOf(-1.5f, 1.52f)) {
            val dz = q[0] - wz
            if (abs(dz) < 0.48f) bottom = max(bottom, 0.4f + sqrt(0.48f * 0.48f - dz * dz))
        }
        val top = max(q[3], bottom + 0.03f)
        val a = j * TAU / 56
        val c = cos(a); val s = sin(a)
        val ex = sign(c) * abs(c).pow(0.4f)
        val ey = sign(s) * abs(s).pow(0.4f)
        val h = (top - bottom) / 2
        // خصر الجوانب: أضيق من تحت ومن فوق مع خط كتف
        val tuck = if (arches) 0.03f * ey * ey * ey * ey else 0f
        floatArrayOf(ex * q[1] * (1f - taper * (ey + 1) / 2 - tuck), (top + bottom) / 2 + ey * h, q[0])
    }
}

/** جسم دوراني حول المحور x: (x, نصف القطر) */
private fun revolve(profile: Array<FloatArray>) = mesh {
    grid(profile.size, 40, true, false) { i, j ->
        val a = j * TAU / 40
        floatArrayOf(profile[i][0], cos(a) * profile[i][1], sin(a) * profile[i][1])
    }
}

private fun value(x: Float, z: Float): Float {
    fun h(a: Int, b: Int): Float {
        var n = a * 374761393 + b * 668265263
        n = (n xor (n ushr 13)) * 1274126177
        return ((n xor (n ushr 16)) and 1023) / 1023f
    }
    val ix = floor(x).toInt(); val iz = floor(z).toInt()
    var fx = x - ix; var fz = z - iz
    fx = fx * fx * (3 - 2 * fx); fz = fz * fz * (3 - 2 * fz)
    val a = h(ix, iz) + (h(ix + 1, iz) - h(ix, iz)) * fx
    val b = h(ix, iz + 1) + (h(ix + 1, iz + 1) - h(ix, iz + 1)) * fx
    return a + (b - a) * fz
}

private fun terrain() = mesh {
    val n = 100
    for (i in 0..n) for (j in 0..n) {
        val x = j * 2f / n - 1; val z = i * 2f / n - 1
        var h = 0f; var amp = 0.6f; var f = 3f
        repeat(5) { h += amp * (1f - abs(value(x * f + 9, z * f + 3) * 2 - 1)); amp *= 0.48f; f *= 2.1f }
        val edge = max(0f, 1f - x * x - z * z)
        vert(x, edge.pow(0.8f) * h * h * 0.8f, z)
    }
    for (i in 0 until n) for (j in 0 until n) {
        val a = i * (n + 1) + j
        tri(a, a + n + 1, a + 1); tri(a + 1, a + n + 1, a + n + 2)
    }
}

private fun leaves() = mesh {
    val r = Random(11)
    repeat(1100) {
        var x: Float; var y: Float; var z: Float
        do { x = r.nextFloat() * 2 - 1; y = r.nextFloat() * 2 - 1; z = r.nextFloat() * 2 - 1 } while (x * x + y * y + z * z > 1 || x * x + y * y + z * z < 0.1f)
        val l = sqrt(x * x + y * y + z * z)
        val d = 0.5f * (0.55f + 0.45f * l)
        val cx = x / l * d; val cy = y / l * d; val cz = z / l * d
        val a = r.nextFloat() * TAU
        val s = 0.04f + r.nextFloat() * 0.025f
        val tx = cos(a) * s; val tz = sin(a) * s; val ty = (r.nextFloat() - 0.5f) * s * 2
        fun leaf(px: Float, py: Float, pz: Float) = vert(px, py, pz, 0f, x / l, y / l + 0.25f, z / l)
        val i0 = leaf(cx - tx, cy - ty, cz - tz); val i1 = leaf(cx - tz * 0.5f, cy, cz + tx * 0.5f)
        val i2 = leaf(cx + tx, cy + ty, cz + tz); val i3 = leaf(cx + tz * 0.5f, cy, cz - tx * 0.5f)
        tri(i0, i1, i2); tri(i0, i2, i3)
    }
}

private fun grass() = mesh {
    val r = Random(5)
    repeat(46) {
        val x = (r.nextFloat() - 0.5f); val z = (r.nextFloat() - 0.5f)
        val a = r.nextFloat() * TAU
        val wx = cos(a) * 0.018f; val wz = sin(a) * 0.018f
        val h = 0.4f + r.nextFloat() * 0.6f
        val lx = (r.nextFloat() - 0.5f) * 0.3f; val lz = (r.nextFloat() - 0.5f) * 0.3f
        val i = vert(x - wx, 0f, z - wz, 0f, 0f, 1f, 0f); vert(x + wx, 0f, z + wz, 0f, 0f, 1f, 0f)
        vert(x + lx, h, z + lz, 0f, 0f, 1f, 0f)
        tri(i, i + 1, i + 2)
    }
}

private fun cube() = mesh {
    for (axis in 0..2) for (s in floatArrayOf(-1f, 1f)) {
        val base = size
        for ((a, b) in listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f)) {
            val q = FloatArray(3); val m = FloatArray(3)
            q[axis] = s * 0.5f; q[(axis + 1) % 3] = a * 0.5f; q[(axis + 2) % 3] = b * 0.5f; m[axis] = s
            vert(q[0], q[1], q[2], 0f, m[0], m[1], m[2])
        }
        tri(base, base + 1, base + 2); tri(base, base + 2, base + 3)
    }
}

private fun round(top: Float) = mesh {
    val cols = 24
    for (j in 0 until cols) {
        val a = j * TAU / cols
        vert(cos(a) * 0.5f, -0.5f, sin(a) * 0.5f, 0f, cos(a), 0.5f - top, sin(a))
        vert(cos(a) * top, 0.5f, sin(a) * top, 0f, cos(a), 0.5f - top, sin(a))
    }
    for (j in 0 until cols) { val a = j * 2; val b = (j + 1) % cols * 2; tri(a, a + 1, b + 1); tri(a, b + 1, b) }
    for ((y, r) in listOf(-0.5f to 0.5f, 0.5f to top)) {
        val c = vert(0f, y, 0f, 0f, 0f, y * 2, 0f)
        for (j in 0 until cols) vert(cos(j * TAU / cols) * r, y, sin(j * TAU / cols) * r, 0f, 0f, y * 2, 0f)
        for (j in 0 until cols) tri(c, c + 1 + j, c + 1 + (j + 1) % cols)
    }
}

fun buildMesh(id: Int): MeshData = when (id) {
    CUBE -> cube()
    BALL -> mesh { loft(Array(9) { val a = it * PI.toFloat() / 8; ring(-cos(a) * 0.5f, max(sin(a) * 0.5f, 0.001f), max(sin(a) * 0.5f, 0.001f)) }, 17, 24) }
    TUBE -> round(0.5f)
    CONE -> round(0f)
    CARBODY -> shell(arrayOf(ring(-2.42f, 0.8f, 0.46f, 0.94f), ring(-2.34f, 0.93f, 0.36f, 1.05f), ring(-2.0f, 0.99f, 0.34f, 1.09f),
        ring(-1.55f, 1f, 0.32f, 1.07f), ring(-1.1f, 1f, 0.3f, 1.04f), ring(-0.2f, 0.99f, 0.3f, 1.02f), ring(0.85f, 1f, 0.3f, 1.02f),
        ring(1.3f, 1f, 0.32f, 0.97f), ring(1.9f, 0.97f, 0.34f, 0.9f), ring(2.25f, 0.93f, 0.36f, 0.85f), ring(2.38f, 0.87f, 0.38f, 0.81f),
        ring(2.43f, 0.76f, 0.44f, 0.74f)), 110, 0.08f, true)
    CARGLASS -> shell(arrayOf(ring(-1.65f, 0.86f, 0.98f, 1.06f), ring(-1.15f, 0.9f, 0.96f, 1.4f), ring(-0.65f, 0.91f, 0.95f, 1.56f),
        ring(0.1f, 0.91f, 0.94f, 1.56f), ring(0.5f, 0.91f, 0.94f, 1.42f), ring(1.05f, 0.88f, 0.94f, 1.01f)), 40, 0.22f, false)
    TIRE -> revolve(arrayOf(floatArrayOf(-0.13f, 0.27f), floatArrayOf(-0.16f, 0.34f), floatArrayOf(-0.135f, 0.405f), floatArrayOf(-0.07f, 0.425f),
        floatArrayOf(0.07f, 0.425f), floatArrayOf(0.135f, 0.405f), floatArrayOf(0.16f, 0.34f), floatArrayOf(0.13f, 0.27f)))
    RIM -> revolve(arrayOf(floatArrayOf(0.1f, 0.28f), floatArrayOf(0.15f, 0.265f), floatArrayOf(0.1f, 0.235f), floatArrayOf(0.02f, 0.22f),
        floatArrayOf(0.03f, 0.07f), floatArrayOf(0.13f, 0.06f), floatArrayOf(0.14f, 0.001f)))
    TERRAIN -> terrain()
    LEAVES -> leaves()
    GRASS -> grass()
    else -> mesh { loft(arrayOf(ring(0f, 0.2f, 0.2f), ring(0.15f, 0.13f, 0.13f), ring(0.6f, 0.095f, 0.1f), ring(1f, 0.07f, 0.07f)), 16, 16) { v ->
        val k = 1f + 0.12f * sin(atan2(v[2], v[0]) * 7 + v[1] * 9); v[0] *= k; v[2] *= k } }
}
