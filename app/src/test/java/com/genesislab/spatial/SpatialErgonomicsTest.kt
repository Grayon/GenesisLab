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

    @Test fun missingUntrustedAndInvalidSamplesKeepEmulatorOrigin() {
        close(origin, FALLBACK_ANCHOR.rootPosition)
        close(0f, FALLBACK_ANCHOR.yawRad)
        assertSame(FALLBACK_ANCHOR, validateAndAnchorHeadPose(Vec3(1f, 1f, 1f), 0f, 0f, 0f, 1f, false, forward))
        for (invalid in listOf(origin, Vec3(0f, 0.449f, 0f), Vec3(0f, 2.301f, 0f),
            Vec3(Float.NaN, 1f, 0f), Vec3(0f, Float.NaN, 0f), Vec3(0f, 1f, Float.POSITIVE_INFINITY))) {
            assertSame(FALLBACK_ANCHOR, validateAndAnchorHeadPose(invalid, 0f, 1f, 0f, 0f, true, forward))
        }
        for (i in 0..3) {
            val q = floatArrayOf(0f, 0f, 0f, 1f)
            q[i] = Float.NaN
            assertSame(FALLBACK_ANCHOR, validateAndAnchorHeadPose(EYE_LOCAL, q[0], q[1], q[2], q[3], true, forward))
        }
        for (height in listOf(0.45f, 2.30f)) {
            assertTrue(validHeadPose(0f, height, 0f, 0f, 0f, 0f, 1f))
        }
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

    @Test fun resolveGazeHandTargetPresents15CmInFrontOfHandAndFallsBackToLowerChest() {
        val startOrb = Vec3(0.30f, 1.35f, -0.95f)
        // Valid hand inside widened front cone (-0.98..-0.16 Z, y in EYE-0.80..EYE+0.22, |x|<=0.72, >=18 cm from eye).
        val validHand = Vec3(0.18f, 1.32f, -0.45f)
        val presented = presentInFrontOfHand(validHand)
        val resolved = resolveGazeHandTarget(validHand, startOrb)
        assertTrue(resolved.fromTrackedHand)
        close(presented, resolved.target)
        // Target sits ~15 cm ahead of hand (away from eye) with +2 cm vertical lift and >= 0.42 m from EYE_LOCAL.
        val offsetDist = (presented - validHand).length()
        assertTrue("Expected ~15 cm hand-front presentation offset, got $offsetDist", offsetDist in 0.13f..0.18f)
        assertTrue("Expected target further from eye than hand", (presented - EYE_LOCAL).length() > (validHand - EYE_LOCAL).length())
        assertTrue("Expected target >= 0.42 m from eye", (presented - EYE_LOCAL).length() >= GAZE_HAND_MIN_EYE_DIST - 0.0001f)
        assertTrue("Expected target <= 0.96 m from eye", (presented - EYE_LOCAL).length() <= GAZE_HAND_MAX_EYE_DIST + 0.0001f)

        // Very close valid seated hand still keeps presented orb >= 0.42 m from EYE_LOCAL.
        val closeHand = Vec3(0.05f, 1.48f, -0.20f)
        assertTrue(isValidTrackedHandRoot(closeHand))
        val closePresented = presentInFrontOfHand(closeHand)
        assertTrue((closePresented - EYE_LOCAL).length() >= GAZE_HAND_MIN_EYE_DIST - 0.0001f)

        // Natural low seated lap/chest hand is accepted by widened isValidTrackedHandRoot.
        val lowSeatedHand = Vec3(-0.22f, 0.92f, -0.42f)
        assertTrue(isValidTrackedHandRoot(lowSeatedHand))
        assertTrue(resolveGazeHandTarget(lowSeatedHand, startOrb).fromTrackedHand)

        // Null / zero / behind-user / too-close-to-eye / too-far / out-of-cone hands all fall back safely.
        val invalidHands = listOf(
            null,
            origin,
            Vec3(0f, REFERENCE_EYE_Y, 0f),        // EYE_LOCAL
            Vec3(0f, 1.40f, 0.10f),               // behind user (+Z)
            Vec3(0f, 1.40f, -0.15f),              // z > -0.16f
            Vec3(0f, 1.63f, -0.17f),              // distance to EYE_LOCAL < 0.18m
            Vec3(0f, 1.40f, -0.99f),              // z < -0.98f
            Vec3(0.75f, 1.40f, -0.45f),           // |x| > 0.72f
            Vec3(0f, 0.80f, -0.45f),              // y < EYE_LOCAL.y - 0.80f
            Vec3(0f, 1.90f, -0.45f),              // y > EYE_LOCAL.y + 0.22f
            Vec3(Float.NaN, 1.40f, -0.45f),
        )
        for (bad in invalidHands) {
            val fb = resolveGazeHandTarget(bad, startOrb)
            assertFalse("Expected fallback for $bad", fb.fromTrackedHand)
            close(Vec3(0.18f, 1.41f, GAZE_FALLBACK_Z), fb.target)
            assertTrue(fb.target.z <= -0.20f)
            assertTrue(fb.target.y < EYE_LOCAL.y - 0.20f)
            assertTrue((fb.target - EYE_LOCAL).length() >= 0.36f)
        }
    }

    @Test fun gazePullMotionReelsToInFrontOfHandThenFollowsOneToOne() {
        val startOrb = Vec3(-0.20f, 1.36f, -1.00f)
        var hand = Vec3(0.16f, 1.34f, -0.46f)
        val expectedPresented = presentInFrontOfHand(hand)
        val initial = resolveGazeHandTarget(hand, startOrb)
        assertTrue(initial.fromTrackedHand)
        close(expectedPresented, initial.target)
        val motion = GazePullMotion(startOrb, initial)
        assertTrue(motion.usingTrackedHand)

        var orb = startOrb
        // Reel toward presentInFrontOfHand(hand) over ~0.3s
        repeat(15) {
            motion.step(orb, hand, 0.02f)?.let { orb += it }
        }
        assertTrue("Orb should arrive near presented target, dist=${(expectedPresented - orb).length()}",
            (expectedPresented - orb).length() <= GAZE_HAND_ARRIVE_RADIUS + 0.01f)

        // Ensure arrival finishes within arrive radius of presented point and then follows live hand deltas 1:1.
        repeat(20) {
            motion.step(orb, hand, 0.02f)?.let { orb += it }
        }
        assertTrue("Orb should settle within arrive radius of presented point, dist=${(expectedPresented - orb).length()}",
            (expectedPresented - orb).length() <= GAZE_HAND_ARRIVE_RADIUS + 0.001f)
        val before = orb
        hand = hand + Vec3(0.06f, -0.02f, 0.03f)
        val followDelta = checkNotNull(motion.step(orb, hand, 0.02f))
        close(Vec3(0.06f, -0.02f, 0.03f), followDelta)
        orb += followDelta
        close(before + Vec3(0.06f, -0.02f, 0.03f), orb)

        // Brief hand tracking dropout mid-grab holds steady (no fallback jump) and resumes cleanly.
        assertNull(motion.step(orb, null, 0.02f))
        assertFalse(motion.usingTrackedHand)
        assertNull(motion.step(orb, hand, 0.02f))
        assertTrue(motion.usingTrackedHand)
        hand = hand + Vec3(-0.03f, 0.01f, 0f)
        close(Vec3(-0.03f, 0.01f, 0f), checkNotNull(motion.step(orb, hand, 0.02f)))
    }

    @Test fun gazePullFallbackGlidesSmoothlyToLowerChestIn180ms() {
        val startOrb = Vec3(-0.35f, 1.36f, -1.05f)
        val initial = resolveGazeHandTarget(null, startOrb)
        assertFalse(initial.fromTrackedHand)
        val motion = GazePullMotion(startOrb, initial)
        assertFalse(motion.usingTrackedHand)

        var orb = startOrb
        repeat(9) {
            motion.step(orb, null, 0.02f)?.let { orb += it }
        }
        close(initial.target, orb)
        // After 0.18 s glide completes, no further automatic displacement occurs.
        assertNull(motion.step(orb, null, 0.02f))
    }

    @Test fun clampOrbPositionAllowsLowSeatedAndClosePullOutsideDiscWhileProtectingDiscAndFace() {
        // Outside 0.36 m solid island disc: low seated hand height (root.y = 1.15 m) & close pull (root.z = -0.38 m) pass without air-wall.
        val lowCloseRoot = Vec3(0.14f, 1.15f, -0.38f)
        val lowCloseLocal = (lowCloseRoot - desk) * (1f / BASE_SCALE)
        val clampedLowClose = clampOrbPosition(lowCloseLocal, desk, BASE_SCALE)
        val actualRoot = desk + clampedLowClose * BASE_SCALE
        close(lowCloseRoot, actualRoot)

        // Even at 0.8x scale with desk pushed back, close pull to root.z = -0.38 m & root.y = 1.15 m is unobstructed.
        val pushedBackDesk = Vec3(0f, BASE_DESK_Y, BASE_DESK_Z - 0.35f)
        val smallScale = BASE_SCALE * 0.8f
        val pushedLocal = (lowCloseRoot - pushedBackDesk) * (1f / smallScale)
        close(lowCloseRoot, pushedBackDesk + clampOrbPosition(pushedLocal, pushedBackDesk, smallScale) * smallScale)

        // Over the solid micro-world island/rim disc (r <= 0.36 m): local.y is clamped to >= 0.042 m.
        val overDisc = clampOrbPosition(Vec3(0.15f, -0.12f, 0.12f), desk, BASE_SCALE)
        close(0.042f, overDisc.y)
        close(0.15f, overDisc.x)
        close(0.12f, overDisc.z)

        // Eye exclusion sphere and root-space outer bounds survive scale, offsets, and large overshoot.
        for (scale in listOf(0.792f, 1.1f, 1.562f)) {
            val shifted = Vec3(0.21f, 1.25f, -0.66f)
            val local = Vec3(-0.21f / scale, 0.4f / scale, 2f)
            val limited = clampOrbPosition(local, shifted, scale)
            val root = shifted + limited * scale
            close(FACE_RADIUS, (root - EYE_LOCAL).length())
            assertTrue(root.z < 0f)
            val side = clampOrbPosition(Vec3(5f, 5f, 5f), shifted, scale)
            val sideRoot = shifted + side * scale
            close(Vec3(ORB_MAX_ROOT_X, ORB_MAX_ROOT_Y, ORB_MAX_ROOT_Z), sideRoot)
        }
    }

    @Test fun carouselGeometryAndRecycleVortexClearanceAndViewportFit() {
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
            // Never accidentally enters recycle capture radius while orbiting.
            val distToBin = (a - RECYCLE_BIN_LOCAL_VEC).length()
            assertTrue("Carousel slot $i too close to recycle bin: $distToBin", distToBin > RECYCLE_CAPTURE_RADIUS)
        }
        // Front carousel orb stays well above workbench_move_handle and inside SLOT_FRONT eye-clearance envelope.
        assertTrue(CAROUSEL_RADIUS < SLOT_FRONT)
        assertTrue(CAROUSEL_Y - HANDLE_Y >= 0.12f)

        // Recycle vortex clears both moveHandle and fits comfortably inside the 1920x1080 forward viewport.
        val handleVec = Vec3(0f, HANDLE_Y, HANDLE_Z)
        assertTrue((RECYCLE_BIN_LOCAL_VEC - handleVec).length() > 0.40f)
        val binRoot = desk + RECYCLE_BIN_LOCAL_VEC * BASE_SCALE
        val binDownSlope = slope(binRoot.y, binRoot.z)
        val binRightSlope = (binRoot.x + 0.078f * BASE_SCALE) / -binRoot.z
        val horizontalLimit = 0.455f * 1920f / 1080f
        assertTrue("Recycle bin vertical slope $binDownSlope clipped", binDownSlope in 0.05f..0.42f)
        assertTrue("Recycle bin horizontal slope $binRightSlope clipped", binRightSlope < horizontalLimit)
    }
}
