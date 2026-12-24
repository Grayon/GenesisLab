package com.genesislab.spatial.spatial

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

internal const val REFERENCE_EYE_Y = 1.65f
internal const val BASE_SCALE = 1.10f
internal const val SLOT_FRONT = 0.48f
internal const val ORB_REACH = 0.075f
internal const val BASE_DESK_Y = 1.370f
internal const val BASE_DESK_Z = -1.20f

// Desk-local metres. The grip's hit box extends beyond the visible bar and end caps.
internal const val HANDLE_Y = -0.010f
internal const val HANDLE_Z = 0.355f
internal const val HANDLE_CAP_RADIUS = 0.009f
internal const val HANDLE_HIT_HEIGHT = 0.036f
internal const val HANDLE_HIT_DEPTH = 0.048f
private const val HANDLE_FRONT_Z = HANDLE_Z + HANDLE_HIT_DEPTH * 0.5f

private const val DOCK_NEAR = 0.34f
private const val DOCK_MIN_Y = 0.88f
private const val DOCK_GAP = 0.030f
// At the default pose the hit box ends at slope 0.3969. Keep the panel bottom below 0.450.
private const val PANEL_HEIGHT_SLOPE = 0.050f
private const val GRIP_GAP_SLOPE = 0.002f
internal const val PANEL_NEAR = 0.20f
internal const val CAPTION_GAP = 0.012f
internal const val SUMMON_SECONDS = 0.16f
private const val FACE_RADIUS = 0.36f

/** Metres in one coordinate space. These values are created only on pose changes or input. */
internal data class Vec3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(b: Vec3) = Vec3(x + b.x, y + b.y, z + b.z)
    operator fun minus(b: Vec3) = Vec3(x - b.x, y - b.y, z - b.z)
    operator fun times(k: Float) = Vec3(x * k, y * k, z * k)
    fun dot(b: Vec3) = x * b.x + y * b.y + z * b.z
    fun length() = sqrt(dot(this))
    fun finite() = x.isFinite() && y.isFinite() && z.isFinite()
}

internal val EYE_LOCAL = Vec3(0f, REFERENCE_EYE_Y, 0f)
internal data class AnchorPose(val head: Vec3, val yawRad: Float) {
    val rootPosition get() = Vec3(head.x, head.y - REFERENCE_EYE_Y, head.z)
}
internal val FALLBACK_ANCHOR = AnchorPose(EYE_LOCAL, 0f)

// Called directly by the tracking listener. Don't construct vectors for incoming samples.
internal fun validHeadPose(
    x: Float, y: Float, z: Float, qx: Float, qy: Float, qz: Float, qw: Float,
): Boolean = x.isFinite() && y.isFinite() && z.isFinite() && (x != 0f || y != 0f || z != 0f) &&
    y in 0.45f..2.30f && qx.isFinite() && qy.isFinite() && qz.isFinite() && qw.isFinite()

internal fun validateAndAnchorHeadPose(
    position: Vec3, qx: Float, qy: Float, qz: Float, qw: Float, received: Boolean, forward: Vec3,
): AnchorPose {
    if (!received || !validHeadPose(position.x, position.y, position.z, qx, qy, qz, qw)) {
        return FALLBACK_ANCHOR
    }
    val yaw = if (hypot(forward.x, forward.z) > 0.05f) atan2(-forward.x, -forward.z) else 0f
    return AnchorPose(position, yaw)
}

internal fun rotateInverseYaw(delta: Vec3, yawRad: Float): Vec3 {
    val c = cos(yawRad)
    val s = sin(yawRad)
    return Vec3(c * delta.x - s * delta.z, delta.y, s * delta.x + c * delta.z)
}

// Reserve room for the front halo and for the Dock ahead of the grip, even while scale eases.
internal fun maxDeskOffsetZ(scale: Float): Float {
    val minDistance = maxOf(0.66f, (SLOT_FRONT + ORB_REACH) * scale, HANDLE_FRONT_Z * scale + DOCK_GAP + DOCK_NEAR)
    return minOf(0.40f, -BASE_DESK_Z - minDistance)
}

internal fun clampDeskOffsets(x: Float, y: Float, z: Float, scale: Float = BASE_SCALE) = Vec3(
    x.coerceIn(-0.80f, 0.80f),
    y.coerceIn(-0.50f, 0.35f),
    z.coerceIn(-0.45f, maxDeskOffsetZ(scale)),
)

internal data class PanelLayout(val dock: Vec3, val dockScale: Float, val caption: Vec3, val captionScale: Float)

