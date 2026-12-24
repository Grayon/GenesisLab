package com.genesislab.spatial

import com.genesislab.spatial.spatial.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class SpatialErgonomicsTest {
    private val forward = Vec3(0f, 0f, -1f)
    private val origin = Vec3(0f, 0f, 0f)
    private val desk = Vec3(0f, BASE_DESK_Y, BASE_DESK_Z)
    private fun slope(y: Float, z: Float) = (REFERENCE_EYE_Y - y) / -z
    private fun radians(degrees: Int) = Math.toRadians(degrees.toDouble()).toFloat()
    private fun close(expected: Float, actual: Float) = assertEquals(expected, actual, 0.00001f)
    private fun close(expected: Vec3, actual: Vec3) {
        close(expected.x, actual.x)
        close(expected.y, actual.y)
        close(expected.z, actual.z)
    }

    @Test fun seatedAndStandingUseOnlyYawAndPreserveEyeRelativeHeight() {
        for (height in listOf(1.10f, 1.65f)) {
            for (degrees in listOf(0, 45, -90, 180)) {
                val yaw = radians(degrees)
                val head = Vec3(0.31f, height, -0.19f)
                val pose = validateAndAnchorHeadPose(head, 0f, sin(yaw / 2f), 0f, cos(yaw / 2f), true,
                    Vec3(-sin(yaw), 0f, -cos(yaw)))
                close(Vec3(0.31f, height - 1.65f, -0.19f), pose.rootPosition)
                close(height - 0.280f, pose.rootPosition.y + BASE_DESK_Y)
                // +pi and -pi describe the same heading.
                close(sin(yaw), sin(pose.yawRad))
                close(cos(yaw), cos(pose.yawRad))
            }
        }
        val vertical = sqrt(0.5f)
        close(0f, validateAndAnchorHeadPose(EYE_LOCAL, vertical, 0f, 0f, vertical, true, Vec3(0f, 1f, 0f)).yawRad)
    }

    @Test fun missingUntrustedAndInvalidSamplesKeepEmulatorOriginWhileAcceptingEyeOriginHeadsets() {
        close(origin, FALLBACK_ANCHOR.rootPosition)
        close(0f, FALLBACK_ANCHOR.yawRad)
        assertSame(FALLBACK_ANCHOR, validateAndAnchorHeadPose(Vec3(1f, 1f, 1f), 0f, 0f, 0f, 1f, false, forward))
        // Default uninitialized (0,0,0) + identity (0,0,0,1) emulator placeholder is rejected.
        assertSame(FALLBACK_ANCHOR, validateAndAnchorHeadPose(origin, 0f, 0f, 0f, 1f, true, forward))
        for (invalid in listOf(Vec3(0f, -2.501f, 0f), Vec3(0f, 3.001f, 0f),
            Vec3(Float.NaN, 1f, 0f), Vec3(0f, Float.NaN, 0f), Vec3(0f, 1f, Float.POSITIVE_INFINITY))) {
            assertSame(FALLBACK_ANCHOR, validateAndAnchorHeadPose(invalid, 0f, 0f, 0f, 1f, true, forward))
        }
        for (i in 0..3) {
            val q = floatArrayOf(0f, 0f, 0f, 1f)
            q[i] = Float.NaN
            assertSame(FALLBACK_ANCHOR, validateAndAnchorHeadPose(EYE_LOCAL, q[0], q[1], q[2], q[3], true, forward))
        }
        // Eye-origin headsets (head.y ~ 0m or negative seated offset, or origin with non-identity rotation) anchor cleanly!
        for (height in listOf(-2.5f, -0.35f, 0.02f, 1.10f, 3.0f)) {
            assertTrue("Expected validHeadPose for y=$height", validHeadPose(0f, height, 0f, 0f, 0f, 0f, 1f))
            val anchored = validateAndAnchorHeadPose(Vec3(0f, height, 0f), 0f, 0f, 0f, 1f, true, forward)
            close(height - 0.280f, anchored.rootPosition.y + BASE_DESK_Y)
        }
        assertTrue(validHeadPose(0f, 0f, 0f, 0f, 0.1f, 0f, 0.995f))
        assertFalse(validHeadPose(0f, 0f, 0f, 0f, 0f, 0f, 1f))
    }

    @Test fun inverseYawConvertsStageMotionToRootBeforeDeskScaling() {
        val delta = Vec3(1f, 2f, -3f)
        close(delta, rotateInverseYaw(delta, 0f))
        close(Vec3(3f, 2f, 1f), rotateInverseYaw(delta, radians(90)))
        close(Vec3(-3f, 2f, -1f), rotateInverseYaw(delta, radians(-90)))
        close(Vec3(-1f, 2f, 3f), rotateInverseYaw(delta, radians(180)))
        close(Vec3(-2f * sqrt(2f), 2f, sqrt(2f)), rotateInverseYaw(delta, radians(-135)))
    }

    @Test fun offsetsAreContinuousAndStopAtFaceClearance() {
        val fine = Vec3(0.017f, -0.032f, 0.023f)
        close(fine, clampDeskOffsets(fine.x, fine.y, fine.z))
        close(Vec3(-0.80f, -0.50f, -0.45f), clampDeskOffsets(-1f, -1f, -1f))
        val nearest = clampDeskOffsets(1f, 1f, 1f)
        close(Vec3(0.80f, 0.35f, 0.40f), nearest)
        assertTrue(BASE_DESK_Z + nearest.z <= -0.66f)
        close(-0.672f, BASE_DESK_Z + SLOT_FRONT * BASE_SCALE)
    }

    @Test fun magnifyingANearDeskKeepsTheEntireRestingOrbInFrontOfTheEyePlane() {
        for (step in 0..700) {
            val scale = 1.1f * (0.72f + step / 1000f)
            val z = BASE_DESK_Z + clampDeskOffsets(0f, 0f, 0.4f, scale).z
            assertTrue(z <= -0.66f)
            assertTrue(z + (0.48f + 0.075f) * scale <= 0.000001f)
        }
    }

    @Test fun defaultRimGripAndDockFitTheForward1920x1080View() {
        // Pico_Emulator_6_3, level camera. The bottom of the viewport is at slope 0.455.
        close(1.65f, REFERENCE_EYE_Y)
        close(1.10f, BASE_SCALE)
        assertTrue(desk.z > -1.24f)
        fun deskSlope(y: Float, z: Float) = slope(desk.y + y * BASE_SCALE, desk.z + z * BASE_SCALE)

        val rim = deskSlope(0f, 0.34f)
        val handle = deskSlope(HANDLE_Y, HANDLE_Z)
        // Bound both the bar and its round end caps at their most extreme projected corners.
        val handleTop = deskSlope(HANDLE_Y + HANDLE_CAP_RADIUS, HANDLE_Z - HANDLE_CAP_RADIUS)
        val handleBottom = deskSlope(HANDLE_Y - HANDLE_CAP_RADIUS, HANDLE_Z + HANDLE_CAP_RADIUS)
        val hitBottom = deskSlope(HANDLE_Y - HANDLE_HIT_HEIGHT / 2f, HANDLE_Z + HANDLE_HIT_DEPTH / 2f)
        assertTrue("rim slope $rim", rim <= 0.37f)
        assertTrue("handle touches rim", handleTop > rim)
        assertTrue("handle slope $handle", handle <= 0.385f)
        assertTrue("handle bottom slope $handleBottom", handleBottom <= 0.39f)

        val dockHeight = 0.104f
        val layout = computeDockAndCaptionLayout(desk, BASE_SCALE, dockHeight, 0.084f)
        val dock = layout.dock
        val halfHeight = dockHeight * layout.dockScale / 2f
        val dockTop = slope(dock.y + halfHeight, dock.z)
        val dockCenter = slope(dock.y, dock.z)
        val dockBottom = slope(dock.y - halfHeight, dock.z)
        assertTrue("Dock overlaps handle", dockTop > handleBottom)
        assertTrue("Dock overlaps grab target", dockTop > hitBottom)
        assertTrue("Dock center slope $dockCenter", dockCenter <= 0.425f)
        assertTrue("Dock bottom slope $dockBottom", dockBottom <= 0.450f)
        val halfWidth = halfHeight * (820f / 104f) // HomeStage Dock aspect ratio
        val horizontalLimit = 0.455f * 1920 / 1080
        assertTrue("Dock clips horizontally", (abs(dock.x) + halfWidth) / -dock.z < horizontalLimit)
    }

    @Test fun panelsFollowAllAxesAndFitAtTheScaleAndOffsetExtremes() {
        val dockHeight = 0.10f
        val captionHeight = 0.08f
        for (x in listOf(-0.8f, 0f, 0.8f)) for (y in listOf(-0.50f, 0f, 0.35f))
            for (z in listOf(-0.45f, 0f, 0.4f)) for (scale in listOf(0.792f, 1.10f, 1.562f)) {
                val p = desk + clampDeskOffsets(x, y, z, scale)
                val layout = computeDockAndCaptionLayout(p, scale, dockHeight, captionHeight, p.z + 0.55f * scale)
                close(x, layout.dock.x)
                close(x, layout.caption.x)
                assertTrue(layout.dock.z in -0.82f..-0.34f)
                val gripZ = p.z + (HANDLE_Z + HANDLE_HIT_DEPTH / 2f) * scale
                val gripY = p.y + (HANDLE_Y - HANDLE_HIT_HEIGHT / 2f) * scale
                val dockTop = layout.dock.y + layout.dockScale * dockHeight / 2f
                assertTrue(layout.dock.z > gripZ)
                assertTrue(slope(dockTop, layout.dock.z) > slope(gripY, gripZ))
                assertTrue(layout.dock.z > p.z + 0.34f * scale)
                assertTrue(layout.dock.y in 0.88f..REFERENCE_EYE_Y)
                assertTrue(layout.caption.z in layout.dock.z..-PANEL_NEAR)
                close(slope(layout.dock.y, layout.dock.z), slope(layout.caption.y, layout.caption.z))
                assertTrue(layout.dockScale > 0f && layout.dockScale <= 1f)
                assertTrue(layout.captionScale > 0f && layout.captionScale <= 1f)
                assertTrue(layout.dockScale * dockHeight <= -layout.dock.z * 0.050f + 0.00001f)
                assertTrue(layout.captionScale * captionHeight <= -layout.caption.z * 0.050f + 0.00001f)
            }
        val base = computeDockAndCaptionLayout(desk, 1.1f, 0.08f, 0.09f, -0.50f)
        close(-0.7531f, base.dock.z)
        close(-0.488f, base.caption.z)
        val raised = computeDockAndCaptionLayout(desk.copy(y = desk.y + 0.05f), 1.1f, 0.08f, 0.09f, -0.50f)
        assertTrue(raised.dock.y > base.dock.y && raised.caption.y > base.caption.y)
        val closer = computeDockAndCaptionLayout(desk.copy(z = desk.z + 0.05f), 1.1f, 0.08f, 0.09f, -0.45f)
        close(base.dock.z + 0.05f, closer.dock.z)
        close(base.caption.z + 0.05f, closer.caption.z)
    }

    @Test fun onlyTwoDifferentHandsCanHoldTwoDifferentOrbs() {
        class Hand(val orb: Any)
        val hands = GrabHands<Hand> { it.orb }
        val left = Hand(Any())
        val right = Hand(Any())
        assertSame(left, hands.acquire(101L) { left })
        assertNull(hands.acquire(101L) { error("Repeated pointer must not spawn") })
        assertNull(hands.acquire(102L) { Hand(left.orb) })
        assertSame(right, hands.acquire(102L) { right })
        assertSame(left, hands.first)
        assertSame(right, hands.second)
        assertNull(hands.acquire(103L) { error("Third hand must not spawn") })
        assertSame(left, hands.release(101L))
        assertSame(right, hands[102L])
        assertSame(right, hands.first)
        assertNull(hands.second)
        assertFalse(hands.holds(left.orb))
        assertTrue(hands.holds(right.orb))
        assertSame(left, hands.acquire(101L) { left })
        assertSame(left, hands.release(101L))
        assertSame(right, hands.first)
        assertNull(hands.release(101L))
        assertSame(right, hands.release(102L))
        assertNull(hands.first)
    }

    @Test fun contactIsImmediateAndOnlyMagnetizedReleaseFuses() {
        assertEquals(PairAction.FUSE, pairAction(0.0679f, false))
        assertEquals(PairAction.LOCK, pairAction(0.068f, false))
        assertEquals(PairAction.LOCK, pairAction(0.1299f, false))
        assertEquals(PairAction.FUSE, pairAction(0.1299f, true))
        assertEquals(PairAction.HOLD, pairAction(0.13f, false))
        assertEquals(PairAction.RELEASE_ONE, pairAction(0.13f, true))
        assertEquals(PairAction.RELEASE_ONE, pairAction(0.20f, true))
    }

    @Test fun slopUsesTotalThreeDimensionalTravelAndStrictThresholds() {
        assertFalse(crossesGrabSlop(Vec3(0f, 0f, DIRECT_GRAB_SLOP), false))
        assertFalse(crossesGrabSlop(Vec3(-REMOTE_GRAB_SLOP, 0f, 0f), true))
        assertTrue(crossesGrabSlop(Vec3(0.012f, 0.012f, 0f), false))
        assertTrue(crossesGrabSlop(Vec3(0f, 0f, 0.019f), true))
        assertFalse(crossesGrabSlop(Vec3(0f, 0f, 0.017f), true))
        assertTrue(crossesGrabSlop(Vec3(0.011f, 0.011f, 0.011f), true))
    }

    @Test fun viewPixelDeltaNegatesYAndZIntoRightHandedStageMeters() {
        // ViewCoordinateSpace.Local: +X right, +Y down, +Z away -> stage +X right, +Y up, +Z toward user.
        val pullForward = viewPxDeltaToStageMeters(0.05f, -0.04f, -0.10f)
        close(Vec3(0.05f, 0.04f, 0.10f), pullForward)
        val pushAway = viewPxDeltaToStageMeters(-0.02f, 0.03f, 0.08f)
        close(Vec3(-0.02f, -0.03f, -0.08f), pushAway)
        // With 90 deg yaw anchor, pulling toward user (+Z in rotated stage? check inverse yaw consistency).
        close(Vec3(-0.10f, 0.04f, 0.05f), rotateInverseYaw(pullForward, radians(90)))
    }

    @Test fun unifiedTapPokeGuardAndReleaseCooldownRules() {
        // Poke alone never sets sawPinch -> never triggers tap.
        assertFalse(isTapRelease(active = false, sawPinch = false, durationMs = 80L))
        // Clean Pinch tap within 1..340 ms fires tap; holding > 340 ms or active drag does not.
        assertTrue(isTapRelease(active = false, sawPinch = true, durationMs = 1L))
        assertTrue(isTapRelease(active = false, sawPinch = true, durationMs = 180L))
        assertTrue(isTapRelease(active = false, sawPinch = true, durationMs = TAP_MAX_DURATION_MS))
        assertFalse(isTapRelease(active = false, sawPinch = true, durationMs = 0L))
        assertFalse(isTapRelease(active = false, sawPinch = true, durationMs = TAP_MAX_DURATION_MS + 1L))
        assertFalse(isTapRelease(active = true, sawPinch = true, durationMs = 80L))

        // 180 ms release cooldown blocks immediate re-grab after release.
        val releasedAt = 5000L
        val cooldownUntil = releasedAt + RELEASE_COOLDOWN_MS
        assertTrue(isInReleaseCooldown(5000L, cooldownUntil))
        assertTrue(isInReleaseCooldown(5179L, cooldownUntil))
        assertFalse(isInReleaseCooldown(5180L, cooldownUntil))
    }

    @Test fun trackingHandToRootLocalIsOriginInvariantAcrossStandingSeatedAndHeadOrigin() {
        val relOffset = Vec3(0.16f, -0.30f, -0.38f)
        for (headY in listOf(1.65f, 1.08f, 0.02f, -0.35f)) {
            val head = Vec3(0.12f, headY, -0.05f)
            val hand = head + relOffset
            val mapped = checkNotNull(trackingHandToRootLocal(hand, head, 0f))
            close(Vec3(0.16f, 1.35f, -0.38f), mapped)
            assertTrue(isValidTrackedHandRoot(mapped))
            assertTrue(validRawHeadPose(head.x, head.y, head.z, 0f, 0f, 0f, 1f))
        }
        // Yaw rotation maps world-space head-to-hand offset cleanly into genesis_root axes.
        val yaw = radians(90)
        val rotatedHead = Vec3(0f, 0.02f, 0f)
        val rotatedHand = Vec3(-0.38f, -0.28f, -0.16f) // 38 cm forward along -X, 16 cm right along -Z when facing -X (yaw +90)
        val mappedYaw = checkNotNull(trackingHandToRootLocal(rotatedHand, rotatedHead, yaw))
        close(Vec3(0.16f, 1.35f, -0.38f), mappedYaw)
        assertNull(trackingHandToRootLocal(Vec3(0f, 1f, -0.4f), null, 0f))
    }

    @Test fun resolveGazeHandTargetPresentsHorizontallyAtSightlineAndProtectsSeatedLapPinch() {
        val startOrb = Vec3(0.30f, 1.35f, -0.95f)
        // Normal hand inside front cone: presented ~15 cm horizontally ahead at comfortable sightline.
        val validHand = Vec3(0.18f, 1.32f, -0.45f)
        val presented = presentInFrontOfHand(validHand, desk.y)
        val resolved = resolveGazeHandTarget(validHand, startOrb, desk.y)
        assertTrue(resolved.fromTrackedHand)
        close(presented, resolved.target)
        val horizOffset = sqrt((presented.x - validHand.x) * (presented.x - validHand.x) +
            (presented.z - validHand.z) * (presented.z - validHand.z))
        assertTrue("Expected ~15 cm horizontal hand-front offset, got $horizOffset", horizOffset in 0.14f..0.16f)
        assertTrue("Expected target >= deskY - 0.04 m", presented.y >= desk.y - 0.04f - 0.0001f)
        assertTrue("Expected horizontal eye distance >= 0.40 m", sqrt(presented.x * presented.x + presented.z * presented.z) >= 0.3999f)

        // Seated lap pinch (65 cm below head): presents horizontally ahead at >= desk.y - 0.04 m (1.33 m), NEVER plunging down!
        val lapHead = Vec3(0f, 1.08f, 0f)
        val lapHand = lapHead + Vec3(0.16f, -0.65f, -0.34f)
        val lapRoot = checkNotNull(trackingHandToRootLocal(lapHand, lapHead, 0f))
        assertTrue(isValidTrackedHandRoot(lapRoot))
        val lapResolved = resolveGazeHandTarget(lapRoot, startOrb, desk.y)
        assertTrue(lapResolved.fromTrackedHand)
        assertTrue("Seated lap pinch must stay >= desk.y - 0.04f (1.33f), got ${lapResolved.target.y}",
            lapResolved.target.y >= desk.y - 0.04f - 0.0001f)
        assertTrue("Seated lap pinch must project horizontally forward", lapResolved.target.z < lapRoot.z)

        // Very close valid hand still enforces >= 0.40 m horizontal eye clearance and z <= -0.28 m.
        val closeHand = Vec3(0.05f, 1.48f, -0.20f)
        assertTrue(isValidTrackedHandRoot(closeHand))
        val closePresented = presentInFrontOfHand(closeHand, desk.y)
        assertTrue(sqrt(closePresented.x * closePresented.x + closePresented.z * closePresented.z) >= 0.3999f)
        assertTrue(closePresented.z <= -0.28f + 0.0001f)

        // Armrest hand slightly behind/beside head (z = +0.02, y = 1.05) is accepted and projects FORWARD (-Z), never behind user!
        val armrestHand = Vec3(0.32f, 1.05f, 0.02f)
        assertTrue(isValidTrackedHandRoot(armrestHand))
        val armrestPresented = presentInFrontOfHand(armrestHand, desk.y)
        assertTrue("Armrest hand must project forward z <= -0.28f, got ${armrestPresented.z}", armrestPresented.z <= -0.28f + 0.0001f)
        assertTrue("Armrest hand must stay at tabletop sightline >= 1.33f, got ${armrestPresented.y}", armrestPresented.y >= desk.y - 0.04f - 0.0001f)

        // Null / zero / too-far-behind / too-close-to-eye / too-far / out-of-cone hands all fall back safely.
        val invalidHands = listOf(
            null,
            origin,
            Vec3(0f, REFERENCE_EYE_Y, 0f),        // EYE_LOCAL
            Vec3(0f, 1.40f, 0.10f),               // behind user (z > +0.05f)
            Vec3(0f, 1.63f, -0.15f),              // distance to EYE_LOCAL < 0.16m
            Vec3(0f, 1.40f, -1.06f),              // z < -1.05f
            Vec3(0.82f, 1.40f, -0.45f),           // |x| > 0.80f
            Vec3(0f, 0.78f, -0.45f),              // y < EYE_LOCAL.y - 0.85f
            Vec3(0f, 1.92f, -0.45f),              // y > EYE_LOCAL.y + 0.25f
            Vec3(0.75f, 0.95f, -0.95f),           // distToEye > 1.10m
            Vec3(Float.NaN, 1.40f, -0.45f),
        )
        for (bad in invalidHands) {
            val fb = resolveGazeHandTarget(bad, startOrb, desk.y)
            assertFalse("Expected fallback for $bad", fb.fromTrackedHand)
            close(Vec3(0.18f, 1.41f, GAZE_FALLBACK_Z), fb.target)
            assertTrue(fb.target.z <= -0.20f)
            assertTrue(fb.target.y >= desk.y - 0.04f)
            assertTrue((fb.target - EYE_LOCAL).length() >= 0.36f)
        }

        // Pinch-score disambiguation: >= 0.15 differential wins; near-tie (< 0.15) prefers orb's side.
        assertEquals(-1, chooseGazeHandSide(0.88f, true, 0.65f, true, orbRootX = 0.25f))
        assertEquals(1, chooseGazeHandSide(0.60f, true, 0.82f, true, orbRootX = -0.25f))
        assertEquals(-1, chooseGazeHandSide(0.76f, true, 0.70f, true, orbRootX = -0.20f))
        assertEquals(1, chooseGazeHandSide(0.76f, true, 0.70f, true, orbRootX = 0.20f))
        assertEquals(1, chooseGazeHandSide(0.90f, false, 0.60f, true, orbRootX = -0.20f))
        assertEquals(0, chooseGazeHandSide(0.90f, false, 0.90f, false, orbRootX = 0f))
    }

    @Test fun gazePullMotionReelsToInFrontOfHandThenFollowsWithComfortableHorizontalGain() {
        val startOrb = Vec3(-0.20f, 1.36f, -1.00f)
        var hand = Vec3(0.16f, 1.34f, -0.46f)
        val expectedPresented = presentInFrontOfHand(hand, desk.y)
        val initial = resolveGazeHandTarget(hand, startOrb, desk.y)
        assertTrue(initial.fromTrackedHand)
        close(expectedPresented, initial.target)
        val motion = GazePullMotion(startOrb, initial, desk.y)
        assertTrue(motion.usingTrackedHand)
        assertFalse(motion.isSettled)

        var orb = startOrb
        // Reel toward presentInFrontOfHand(hand) over ~0.3s
        repeat(15) {
            motion.step(orb, hand, 0.02f, desk.y)?.let { orb += it }
        }
        assertTrue("Orb should arrive near presented target, dist=${(expectedPresented - orb).length()}",
            (expectedPresented - orb).length() <= GAZE_HAND_ARRIVE_RADIUS + 0.01f)

        // Ensure arrival settles within arrive radius and then follows hand deltas (1.15x XZ, 1:1 Y).
        repeat(20) {
            motion.step(orb, hand, 0.02f, desk.y)?.let { orb += it }
        }
        assertTrue(motion.isSettled)
        assertTrue("Orb should settle within arrive radius of presented point, dist=${(expectedPresented - orb).length()}",
            (expectedPresented - orb).length() <= GAZE_HAND_ARRIVE_RADIUS + 0.001f)
        val before = orb
        hand = hand + Vec3(0.06f, -0.02f, 0.03f)
        val followDelta = checkNotNull(motion.step(orb, hand, 0.02f, desk.y))
        val expectedDelta = Vec3(0.06f * GAZE_HAND_HORIZONTAL_GAIN, -0.02f, 0.03f * GAZE_HAND_HORIZONTAL_GAIN)
        close(expectedDelta, followDelta)
        orb += followDelta
        close(before + expectedDelta, orb)

        // Brief hand tracking dropout mid-grab holds steady (no fallback jump) and resumes cleanly.
        assertNull(motion.step(orb, null, 0.02f, desk.y))
        assertFalse(motion.usingTrackedHand)
        assertTrue(motion.isSettled)
        assertNull(motion.step(orb, hand, 0.02f, desk.y))
        assertTrue(motion.usingTrackedHand)
        hand = hand + Vec3(-0.03f, 0.01f, 0f)
        close(Vec3(-0.03f * GAZE_HAND_HORIZONTAL_GAIN, 0.01f, 0f), checkNotNull(motion.step(orb, hand, 0.02f, desk.y)))
    }

    @Test fun gazePullFallbackGlidesSmoothlyToLowerChestIn180msAndBlocksRaySlipSpikes() {
        val startOrb = Vec3(-0.35f, 1.36f, -1.05f)
        val initial = resolveGazeHandTarget(null, startOrb, desk.y)
        assertFalse(initial.fromTrackedHand)
        val motion = GazePullMotion(startOrb, initial, desk.y)
        assertFalse(motion.usingTrackedHand)
        assertFalse(motion.isSettled)

        var orb = startOrb
        repeat(9) {
            motion.step(orb, null, 0.02f, desk.y)?.let { orb += it }
        }
        assertTrue(motion.isSettled)
        close(initial.target, orb)
        // After 0.18 s glide completes, no further automatic displacement occurs.
        assertNull(motion.step(orb, null, 0.02f, desk.y))

        // Ray-slip floor spike (> 14 cm) is rejected; gentle delta is clamped to <= 5 cm.
        assertNull(filterRemotePointerDelta(Vec3(0f, -0.80f, -0.20f), Vec3(0f, -0.80f, -0.20f)))
        val gentle = checkNotNull(filterRemotePointerDelta(Vec3(0.02f, -0.01f, 0.01f), Vec3(0.02f, -0.01f, 0.01f)))
        close(Vec3(0.02f, -0.01f, 0.01f), gentle)
        val capped = checkNotNull(filterRemotePointerDelta(Vec3(0.09f, -0.09f, 0f), Vec3(0.09f, -0.09f, 0f)))
        assertTrue(capped.length() <= REMOTE_RAY_MAX_STEP + 0.0001f)
    }

    @Test fun instantHandPullAnd160MsStationaryHoldPromoteWhileQuickGazeTapStaysTap() {
        // Quick gaze tap (< 160 ms) does not auto-promote and triggers tap on release (<= 180 ms).
        assertFalse(shouldAutoPromoteRemoteHold(active = false, sawPinch = true, remote = true, holdTargetEligible = true, heldMs = 159L))
        assertTrue(isTapRelease(active = false, sawPinch = true, durationMs = 140L, remote = true))
        assertTrue(isTapRelease(active = false, sawPinch = true, durationMs = REMOTE_TAP_MAX_DURATION_MS, remote = true))
        assertFalse(isTapRelease(active = false, sawPinch = true, durationMs = REMOTE_TAP_MAX_DURATION_MS + 1L, remote = true))

        // Stationary remote hold >= 160 ms on orb/emitter auto-promotes; never on world.core/moveHandle or DirectPinch.
        assertTrue(shouldAutoPromoteRemoteHold(active = false, sawPinch = true, remote = true, holdTargetEligible = true, heldMs = REMOTE_HOLD_PROMOTE_MS))
        assertFalse(shouldAutoPromoteRemoteHold(active = false, sawPinch = true, remote = true, holdTargetEligible = false, heldMs = 300L))
        assertFalse(shouldAutoPromoteRemoteHold(active = false, sawPinch = true, remote = false, holdTargetEligible = true, heldMs = 300L))
        assertFalse(shouldAutoPromoteRemoteHold(active = false, sawPinch = false, remote = true, holdTargetEligible = true, heldMs = 300L))
        assertFalse(shouldAutoPromoteRemoteHold(active = true, sawPinch = true, remote = true, holdTargetEligible = true, heldMs = 300L))

        // Instant hand-pull promotion triggers immediately when tracked hand moves >= 1.4 cm.
        val downHand = Vec3(0.18f, 1.32f, -0.46f)
        assertFalse(crossesRemoteHandPull(downHand, downHand + Vec3(0f, 0f, 0.013f)))
        assertTrue(crossesRemoteHandPull(downHand, downHand + Vec3(0f, 0f, 0.0141f)))
        assertTrue(crossesRemoteHandPull(downHand, downHand + Vec3(0.010f, 0f, 0.010f)))
        assertFalse(crossesRemoteHandPull(null, downHand))
    }

    @Test fun clampOrbPositionEnforcesWorkbenchFloorOutsideAndOverDiscPlusFaceClearance() {
        // Huge downward delta outside the 0.36 m solid disc NEVER drops below local.y = -0.06 m (no floor drop!).
        val floorDropOutside = clampOrbPosition(Vec3(0.20f, -1.5f, 0.55f), desk, BASE_SCALE)
        close(ORB_MIN_LOCAL_Y_OUTSIDE, floorDropOutside.y)
        assertTrue((desk + floorDropOutside * BASE_SCALE).y >= desk.y + ORB_MIN_LOCAL_Y_OUTSIDE * BASE_SCALE - 0.0001f)

        // Huge downward delta over the 0.36 m solid island/rim disc NEVER drops below local.y = 0.042 m.
        val floorDropOverDisc = clampOrbPosition(Vec3(0.15f, -1.5f, 0.12f), desk, BASE_SCALE)
        close(ORB_MIN_LOCAL_Y_DISC, floorDropOverDisc.y)
        close(0.15f, floorDropOverDisc.x)
        close(0.12f, floorDropOverDisc.z)

        // Close pull at tabletop height outside disc works even at 0.8x scale with pushed-back desk.
        val pushedBackDesk = Vec3(0f, BASE_DESK_Y, BASE_DESK_Z - 0.35f)
        val smallScale = BASE_SCALE * 0.8f
        val closeTableRoot = Vec3(0.14f, BASE_DESK_Y, -0.38f)
        val closeTableLocal = (closeTableRoot - pushedBackDesk) * (1f / smallScale)
        close(closeTableRoot, pushedBackDesk + clampOrbPosition(closeTableLocal, pushedBackDesk, smallScale) * smallScale)

        // Eye exclusion sphere and workbench ceiling / outer bounds survive scale, offsets, and large overshoot.
        for (scale in listOf(0.792f, 1.1f, 1.562f)) {
            val shifted = Vec3(0.21f, 1.25f, -0.66f)
            val local = Vec3(-0.21f / scale, 0.4f / scale, 2f)
            val limited = clampOrbPosition(local, shifted, scale)
            val root = shifted + limited * scale
            close(FACE_RADIUS, (root - EYE_LOCAL).length())
            assertTrue(root.z < 0f)
            val side = clampOrbPosition(Vec3(5f, 5f, 5f), shifted, scale)
            val sideRoot = shifted + side * scale
            close(Vec3(ORB_MAX_ROOT_X, shifted.y + ORB_MAX_LOCAL_Y * scale, ORB_MAX_ROOT_Z), sideRoot)
        }
    }

    @Test fun carouselGeometryAndRecycleVortexClearanceDwellAndViewportFit() {
        // 8 evenly spaced slots at CAROUSEL_RADIUS = 0.395 m: adjacent chord > 0.28 m > MAGNET (0.13 m).
        close(0.395f, CAROUSEL_RADIUS)
        val slots = List(8) { carouselSlotLocal(it, 0f) }
        for (i in slots.indices) {
            val a = slots[i]
            val b = slots[(i + 1) % slots.size]
            val chord = (b - a).length()
            assertTrue("Adjacent carousel chord $chord must exceed 0.28 m", chord > 0.28f)
            assertTrue("Adjacent carousel chord $chord must exceed MAGNET", chord > MAGNET)
            close(CAROUSEL_Y, a.y)
            // Recycle vortex has > 26 cm 3D clearance from every carousel slot!
            val distToBin = (a - RECYCLE_BIN_LOCAL_VEC).length()
            assertTrue("Carousel slot $i must clear recycle bin by > 26 cm, got $distToBin", distToBin > 0.26f)
            assertFalse("Orbiting slot $i must never enter recycle mouth", isOverRecycleMouth(a))
        }
        // Cylindrical mouth check: passing overhead at carousel height (y = 0.118m) NEVER captures,
        // while holding right over the vortex mouth (y = -0.06m, desktop floor) captures and requires 0.22s dwell + settled gaze.
        assertFalse(isOverRecycleMouth(Vec3(RECYCLE_BIN_LOCAL_VEC.x, CAROUSEL_Y, RECYCLE_BIN_LOCAL_VEC.z)))
        val overMouth = Vec3(RECYCLE_BIN_LOCAL_VEC.x, ORB_MIN_LOCAL_Y_OUTSIDE, RECYCLE_BIN_LOCAL_VEC.z)
        assertTrue(isOverRecycleMouth(overMouth))
        assertFalse(isOverRecycleMouth(Vec3(RECYCLE_BIN_LOCAL_VEC.x + RECYCLE_MOUTH_RADIUS + 0.01f, ORB_MIN_LOCAL_Y_OUTSIDE, RECYCLE_BIN_LOCAL_VEC.z)))
        assertFalse(isRecycleArmed(0.21f, overMouth = true, gazeSettled = true))
        assertFalse(isRecycleArmed(0.30f, overMouth = true, gazeSettled = false))
        assertFalse(isRecycleArmed(0.30f, overMouth = false, gazeSettled = true))
        assertTrue(isRecycleArmed(RECYCLE_ARM_DWELL_SECONDS, overMouth = true, gazeSettled = true))

        // Front carousel orb stays well above workbench_move_handle and inside SLOT_FRONT eye-clearance envelope.
        assertTrue(CAROUSEL_RADIUS < SLOT_FRONT)
        assertTrue(CAROUSEL_Y - HANDLE_Y >= 0.12f)

        // Recycle vortex clears both moveHandle and fits comfortably inside the 1920x1080 forward viewport.
        val handleVec = Vec3(0f, HANDLE_Y, HANDLE_Z)
        assertTrue((RECYCLE_BIN_LOCAL_VEC - handleVec).length() > 0.55f)
        val binRoot = desk + RECYCLE_BIN_LOCAL_VEC * BASE_SCALE
        assertTrue("Recycle bin root.x ${binRoot.x} must stay inside ORB_MAX_ROOT_X", binRoot.x < ORB_MAX_ROOT_X)
        val binDownSlope = slope(binRoot.y, binRoot.z)
        val binRightSlope = (binRoot.x + 0.078f * BASE_SCALE) / -binRoot.z
        val horizontalLimit = 0.455f * 1920f / 1080f
        assertTrue("Recycle bin vertical slope $binDownSlope clipped", binDownSlope in 0.05f..0.42f)
        assertTrue("Recycle bin horizontal slope $binRightSlope clipped", binRightSlope < horizontalLimit)
    }
}
