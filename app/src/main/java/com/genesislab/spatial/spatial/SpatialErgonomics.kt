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
internal const val RECYCLE_MOUTH_RADIUS = 0.105f
internal const val RECYCLE_MOUTH_MIN_DY = -0.04f
internal const val RECYCLE_MOUTH_MAX_DY = 0.13f
internal const val RECYCLE_ARM_DWELL_SECONDS = 0.22f
internal val RECYCLE_BIN_LOCAL_VEC = Vec3(0.62f, -0.08f, 0.18f)
internal const val PINCH_SCORE_DIFF_THRESHOLD = 0.15f
internal const val SOLID_DISC_RADIUS = 0.36f
internal const val ORB_MIN_LOCAL_Y_OUTSIDE = -0.06f
internal const val ORB_MIN_LOCAL_Y_DISC = 0.042f
internal const val ORB_MAX_LOCAL_Y = 0.52f
internal const val ORB_MAX_ROOT_Z = -0.20f
internal const val ORB_MAX_ROOT_X = 0.85f
internal const val GAZE_FALLBACK_GLIDE_SECONDS = 0.18f
internal const val GAZE_HAND_REEL_RATE = 12f
internal const val GAZE_HAND_REEL_MAX_SECONDS = 0.55f
internal const val GAZE_HAND_ARRIVE_RADIUS = 0.05f
internal const val GAZE_HAND_FORWARD_OFFSET = 0.15f
internal const val GAZE_HAND_HORIZONTAL_GAIN = 1.15f
internal const val REMOTE_RAY_SPIKE_LIMIT = 0.14f
internal const val REMOTE_RAY_MAX_STEP = 0.05f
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
// Accepts any live head pose including head-level tracking origin (y ~ 0 m) for relative hand math.
internal fun validRawHeadPose(
    x: Float, y: Float, z: Float, qx: Float, qy: Float, qz: Float, qw: Float,
): Boolean = x.isFinite() && y.isFinite() && z.isFinite() &&
    qx.isFinite() && qy.isFinite() && qz.isFinite() && qw.isFinite() &&
    ((x != 0f || y != 0f || z != 0f) || (qx != 0f || qy != 0f || qz != 0f))

internal fun validHeadPose(
    x: Float, y: Float, z: Float, qx: Float, qy: Float, qz: Float, qw: Float,
): Boolean = x.isFinite() && y.isFinite() && z.isFinite() &&
    qx.isFinite() && qy.isFinite() && qz.isFinite() && qw.isFinite() &&
    y in -2.5f..3.0f && ((x != 0f || y != 0f || z != 0f) || (qx != 0f || qy != 0f || qz != 0f))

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

/**
 * Convert a HandTrackingProvider position into genesis_root-local metres purely via shared
 * TrackingDataSource head-relative delta. 100% invariant to floor-origin vs head-origin offsets.
 */
internal fun trackingHandToRootLocal(
    handTrackingPos: Vec3,
    headTrackingPos: Vec3?,
    anchorYawRad: Float,
): Vec3? {
    if (headTrackingPos == null || !handTrackingPos.finite() || !headTrackingPos.finite()) return null
    return EYE_LOCAL + rotateInverseYaw(handTrackingPos - headTrackingPos, anchorYawRad)
}

/**
 * Guard remote (GazePinch / RayBasedPinch) pointer deltas after fallback glide settles:
 * rejects single-event floor ray-slip spikes (> 14 cm) and caps per-event step to 5 cm.
 */
