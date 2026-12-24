package com.genesislab.spatial.spatial

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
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
internal const val CAROUSEL_RADIUS = 0.395f
internal const val CAROUSEL_Y = 0.118f
internal const val CAROUSEL_TRACK_Y = 0.072f
internal const val RECYCLE_CAPTURE_RADIUS = 0.13f
internal val RECYCLE_BIN_LOCAL_VEC = Vec3(0.49f, 0.058f, 0.16f)
internal const val SOLID_DISC_RADIUS = 0.36f
internal const val ORB_MIN_ROOT_Y = REFERENCE_EYE_Y - 0.80f
internal const val ORB_MAX_ROOT_Y = REFERENCE_EYE_Y + 0.45f
internal const val ORB_MAX_ROOT_Z = -0.20f
internal const val ORB_MAX_ROOT_X = 0.85f
internal const val GAZE_FALLBACK_GLIDE_SECONDS = 0.18f
internal const val GAZE_HAND_REEL_RATE = 12f
internal const val GAZE_HAND_REEL_MAX_SECONDS = 0.55f
internal const val GAZE_HAND_ARRIVE_RADIUS = 0.05f
internal const val GAZE_HAND_FORWARD_OFFSET = 0.15f
internal const val GAZE_HAND_VERTICAL_LIFT = 0.02f
internal const val GAZE_HAND_MIN_EYE_DIST = 0.42f
internal const val GAZE_HAND_MAX_EYE_DIST = 0.96f
internal const val GAZE_FALLBACK_Z = -0.52f
internal const val FACE_RADIUS = 0.36f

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

/**
 * Pure-math fallback converting ViewCoordinateSpace.Local pixel-metre deltas into right-handed
 * stage metres (+X right, +Y up, +Z toward user / -Z away). On device prefer
 * SpatialViewContent.convertPosition(..., ViewCoordinateSpace.Local, localSpatialCoordinateSpace).
 */
internal fun viewPxDeltaToStageMeters(dxMeters: Float, dyMeters: Float, dzMeters: Float): Vec3 =
    Vec3(dxMeters, -dyMeters, -dzMeters)

internal fun rotateInverseYaw(delta: Vec3, yawRad: Float): Vec3 {
    val c = cos(yawRad)
    val s = sin(yawRad)
    return Vec3(c * delta.x - s * delta.z, delta.y, s * delta.x + c * delta.z)
}

/** Convert a world/stage-space point into root-local metres (pure JVM equivalent of root.convertPositionFrom). */
internal fun worldPointToRootLocal(worldPoint: Vec3, anchor: AnchorPose): Vec3 =
    rotateInverseYaw(worldPoint - anchor.rootPosition, anchor.yawRad)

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

internal fun carouselSlotLocal(slot: Int, angleRad: Float = 0f): Vec3 {
    val a = angleRad + slot * (TAU / 8f)
    return Vec3(CAROUSEL_RADIUS * sin(a), CAROUSEL_Y, CAROUSEL_RADIUS * cos(a))
}

/**
 * Clamp a dragged orb in desk-local metres while removing lower/depth air-walls outside the solid
 * workbench disc. Only enforces local.y >= 0.042f over the solid micro-world island/rim disc
 * (r <= 0.36 m); outside the disc allows natural seated lap/chest hand heights (root.y 0.85..2.10 m)
 * and close pull (root.z <= -0.20 m), still guarded by the 0.36 m eye exclusion sphere.
 */
