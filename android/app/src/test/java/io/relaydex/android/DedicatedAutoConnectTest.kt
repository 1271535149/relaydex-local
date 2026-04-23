package io.relaydex.android

import org.junit.Assert.assertEquals
import org.junit.Test
import io.relaydex.android.model.PairingPayload
import io.relaydex.android.model.TrustedMacRecord
import io.relaydex.android.model.TrustedMacRegistry

class DedicatedAutoConnectTest {
    @Test
    fun `prefers built-in dedicated payload when dedicated mode is enabled`() {
        val action = decideDedicatedAutoConnect(
            hasSavedPairing = true,
            dedicatedEnabled = true,
            dedicatedPairingPayload = "{\"v\":2}"
        )

        assertEquals(AutoConnectAction.CONNECT_DEDICATED, action)
    }

    @Test
    fun `uses built-in payload on first launch when dedicated mode is enabled`() {
        val action = decideDedicatedAutoConnect(
            hasSavedPairing = false,
            dedicatedEnabled = true,
            dedicatedPairingPayload = "{\"v\":2}"
        )

        assertEquals(AutoConnectAction.CONNECT_DEDICATED, action)
    }

    @Test
    fun `skips auto connect when dedicated mode is disabled`() {
        val action = decideDedicatedAutoConnect(
            hasSavedPairing = false,
            dedicatedEnabled = false,
            dedicatedPairingPayload = "{\"v\":2}"
        )

        assertEquals(AutoConnectAction.NONE, action)
    }

    @Test
    fun `falls back to saved pairing when dedicated payload is blank`() {
        val action = decideDedicatedAutoConnect(
            hasSavedPairing = true,
            dedicatedEnabled = true,
            dedicatedPairingPayload = "   "
        )

        assertEquals(AutoConnectAction.RECONNECT_SAVED, action)
    }

    @Test
    fun `drops stale trusted mac when embedded pairing public key changes`() {
        val pairing = PairingPayload(
            version = 2,
            relay = "wss://relay.example/relay",
            sessionId = "session-1",
            macDeviceId = "mac-4",
            macIdentityPublicKey = "new-public-key",
            expiresAt = 1L,
        )
        val registry = TrustedMacRegistry(
            records = mapOf(
                "mac-4" to TrustedMacRecord(
                    macDeviceId = "mac-4",
                    macIdentityPublicKey = "old-public-key",
                    lastPairedAtEpochMs = 1L,
                )
            )
        )

        val reconciled = reconcileTrustedMacRegistry(registry, pairing)

        assertEquals(emptyMap<String, TrustedMacRecord>(), reconciled.records)
    }

    @Test
    fun `keeps trusted mac when embedded pairing still matches`() {
        val pairing = PairingPayload(
            version = 2,
            relay = "wss://relay.example/relay",
            sessionId = "session-1",
            macDeviceId = "mac-4",
            macIdentityPublicKey = "same-public-key",
            expiresAt = 1L,
        )
        val registry = TrustedMacRegistry(
            records = mapOf(
                "mac-4" to TrustedMacRecord(
                    macDeviceId = "mac-4",
                    macIdentityPublicKey = "same-public-key",
                    lastPairedAtEpochMs = 1L,
                )
            )
        )

        val reconciled = reconcileTrustedMacRegistry(registry, pairing)

        assertEquals(registry, reconciled)
    }

    @Test
    fun `dedicated connect clears cached trusted mac to force bootstrap`() {
        val pairing = PairingPayload(
            version = 2,
            relay = "wss://relay.example/relay",
            sessionId = "session-1",
            macDeviceId = "mac-4",
            macIdentityPublicKey = "same-public-key",
            expiresAt = 1L,
        )
        val registry = TrustedMacRegistry(
            records = mapOf(
                "mac-4" to TrustedMacRecord(
                    macDeviceId = "mac-4",
                    macIdentityPublicKey = "same-public-key",
                    lastPairedAtEpochMs = 1L,
                ),
                "mac-5" to TrustedMacRecord(
                    macDeviceId = "mac-5",
                    macIdentityPublicKey = "other-public-key",
                    lastPairedAtEpochMs = 2L,
                )
            )
        )

        val prepared = prepareTrustedMacRegistryForDedicatedConnect(registry, pairing)

        assertEquals(
            mapOf(
                "mac-5" to TrustedMacRecord(
                    macDeviceId = "mac-5",
                    macIdentityPublicKey = "other-public-key",
                    lastPairedAtEpochMs = 2L,
                )
            ),
            prepared.records
        )
    }
}
