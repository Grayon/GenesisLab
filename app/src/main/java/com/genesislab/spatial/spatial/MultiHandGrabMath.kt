package com.genesislab.spatial.spatial

internal const val MAGNET = 0.13f
internal const val STRONG = 0.085f
private const val CONTACT = 0.068f
internal const val DIRECT_GRAB_SLOP = 0.016f
internal const val REMOTE_GRAB_SLOP = 0.018f
internal const val REMOTE_HAND_PULL_SLOP = 0.014f
internal const val TAP_MAX_DURATION_MS = 340L
internal const val REMOTE_TAP_MAX_DURATION_MS = 180L
internal const val REMOTE_HOLD_PROMOTE_MS = 160L
internal const val RELEASE_COOLDOWN_MS = 180L

internal fun crossesGrabSlop(displacement: Vec3, remote: Boolean): Boolean {
    val slop = if (remote) REMOTE_GRAB_SLOP else DIRECT_GRAB_SLOP
    return displacement.dot(displacement) > slop * slop
}

internal fun crossesRemoteHandPull(downHandRoot: Vec3?, liveHandRoot: Vec3?): Boolean {
    if (downHandRoot == null || liveHandRoot == null || !downHandRoot.finite() || !liveHandRoot.finite()) return false
    val delta = liveHandRoot - downHandRoot
    return delta.dot(delta) >= REMOTE_HAND_PULL_SLOP * REMOTE_HAND_PULL_SLOP
}

internal fun isTapRelease(
    active: Boolean,
    sawPinch: Boolean,
    durationMs: Long,
    remote: Boolean = false,
): Boolean {
    val maxMs = if (remote) REMOTE_TAP_MAX_DURATION_MS else TAP_MAX_DURATION_MS
    return !active && sawPinch && durationMs in 1L..maxMs
}

internal fun shouldAutoPromoteRemoteHold(
    active: Boolean,
    sawPinch: Boolean,
    remote: Boolean,
    holdTargetEligible: Boolean,
    heldMs: Long,
): Boolean = !active && sawPinch && remote && holdTargetEligible && heldMs >= REMOTE_HOLD_PROMOTE_MS

internal fun isInReleaseCooldown(nowMs: Long, cooldownUntilMs: Long): Boolean =
    nowMs < cooldownUntilMs

/** Index by SDK pointer ID. Cache the two slots on transitions, never iterate a map per frame. */
internal class GrabHands<H : Any>(private val orbOf: (H) -> Any) {
    private val hands = LinkedHashMap<Long, H>(2)
    var first: H? = null
        private set
    var second: H? = null
        private set

    operator fun get(id: Long) = hands[id]

    fun holds(orb: Any) = first?.let(orbOf) === orb || second?.let(orbOf) === orb

    // The factory may spawn an orb. Check capacity before invoking it.
    fun acquire(id: Long, create: () -> H?): H? {
        if (hands.size == 2 || id in hands) return null
        val hand = create() ?: return null
        if (holds(orbOf(hand))) return null
        hands[id] = hand
        if (first == null) first = hand else second = hand
        return hand
    }

    fun release(id: Long): H? {
        val hand = hands.remove(id) ?: return null
        if (hand === first) first = second
        second = null
        return hand
    }
}

internal enum class PairAction { HOLD, LOCK, FUSE, RELEASE_ONE }

internal fun pairAction(distance: Float, releasing: Boolean): PairAction = when {
    distance < CONTACT || (releasing && distance < MAGNET) -> PairAction.FUSE
    releasing -> PairAction.RELEASE_ONE
    distance < MAGNET -> PairAction.LOCK
    else -> PairAction.HOLD
}