internal fun clampOrbPosition(local: Vec3, desk: Vec3, scale: Float): Vec3 {
    val rx = (desk.x + local.x * scale).coerceIn(-ORB_MAX_ROOT_X, ORB_MAX_ROOT_X)
    val x = (rx - desk.x) / scale
    val maxZFront = (ORB_MAX_ROOT_Z - desk.z) / scale
    val minZ = minOf(-0.46f, maxZFront)
    var z = local.z.coerceIn(minZ, maxZFront)
    val ryBase = (desk.y + local.y * scale).coerceIn(ORB_MIN_ROOT_Y, ORB_MAX_ROOT_Y)
    var y = (ryBase - desk.y) / scale
    if (hypot(x, z) <= SOLID_DISC_RADIUS && y < 0.042f) {
        y = 0.042f
    }
    fun applyFaceLimit() {
        val dy = desk.y + y * scale - REFERENCE_EYE_Y
        val radiusSquared = FACE_RADIUS * FACE_RADIUS - rx * rx - dy * dy
        if (radiusSquared > 0f) {
            val faceMaxZ = (-sqrt(radiusSquared) - desk.z) / scale
            if (z > faceMaxZ) z = faceMaxZ
        }
    }
    applyFaceLimit()
    if (hypot(x, z) <= SOLID_DISC_RADIUS && y < 0.042f) {
        y = 0.042f
        applyFaceLimit()
    }
    return Vec3(x, y, z)
}

internal data class GazeHandTarget(val target: Vec3, val fromTrackedHand: Boolean)

internal fun isValidTrackedHandRoot(handRoot: Vec3?): Boolean {
    if (handRoot == null || !handRoot.finite()) return false
    if (handRoot.x == 0f && handRoot.y == 0f && handRoot.z == 0f) return false
    if (handRoot.z !in -0.98f..-0.16f) return false
    if (handRoot.y !in (EYE_LOCAL.y - 0.80f)..(EYE_LOCAL.y + 0.22f)) return false
    if (abs(handRoot.x) > 0.72f) return false
    return (handRoot - EYE_LOCAL).length() >= 0.18f
}

/**
 * Present a gaze-pulled orb ~15 cm in front of the pinching fingers (away from EYE_LOCAL) with a
 * gentle +2 cm vertical lift, keeping total distance from EYE_LOCAL in 0.42..0.96 m so passthrough
 * hands never occlude the 3D element model or living flame.
 */
internal fun presentInFrontOfHand(handRoot: Vec3): Vec3 {
    val toHand = handRoot - EYE_LOCAL
    val handLen = toHand.length()
    val handDir = if (handLen > 0.001f) toHand * (1f / handLen) else Vec3(0f, 0f, -1f)
    val flatLen = hypot(toHand.x, toHand.z)
    val flatForward = if (flatLen > 0.001f) Vec3(toHand.x / flatLen, 0f, toHand.z / flatLen) else Vec3(0f, 0f, -1f)
    val blended = handDir * 0.72f + flatForward * 0.28f
    val blendedLen = blended.length()
    val dir = if (blendedLen > 0.001f) blended * (1f / blendedLen) else Vec3(0f, 0f, -1f)
    val raw = Vec3(
        handRoot.x + dir.x * GAZE_HAND_FORWARD_OFFSET,
        handRoot.y + dir.y * GAZE_HAND_FORWARD_OFFSET + GAZE_HAND_VERTICAL_LIFT,
        handRoot.z + dir.z * GAZE_HAND_FORWARD_OFFSET,
    )
    val fromEye = raw - EYE_LOCAL
    val dist = fromEye.length()
    return when {
        dist < 0.001f -> Vec3(0f, EYE_LOCAL.y - 0.24f, -GAZE_HAND_MIN_EYE_DIST)
        dist < GAZE_HAND_MIN_EYE_DIST -> EYE_LOCAL + fromEye * (GAZE_HAND_MIN_EYE_DIST / dist)
        dist > GAZE_HAND_MAX_EYE_DIST -> EYE_LOCAL + fromEye * (GAZE_HAND_MAX_EYE_DIST / dist)
        else -> raw
    }
}

/**
 * Resolve the root-local target for a promoted GazePinch / RayBasedPinch pull-to-hand.
 * Uses presentInFrontOfHand(handRoot) when inside the comfortable front cone, otherwise
 * falls back to a safe lower-chest zone (never EYE_LOCAL and never behind the user).
 */
