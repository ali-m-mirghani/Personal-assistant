package com.personal.assistant.ui

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * The 3D shape of the mark: twelve curved arms of octahedral crystals that flip together
 * about a sideways axis in the middle of each arm. Pure Kotlin, so it can be tested on the JVM.
 * Units: the flat mark has radius 475; screen y points down.
 */
class MarkGeometry {

    /** Projected corners, six floats (three x,y pairs) per face, in the order of [order]. */
    val points = FloatArray(FACES * 6)

    /** Light on each face, 0..1. */
    val light = FloatArray(FACES)

    /** True for faces turned away from the viewer; they are drawn more transparent. */
    val back = BooleanArray(FACES)

    /** Face indices from the farthest to the nearest. */
    val order = IntArray(FACES) { it }

    private val depth = DoubleArray(FACES)
    private val sorted = Array(FACES) { it }

    // The unturned arm never changes, so it is computed once.
    private val restR = DoubleArray(GEMS.size) { arm(GEMS[it][0]).first }
    private val restZ = DoubleArray(GEMS.size) { arm(GEMS[it][0]).second }
    private val restF = DoubleArray(GEMS.size) { slope(GEMS[it][0]) }

    // Pose of one arm (the same for all twelve): radius, height, axis angle.
    val poseR = DoubleArray(GEMS.size)
    val poseZ = DoubleArray(GEMS.size)
    val poseF = DoubleArray(GEMS.size)

    private val ring = Array(4) { DoubleArray(3) }
    private val apex = Array(2) { DoubleArray(3) }
    private val mid = DoubleArray(3)

    /** [turn] is the flip as a fraction of a full circle, already eased. */
    fun build(turn: Double) {
        pose(turn)
        var face = 0
        for (k in 0 until 12) {
            val a = k * PI / 6 + PI / 2
            val ex = cos(a)
            val ey = sin(a)
            for (g in GEMS.indices) {
                val (d, h, w0) = GEMS[g]
                val r = poseR[g]
                val z = poseZ[g]
                val f = poseF[g]
                val w = w0 * max(0.55, restR[g] / d)
                val t = min(h, w) * 0.6
                val cx = ex * r
                val cy = ey * r
                // Along the arm, sideways, and normal to the crystal.
                val tx = ex * cos(f); val ty = ey * cos(f); val tz = sin(f)
                val nx = -ex * sin(f); val ny = -ey * sin(f); val nz = cos(f)
                view(ring[0], cx + tx * h, cy + ty * h, z + tz * h)
                view(ring[1], cx - ey * w, cy + ex * w, z)
                view(ring[2], cx - tx * h, cy - ty * h, z - tz * h)
                view(ring[3], cx + ey * w, cy - ex * w, z)
                view(apex[0], cx + nx * t, cy + ny * t, z + nz * t)
                view(apex[1], cx - nx * t, cy - ny * t, z - nz * t)
                view(mid, cx, cy, z)
                for (top in apex) for (i in 0 until 4) addFace(face++, ring[i], ring[(i + 1) % 4], top)
            }
        }
        sorted.sortWith { a, b -> depth[a].compareTo(depth[b]) }
        for (i in 0 until FACES) order[i] = sorted[i]
    }

    private fun pose(turn: Double) {
        val th = turn * 2 * PI
        val c = cos(th)
        val s = sin(th)
        val pr = restR[PIVOT]
        val pz = restZ[PIVOT]
        for (g in GEMS.indices) {
            val dr = restR[g] - pr
            val dz = restZ[g] - pz
            val r = pr + dr * c - dz * s
            val z0 = dr * s + dz * c
            var z = z0
            var m = 1.0
            // The two tips of both ends mirror their droop once that end has crossed outward.
            val j = if (g < 2) 2 else if (g > 4) 4 else -1
            if (j >= 0) {
                val jr = restR[j] - pr
                val jz = restZ[j] - pz
                val z3 = jr * s + jz * c
                val u = ((jr * c - jz * s) / 40).coerceIn(0.0, 1.0)
                val dl = z0 - z3
                val h0 = hypot(dl, 10.0)
                val rest = if (g < 2) max(0.0, restZ[j] - restZ[g]) else 0.0
                val e = ((-dl - rest) / 35).coerceIn(0.0, 1.0)
                val o = max(smooth(u), smooth(e))
                z = z0 + o * (z3 + h0 - 10 - z0)
                m = 1 + o * (dl / h0 - 1)
            }
            val a0 = restF[g] + th
            poseR[g] = r
            poseZ[g] = z
            poseF[g] = atan2(sin(a0) * m, cos(a0))
        }
        // Between about 135 and 335 degrees the two tips of the outward end keep climbing.
        val degrees = turn * 360
        val window = smooth((degrees - 115) / 20) * smooth((350 - degrees) / 15)
        for ((g, prev) in TIPS) {
            val o = smooth((poseR[g] - poseR[PIVOT]) / 90) * window
            if (o == 0.0) continue
            val line = atan(tan(poseF[g]))
            val climb = poseZ[prev] + tan(RISE) * max(0.0, poseR[g] - poseR[prev])
            poseZ[g] += o * (max(poseZ[g], climb) - poseZ[g])
            poseF[g] = line + o * (max(abs(line), RISE) - line)
        }
    }

