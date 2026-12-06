package com.openminis.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [RootfsOnDemand] 的纯逻辑测试。
 * 只测下载决定和状态机，不做真实下载 / 解压 / 安装。
 */
class RootfsOnDemandTest {

    @Test
    fun `local rootfs present means use the cache`() {
        assertEquals(
            RootfsOnDemand.Decision.USE_CACHED,
            RootfsOnDemand.decide(
                localPresent = true,
                networkMetered = false,
                wifiOnly = false,
                userConfirmed = false,
            ),
        )
    }

    @Test
    fun `no local copy and no confirmation means do not download`() {
        assertEquals(
            RootfsOnDemand.Decision.WAIT_FOR_USER_CONFIRMATION,
            RootfsOnDemand.decide(
                localPresent = false,
                networkMetered = false,
                wifiOnly = false,
                userConfirmed = false,
            ),
        )
    }

    @Test
    fun `metered network with wifi-only waits for wifi`() {
        assertEquals(
            RootfsOnDemand.Decision.WAIT_FOR_WIFI,
            RootfsOnDemand.decide(
                localPresent = false,
                networkMetered = true,
                wifiOnly = true,
                userConfirmed = true,
            ),
        )
    }

    @Test
    fun `confirmed download on unmetered network starts`() {
        assertEquals(
            RootfsOnDemand.Decision.START_DOWNLOAD,
            RootfsOnDemand.decide(
                localPresent = false,
                networkMetered = false,
                wifiOnly = false,
                userConfirmed = true,
            ),
        )
    }

    @Test
    fun `happy path state machine reaches READY`() {
        var state = RootfsOnDemand.State.NOT_PRESENT
        state = RootfsOnDemand.transition(state, RootfsOnDemand.Event.DOWNLOAD_STARTED)
        assertEquals(RootfsOnDemand.State.DOWNLOADING, state)
        state = RootfsOnDemand.transition(state, RootfsOnDemand.Event.DOWNLOAD_SUCCEEDED)
        assertEquals(RootfsOnDemand.State.VERIFYING, state)
        state = RootfsOnDemand.transition(state, RootfsOnDemand.Event.VERIFY_SUCCEEDED)
        assertEquals(RootfsOnDemand.State.READY, state)
        assertTrue(RootfsOnDemand.canInstall(state))
    }

    @Test
    fun `verify failure never installs`() {
        var state = RootfsOnDemand.State.VERIFYING
        state = RootfsOnDemand.transition(state, RootfsOnDemand.Event.VERIFY_FAILED)
        assertEquals(RootfsOnDemand.State.FAILED, state)
        assertFalse(RootfsOnDemand.canInstall(state))
    }

    @Test
    fun `download failure goes to FAILED`() {
        val state = RootfsOnDemand.transition(
            RootfsOnDemand.State.DOWNLOADING,
            RootfsOnDemand.Event.DOWNLOAD_FAILED,
        )
        assertEquals(RootfsOnDemand.State.FAILED, state)
    }

    @Test
    fun `failure falls back to the cached offline version when one exists`() {
        assertEquals(
            RootfsOnDemand.Decision.USE_CACHED_OFFLINE,
            RootfsOnDemand.decideAfterFailure(hasCachedOfflineVersion = true),
        )
        assertEquals(
            RootfsOnDemand.Decision.WAIT_FOR_USER_CONFIRMATION,
            RootfsOnDemand.decideAfterFailure(hasCachedOfflineVersion = false),
        )
    }

    @Test
    fun `illegal transitions keep the current state`() {
        assertEquals(
            RootfsOnDemand.State.READY,
            RootfsOnDemand.transition(
                RootfsOnDemand.State.READY,
                RootfsOnDemand.Event.DOWNLOAD_STARTED,
            ),
        )
        assertEquals(
            RootfsOnDemand.State.NOT_PRESENT,
            RootfsOnDemand.transition(
                RootfsOnDemand.State.NOT_PRESENT,
                RootfsOnDemand.Event.VERIFY_SUCCEEDED,
            ),
        )
    }

    @Test
    fun `reset returns to NOT_PRESENT and busy states are reported`() {
        assertEquals(
            RootfsOnDemand.State.NOT_PRESENT,
            RootfsOnDemand.transition(RootfsOnDemand.State.FAILED, RootfsOnDemand.Event.RESET),
        )
        assertTrue(RootfsOnDemand.isBusy(RootfsOnDemand.State.DOWNLOADING))
        assertTrue(RootfsOnDemand.isBusy(RootfsOnDemand.State.VERIFYING))
        assertFalse(RootfsOnDemand.isBusy(RootfsOnDemand.State.READY))
    }
}
