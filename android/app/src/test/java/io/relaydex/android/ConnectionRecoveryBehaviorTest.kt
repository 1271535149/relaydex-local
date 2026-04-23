package io.relaydex.android

import io.relaydex.android.model.ConnectionStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionRecoveryBehaviorTest {
    @Test
    fun `transport errors are not promoted to blocking dialog`() {
        assertFalse(shouldPresentBlockingErrorDialog("Disconnected"))
        assertFalse(shouldPresentBlockingErrorDialog("Relay disconnected."))
        assertFalse(shouldPresentBlockingErrorDialog("Failed to process relay message."))
        assertFalse(shouldPresentBlockingErrorDialog("Secure session is not ready yet."))
        assertFalse(shouldPresentBlockingErrorDialog("The secure envelope could not be verified."))
        assertFalse(shouldPresentBlockingErrorDialog("StandaloneCoroutine was cancelled"))
    }

    @Test
    fun `user input errors still use blocking dialog`() {
        assertTrue(shouldPresentBlockingErrorDialog("Paste or scan the pairing payload first."))
        assertTrue(
            shouldPresentBlockingErrorDialog(
                "This thread is still running. Wait for the current turn to finish before sending another message."
            )
        )
    }

    @Test
    fun `auto reconnect only applies to foreground disconnected sessions with saved pairing`() {
        assertTrue(
            shouldAutoReconnect(
                connectionStatus = ConnectionStatus.DISCONNECTED,
                hasSavedPairing = true,
                manualDisconnectRequested = false,
                isAppInForeground = true,
            )
        )
        assertFalse(
            shouldAutoReconnect(
                connectionStatus = ConnectionStatus.RECONNECT_REQUIRED,
                hasSavedPairing = true,
                manualDisconnectRequested = false,
                isAppInForeground = true,
            )
        )
        assertFalse(
            shouldAutoReconnect(
                connectionStatus = ConnectionStatus.DISCONNECTED,
                hasSavedPairing = false,
                manualDisconnectRequested = false,
                isAppInForeground = true,
            )
        )
        assertFalse(
            shouldAutoReconnect(
                connectionStatus = ConnectionStatus.DISCONNECTED,
                hasSavedPairing = true,
                manualDisconnectRequested = true,
                isAppInForeground = true,
            )
        )
        assertFalse(
            shouldAutoReconnect(
                connectionStatus = ConnectionStatus.DISCONNECTED,
                hasSavedPairing = true,
                manualDisconnectRequested = false,
                isAppInForeground = false,
            )
        )
    }
}