    private fun view(out: DoubleArray, x: Double, y: Double, z: Double) {
        out[0] = x
        out[1] = y * COS_TILT + z * SIN_TILT
        out[2] = -y * SIN_TILT + z * COS_TILT
    }

    private fun addFace(face: Int, a: DoubleArray, b: DoubleArray, c: DoubleArray) {
        val ux = b[0] - a[0]; val uy = b[1] - a[1]; val uz = b[2] - a[2]
        val vx = c[0] - a[0]; val vy = c[1] - a[1]; val vz = c[2] - a[2]
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val fx = (a[0] + b[0] + c[0]) / 3
        val fy = (a[1] + b[1] + c[1]) / 3
        val fz = (a[2] + b[2] + c[2]) / 3
        val length = sqrt(nx * nx + ny * ny + nz * nz).let { if (it == 0.0) 1.0 else it }
        val out = if (nx * (fx - mid[0]) + ny * (fy - mid[1]) + nz * (fz - mid[2]) < 0) -1.0 else 1.0
        nx *= out / length; ny *= out / length; nz *= out / length
        depth[face] = fz
        back[face] = nz < 0
        light[face] = max(0.0, (-0.45 * nx + 0.6 * ny + 0.65 * nz) * 0.96).toFloat()
        put(face * 6, a)
        put(face * 6 + 2, b)
        put(face * 6 + 4, c)
    }

    private fun put(at: Int, p: DoubleArray) {
        val k = CAMERA / (CAMERA - p[2])
        points[at] = (p[0] * k).toFloat()
        points[at + 1] = (-p[1] * k).toFloat()
    }

    companion object {
        /** Distance from the centre, half length, half width. */
        private val GEMS = listOf(
            doubleArrayOf(83.0, 13.0, 9.0), doubleArrayOf(122.0, 25.0, 17.0), doubleArrayOf(178.0, 31.0, 35.0),
            doubleArrayOf(272.0, 62.0, 70.0), doubleArrayOf(365.0, 31.0, 35.0), doubleArrayOf(422.0, 26.0, 17.0),
            doubleArrayOf(462.0, 12.0, 8.0)
        )
        private operator fun DoubleArray.component1() = this[0]
        private operator fun DoubleArray.component2() = this[1]
        private operator fun DoubleArray.component3() = this[2]

        /** Each tip and the crystal before it, walking outward. */
        private val TIPS = listOf(1 to 2, 0 to 1, 5 to 4, 6 to 5)
        private const val PIVOT = 3
        private const val BEND = 1.71
        private const val LIP = 0.25
        private const val TURN_AT = 300.0
        private const val RISE = 28 * PI / 180
        private const val CAMERA = 2400.0
        private val COS_TILT = cos(0.15)
        private val SIN_TILT = sin(0.15)
        const val FACES = 12 * 7 * 8

        private fun smooth(v: Double): Double {
            val t = v.coerceIn(0.0, 1.0)
            return t * t * (3 - 2 * t)
        }

        /** The arm curves up to the ring, then its outer end curves back. */
        private fun slope(d: Double): Double =
            if (d <= TURN_AT) BEND * (d / TURN_AT).pow(1.6) else BEND - LIP * (d - TURN_AT) / (475 - TURN_AT)

        private fun arm(d: Double): Pair<Double, Double> {
            var r = 0.0
            var z = 0.0
            val step = d / 64
            for (i in 0 until 64) {
                val f = slope((i + 0.5) * step)
                r += cos(f) * step
                z += sin(f) * step
            }
            return r to z
        }
    }
}