internal fun resolveGazeHandTarget(handRoot: Vec3?, startOrbRoot: Vec3): GazeHandTarget {
    if (isValidTrackedHandRoot(handRoot)) {
        return GazeHandTarget(presentInFrontOfHand(checkNotNull(handRoot)), fromTrackedHand = true)
    }
    val fallback = Vec3(
        startOrbRoot.x.coerceIn(-0.18f, 0.18f),
        (EYE_LOCAL.y - 0.24f).coerceIn(0.95f, 1.48f),
        GAZE_FALLBACK_Z,
    )
    return GazeHandTarget(fallback, fromTrackedHand = false)
}

/**
 * Drives a promoted GazePinch / RayBasedPinch grab:
 * - When a live tracked pinching hand is available: reels the orb smoothly to presentInFrontOfHand(hand)
 *   (1 - exp(-12 * dt), arrival <= 5 cm or 0.55 s), then follows live hand deltas 1:1 so
 *   eye saccades never yank the held orb.
 * - When no tracked hand is available (emulator / permission denied / hand out of cameras):
 *   glides smoothly over 0.18 s to the lower-chest fallback zone while preserving pointer deltas.
 */
internal class GazePullMotion(startOrbRoot: Vec3, initialTarget: GazeHandTarget) {
    private val fallbackStart = startOrbRoot
    private val fallbackTarget = initialTarget.target
    private var elapsed = 0f
    private var lastFallbackFraction = 0f
    private var everUsedTrackedHand = initialTarget.fromTrackedHand
    var usingTrackedHand: Boolean = initialTarget.fromTrackedHand
        private set
    private var arrivedAtHand = false
    private var lastHandRoot: Vec3? = null

    fun step(orbRoot: Vec3, liveHandRoot: Vec3?, dt: Float): Vec3? {
        if (dt <= 0f) return null
        if (isValidTrackedHandRoot(liveHandRoot)) {
            val hand = checkNotNull(liveHandRoot)
            val target = presentInFrontOfHand(hand)
            if (!usingTrackedHand) {
                usingTrackedHand = true
                if (!everUsedTrackedHand) {
                    everUsedTrackedHand = true
                    arrivedAtHand = false
                    elapsed = 0f
                }
                lastHandRoot = hand
            }
            if (!arrivedAtHand) {
                elapsed += dt
                val toTarget = target - orbRoot
                val dist = toTarget.length()
                val step = if (dist <= GAZE_HAND_ARRIVE_RADIUS || elapsed >= GAZE_HAND_REEL_MAX_SECONDS) {
                    arrivedAtHand = true
                    toTarget
                } else {
                    val alpha = 1f - exp(-GAZE_HAND_REEL_RATE * dt)
                    val move = toTarget * alpha
                    if ((target - (orbRoot + move)).length() <= GAZE_HAND_ARRIVE_RADIUS) arrivedAtHand = true
                    move
                }
                lastHandRoot = hand
                return if (step.dot(step) > 0f) step else null
            }
            val prev = lastHandRoot ?: hand
            lastHandRoot = hand
            val handDelta = hand - prev
            return if (handDelta.dot(handDelta) > 0f) handDelta else null
        }

        // No valid live hand pose: allow pointer deltas; only run initial fallback glide if never tracked.
        usingTrackedHand = false
        lastHandRoot = null
        if (everUsedTrackedHand || lastFallbackFraction >= 1f) return null
        elapsed += dt
        val u = (elapsed / GAZE_FALLBACK_GLIDE_SECONDS).coerceIn(0f, 1f)
        val fraction = u * u * (3f - 2f * u)
        val df = fraction - lastFallbackFraction
        lastFallbackFraction = fraction
        if (df <= 0f) return null
        return (fallbackTarget - fallbackStart) * df
    }
}
