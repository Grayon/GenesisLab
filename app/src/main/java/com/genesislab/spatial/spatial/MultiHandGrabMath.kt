package com.genesislab.spatial.spatial

internal const val MAGNET = 0.13f
internal const val STRONG = 0.085f
private const val CONTACT = 0.068f

internal fun crossesGrabSlop(displacement: Vec3, remote: Boolean): Boolean {
    val slop = if (remote) 0.010f else 0.014f
    return displacement.dot(displacement) > slop * slop
}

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