internal fun computeDockAndCaptionLayout(
    desk: Vec3, scale: Float, dockHeight: Float, captionHeight: Float,
    captionFrontZ: Float = Float.NEGATIVE_INFINITY,
): PanelLayout {
    val gripZ = desk.z + HANDLE_FRONT_Z * scale
    val gripY = desk.y + (HANDLE_Y - HANDLE_HIT_HEIGHT * 0.5f) * scale
    // Project the lower front corner of the hit box. Reserve the same angular space
    // for either panel, even at the depth limits or when a panel is shorter than the slot.
    val gripSlope = ((REFERENCE_EYE_Y - gripY) / -gripZ).coerceAtLeast(0f)
    val panelSlope = gripSlope + GRIP_GAP_SLOPE + PANEL_HEIGHT_SLOPE * 0.5f
    // At the lower height limit, bring the Dock forward along the ray to keep the grip clear.
    val floorZ = (DOCK_MIN_Y - REFERENCE_EYE_Y) / panelSlope
    val dockZ = maxOf(gripZ + DOCK_GAP, floorZ).coerceIn(-0.82f, -DOCK_NEAR)
    val dockY = (REFERENCE_EYE_Y + panelSlope * dockZ).coerceAtLeast(DOCK_MIN_Y)
    val captionZ = maxOf(dockZ, captionFrontZ + CAPTION_GAP).coerceAtMost(-PANEL_NEAR)
    val captionY = REFERENCE_EYE_Y + (dockY - REFERENCE_EYE_Y) * captionZ / dockZ
    return PanelLayout(
        Vec3(desk.x, dockY, dockZ), minOf(1f, -dockZ * PANEL_HEIGHT_SLOPE / dockHeight),
        Vec3(desk.x, captionY, captionZ), minOf(1f, -captionZ * PANEL_HEIGHT_SLOPE / captionHeight),
    )
}

/** Positive axial motion pulls towards the reference eye. Direct input stays one-to-one. */
internal fun computeGazePullDelta(orbRoot: Vec3, delta: Vec3, remote: Boolean): Vec3 {
    if (!remote) return delta
    val toEye = EYE_LOCAL - orbRoot
    val distance = toEye.length()
    if (distance <= 0.00001f) return delta
    val ray = toEye * (1f / distance)
    val axial = delta.dot(ray)
    val pull = if (axial > 0f && distance > 0.46f) {
        minOf(2.5f * axial, distance - 0.38f)
    } else axial
    return ray * pull + (delta - ray * axial) * 1.15f
}

/** Apply the eye exclusion sphere after local bounds so clipping an axis can't undo clearance. */
internal fun clampOrbPosition(local: Vec3, desk: Vec3, scale: Float): Vec3 {
    val x = local.x.coerceIn(-0.75f, 0.75f)
    val y = local.y.coerceIn(0.042f, 0.70f)
    val dx = desk.x + x * scale
    val dy = desk.y + y * scale - REFERENCE_EYE_Y
    val radiusSquared = FACE_RADIUS * FACE_RADIUS - dx * dx - dy * dy
    val maxZ = if (radiusSquared > 0f) {
        minOf(0.88f, (-sqrt(radiusSquared) - desk.z) / scale)
    } else 0.88f
    return Vec3(x, y, local.z.coerceIn(-0.46f, maxZ))
}

/** Cumulative displacement of one tug. Differences between samples preserve live hand steering. */
internal fun computeSummonGlide(distance: Float, elapsed: Float): Float {
    val t = (elapsed / SUMMON_SECONDS).coerceIn(0f, 1f)
    return minOf(0.18f, (distance - 0.46f).coerceAtLeast(0f)) * t * t * (3f - 2f * t)
}

internal class SummonTug {
    private var pull = 0f
    private var startDistance = 0f
    private var elapsed = 0f
    val active get() = startDistance > 0f && elapsed < SUMMON_SECONDS

    fun observe(orbRoot: Vec3, rawDelta: Vec3) {
        if (startDistance > 0f) return
        val toEye = EYE_LOCAL - orbRoot
        val distance = toEye.length()
        if (distance <= 0.00001f) return
        pull += (rawDelta.dot(toEye) / distance).coerceAtLeast(0f)
        if (distance > 0.62f && pull >= 0.015f) startDistance = distance
    }

    fun step(orbRoot: Vec3, dt: Float): Vec3? {
        if (!active) return null
        val before = computeSummonGlide(startDistance, elapsed)
        elapsed += dt
        val toEye = EYE_LOCAL - orbRoot
        val distance = toEye.length()
        val advance = minOf(computeSummonGlide(startDistance, elapsed) - before, distance - 0.46f)
        return if (advance > 0f) toEye * (advance / distance) else null
    }
}
