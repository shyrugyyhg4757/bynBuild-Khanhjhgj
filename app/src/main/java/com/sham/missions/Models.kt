package com.sham.missions

import android.opengl.Matrix
import kotlin.math.*

/** رسم الأشخاص والسيارات */
object Models {
    private val body = Body()
    private val root = FloatArray(16)

    private fun place(x: Float, y: Float, z: Float, yaw: Float) {
        Matrix.setIdentityM(root, 0)
        Matrix.translateM(root, 0, x, y, z)
        Matrix.rotateM(root, 0, Math.toDegrees(yaw.toDouble()).toFloat(), 0f, 1f, 0f)
    }

    /** [emote] حركة مفروضة (للّوبي)، -1 = حسب حالة الشخص */
    fun human(pen: Pen, p: Person, time: Float, sit: Boolean = false, y: Float = 0f, crouch: Boolean = false, emote: Int = -1) {
        place(p.x, y, p.z, p.yaw)
        body.model = p.look.model
        body.armsOnly = false
        val t = time + p.x * 0.7f + p.z
        val g = p.gait
        when {
            sit -> Humans.pose(body, SIT, t, SIT, 0f, 0f, root)
            emote == WALK || emote == RUN -> Humans.pose(body, emote, time * if (emote == WALK) 0.92f else 1.3f, emote, 0f, 0f, root)
            emote >= 0 -> Humans.pose(body, emote, t, emote, 0f, 0f, root)
            crouch -> Humans.pose(body, CROUCH, t, WALK, p.phase, g.coerceAtMost(1f) * 0.3f, root)
            p.talk -> Humans.pose(body, TALK, t, TALK, 0f, 0f, root)
            g > 1f -> Humans.pose(body, WALK, p.phase, RUN, p.phase, ((g - 1f) / 0.3f).coerceAtMost(1f), root)
            else -> Humans.pose(body, IDLE, t, WALK, p.phase, (g * 1.6f).coerceAtMost(1f), root)
        }
        pen.human(body)
    }

    /** ذراعا اللاعب أمام الكاميرا بالمنظور الأول */
    fun arms(pen: Pen, p: Person, time: Float, yaw: Float, pitch: Float, bob: Float) {
        body.model = p.look.model
        body.armsOnly = true
        place(p.x, 1.68f, p.z, yaw)
        Matrix.rotateM(root, 0, Math.toDegrees(pitch.toDouble()).toFloat() * 0.85f, 1f, 0f, 0f)
        Matrix.translateM(root, 0, 0f, -Humans.avatars[body.model].eyeY + 0.19f + bob, 0.04f)
        Humans.pose(body, IDLE, time, IDLE, 0f, 0f, root, arm = -38f, fore = -68f)
        pen.human(body)
    }

    fun car(pen: Pen, c: Car, inside: Boolean, lights: Boolean) {
        pen.origin(c.x, 0f, c.z, Math.toDegrees(c.yaw.toDouble()).toFloat()).at(0f, 0f, 0f) {
            pen.shape(CARBODY, c.color, CARPAINT)
            if (!inside) {
                pen.shape(CARGLASS, c.color, GREENHOUSE)
            } else {
                pen.part(TUBE, 0.42f, 1.14f, 0.5f, 0.42f, 0.04f, 0.42f, 0x111111, PLAIN, rx = 70f)
                pen.box(0f, 1.0f, 0.8f, 1.7f, 0.1f, 0.35f, 0x1A1A1A, CLOTH)
            }
            for (s in intArrayOf(-1, 1)) {
                pen.part(BALL, s * 1.07f, 1.08f, 0.82f, 0.22f, 0.13f, 0.16f, c.color, METAL)
                pen.box(s * 0.99f, 0.93f, 0.02f, 0.02f, 0.035f, 0.2f, 0xD8D8D8, METAL)
                pen.box(s * 0.99f, 0.93f, -0.85f, 0.02f, 0.035f, 0.2f, 0xD8D8D8, METAL)
                pen.box(s * 0.97f, 0.4f, 0f, 0.07f, 0.12f, 1.95f, 0x111111)
                for (f in floatArrayOf(-1.5f, 1.52f)) {
                    pen.at(s * 0.835f, 0.42f, f, rx = c.spin % 360f, ry = if (s < 0) 180f else 0f) {
                        pen.shape(TIRE, 0x0E0E0F, CLOTH)
                        pen.shape(RIM, 0xB9BEC4, METAL)
                        for (k in 0..4) pen.at(0.095f, 0f, 0f, rx = k * 72f) {
                            for (e in intArrayOf(-1, 1)) pen.box(0f, 0.135f, e * 0.028f, 0.035f, 0.2f, 0.028f, 0xD5D9DE, METAL)
                        }
                        pen.part(BALL, 0.13f, 0f, 0f, 0.05f, 0.11f, 0.11f, 0x2A2D31, METAL)
                    }
                    pen.box(s * 0.55f, 0.55f, f, 0.45f, 0.55f, 0.85f, 0x060606)
                }
                pen.part(BALL, s * 0.55f, 0.66f, 2.37f, 0.42f, 0.13f, 0.14f, if (lights) 0xFFF1C4 else 0xC9D2DA, if (lights) GLOW else GLASS, ry = s * 16f)
                pen.part(TUBE, s * 0.45f, 0.45f, -2.37f, 0.11f, 0.14f, 0.11f, 0x9A9EA3, METAL, rx = 90f)
            }
            pen.box(0f, 0.5f, 2.455f, 0.44f, 0.1f, 0.02f, 0xF4F4F4)
            pen.box(0f, 0.68f, -2.43f, 0.46f, 0.12f, 0.02f, 0xF4F4F4)
        }
    }
}