internal fun filterRemotePointerDelta(stageDelta: Vec3, rootDelta: Vec3): Vec3? {
    if (!stageDelta.finite() || !rootDelta.finite()) return null
    if (stageDelta.dot(stageDelta) > REMOTE_RAY_SPIKE_LIMIT * REMOTE_RAY_SPIKE_LIMIT) return null
    val clampedY = rootDelta.y.coerceIn(-REMOTE_RAY_MAX_STEP, REMOTE_RAY_MAX_STEP)
    val candidate = Vec3(rootDelta.x, clampedY, rootDelta.z)
    val len = candidate.length()
    return if (len > REMOTE_RAY_MAX_STEP) candidate * (REMOTE_RAY_MAX_STEP / len) else candidate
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

internal fun carouselSlotLocal(slot: Int, angleRad: Float = 0f): Vec3 {
    val a = angleRad + slot * (TAU / 8f)
    return Vec3(CAROUSEL_RADIUS * sin(a), CAROUSEL_Y, CAROUSEL_RADIUS * cos(a))
}

internal fun isOverRecycleMouth(x: Float, y: Float, z: Float): Boolean {
    val dy = y - RECYCLE_BIN_LOCAL_VEC.y
    if (dy !in RECYCLE_MOUTH_MIN_DY..RECYCLE_MOUTH_MAX_DY) return false
    return hypot(x - RECYCLE_BIN_LOCAL_VEC.x, z - RECYCLE_BIN_LOCAL_VEC.z) <= RECYCLE_MOUTH_RADIUS
}

internal fun isOverRecycleMouth(orbLocal: Vec3): Boolean =
    isOverRecycleMouth(orbLocal.x, orbLocal.y, orbLocal.z)

internal fun isRecycleArmed(dwellSec: Float, overMouth: Boolean, gazeSettled: Boolean): Boolean =
    overMouth && gazeSettled && dwellSec >= RECYCLE_ARM_DWELL_SECONDS

/** Returns -1 for LEFT, +1 for RIGHT, 0 for NONE. Uses >= 0.15 pinch differential, else orb's side. */
internal fun chooseGazeHandSide(
    leftPinch: Float,
    leftValid: Boolean,
    rightPinch: Float,
    rightValid: Boolean,
    orbRootX: Float,
): Int = when {
    leftValid && rightValid -> when {
        leftPinch - rightPinch >= PINCH_SCORE_DIFF_THRESHOLD -> -1
        rightPinch - leftPinch >= PINCH_SCORE_DIFF_THRESHOLD -> 1
        orbRootX < 0f -> -1
        else -> 1
    }
    rightValid -> 1
    leftValid -> -1
    else -> 0
}

/**
 * Clamp a dragged orb in desk-local metres with a hard workbench elevation floor so no orb can
 * ever drop to the floor: local.y >= 0.042 m over the solid micro-world island/rim disc
 * (r <= 0.36 m), local.y >= -0.06 m outside the disc (at most 6.6 cm below tabletop, clear above
 * handle & Dock), ceiling local.y <= 0.52 m, root.z <= -0.20 m, and 0.36 m eye exclusion sphere.
 */
internal fun clampOrbPosition(local: Vec3, desk: Vec3, scale: Float): Vec3 {
    val rx = (desk.x + local.x * scale).coerceIn(-ORB_MAX_ROOT_X, ORB_MAX_ROOT_X)
    val x = (rx - desk.x) / scale
    val maxZFront = (ORB_MAX_ROOT_Z - desk.z) / scale
    val minZ = minOf(-0.46f, maxZFront)
    var z = local.z.coerceIn(minZ, maxZFront)
    val minLocalY = if (hypot(x, z) <= SOLID_DISC_RADIUS) ORB_MIN_LOCAL_Y_DISC else ORB_MIN_LOCAL_Y_OUTSIDE
    var y = local.y.coerceIn(minLocalY, ORB_MAX_LOCAL_Y)
    fun applyFaceLimit() {
        val dy = desk.y + y * scale - REFERENCE_EYE_Y
        val radiusSquared = FACE_RADIUS * FACE_RADIUS - rx * rx - dy * dy
        if (radiusSquared > 0f) {
            val faceMaxZ = (-sqrt(radiusSquared) - desk.z) / scale
            if (z > faceMaxZ) z = faceMaxZ
        }
    }
    applyFaceLimit()
    if (hypot(x, z) <= SOLID_DISC_RADIUS && y < ORB_MIN_LOCAL_Y_DISC) {
        y = ORB_MIN_LOCAL_Y_DISC
        applyFaceLimit()
    }
    return Vec3(x, y, z)
}

internal data class GazeHandTarget(val target: Vec3, val fromTrackedHand: Boolean)

internal fun isValidTrackedHandRoot(handRoot: Vec3?): Boolean {
    if (handRoot == null || !handRoot.finite()) return false
    if (handRoot.x == 0f && handRoot.y == 0f && handRoot.z == 0f) return false
    if (handRoot.z !in -1.05f..0.05f) return false
    if (handRoot.y !in (EYE_LOCAL.y - 0.85f)..(EYE_LOCAL.y + 0.25f)) return false
    if (abs(handRoot.x) > 0.80f) return false
    val distToEye = (handRoot - EYE_LOCAL).length()
    return distToEye in 0.16f..1.10f
}

/**
 * Present a gaze-pulled orb ~15 cm horizontally ahead of the pinching fingers (XZ plane only,
 * NEVER projecting downward along lap pitch or backward from armrest hands) and clamp elevation
 * into the comfortable workbench-to-chest sightline band (>= deskY - 0.04 m).
 */
internal fun presentInFrontOfHand(handRoot: Vec3, deskY: Float = BASE_DESK_Y): Vec3 {
    val forwardZ = minOf(handRoot.z, -0.25f)
    val flatLen = hypot(handRoot.x, forwardZ)
    val flatForward = if (flatLen > 0.001f) Vec3(handRoot.x / flatLen, 0f, forwardZ / flatLen) else Vec3(0f, 0f, -1f)
    var rawX = handRoot.x + flatForward.x * GAZE_HAND_FORWARD_OFFSET
    var rawZ = minOf(handRoot.z + flatForward.z * GAZE_HAND_FORWARD_OFFSET, -0.28f)
    val horizDist = hypot(rawX, rawZ)
    if (horizDist < 0.001f) {
        rawX = 0f
        rawZ = -0.40f
    } else if (horizDist < 0.40f) {
        val k = 0.40f / horizDist
        rawX *= k
        rawZ *= k
    } else if (horizDist > 0.88f) {
        val k = 0.88f / horizDist
        rawX *= k
        rawZ *= k
    }
    if (rawZ > -0.28f) rawZ = -0.28f
    val minSightY = maxOf(deskY - 0.04f, EYE_LOCAL.y - 0.36f)
    val maxSightY = maxOf(minSightY, minOf(deskY + 0.42f, EYE_LOCAL.y + 0.10f))
    val rawY = (handRoot.y + 0.04f).coerceIn(minSightY, maxSightY)
    return Vec3(rawX, rawY, rawZ)
}

/**
 * Resolve the root-local target for a promoted GazePinch / RayBasedPinch pull-to-hand.
 * Uses presentInFrontOfHand(handRoot, deskY) when inside the comfortable front cone, otherwise
 * falls back to a safe workbench/chest sightline zone (never EYE_LOCAL and never on the floor).
 */
internal fun resolveGazeHandTarget(
    handRoot: Vec3?,
    startOrbRoot: Vec3,
    deskY: Float = BASE_DESK_Y,
): GazeHandTarget {
    if (isValidTrackedHandRoot(handRoot)) {
        return GazeHandTarget(presentInFrontOfHand(checkNotNull(handRoot), deskY), fromTrackedHand = true)
    }
    val minFallbackY = maxOf(deskY - 0.04f, 0.95f)
    val fallback = Vec3(
        startOrbRoot.x.coerceIn(-0.18f, 0.18f),
        (EYE_LOCAL.y - 0.24f).coerceIn(minFallbackY, maxOf(minFallbackY, 1.48f)),
        GAZE_FALLBACK_Z,
    )
    return GazeHandTarget(fallback, fromTrackedHand = false)
}

/**
 * Drives a promoted GazePinch / RayBasedPinch grab:
 * - When a live tracked pinching hand is available: reels the orb smoothly to presentInFrontOfHand(hand, deskY)
 *   (1 - exp(-12 * dt), arrival <= 5 cm or 0.55 s), then follows live hand deltas (1.15x comfortable XZ gain,
 *   1:1 Y) so eye saccades never yank the held orb.
 * - When no tracked hand is available (emulator / permission denied / hand out of cameras):
 *   glides smoothly over 0.18 s to the safe chest sightline fallback zone while blocking floor ray-slip spikes.
 */
internal class GazePullMotion(
    startOrbRoot: Vec3,
    initialTarget: GazeHandTarget,
    private val initialDeskY: Float = BASE_DESK_Y,
) {
    private val fallbackStart = startOrbRoot
    private val fallbackTarget = initialTarget.target
    private var elapsed = 0f
    private var lastFallbackFraction = 0f
    private var everUsedTrackedHand = initialTarget.fromTrackedHand
    var usingTrackedHand: Boolean = initialTarget.fromTrackedHand
        private set
    private var arrivedAtHand = false
    private var lastHandRoot: Vec3? = null

    val isSettled: Boolean
        get() = if (usingTrackedHand) arrivedAtHand else (everUsedTrackedHand || lastFallbackFraction >= 1f)

    fun step(orbRoot: Vec3, liveHandRoot: Vec3?, dt: Float, deskY: Float = initialDeskY): Vec3? {
        if (dt <= 0f) return null
        if (isValidTrackedHandRoot(liveHandRoot)) {
            val hand = checkNotNull(liveHandRoot)
            val target = presentInFrontOfHand(hand, deskY)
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
            if (handDelta.dot(handDelta) <= 0f) return null
            return Vec3(
                handDelta.x * GAZE_HAND_HORIZONTAL_GAIN,
                handDelta.y,
                handDelta.z * GAZE_HAND_HORIZONTAL_GAIN,
            )
        }

        // No valid live hand pose: allow guarded pointer deltas; only run initial fallback glide if never tracked.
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
