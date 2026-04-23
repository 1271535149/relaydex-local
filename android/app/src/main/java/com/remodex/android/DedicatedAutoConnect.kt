package io.relaydex.android

import io.relaydex.android.model.PairingPayload
import io.relaydex.android.model.TrustedMacRegistry

data class DedicatedAutoConnectConfig(
    val enabled: Boolean,
    val pairingPayload: String,
)

enum class AutoConnectAction {
    NONE,
    RECONNECT_SAVED,
    CONNECT_DEDICATED,
}

fun dedicatedAutoConnectConfigFromBuildConfig(): DedicatedAutoConnectConfig {
    return DedicatedAutoConnectConfig(
        enabled = BuildConfig.DEDICATED_AUTO_CONNECT_ENABLED,
        pairingPayload = BuildConfig.DEDICATED_PAIRING_PAYLOAD.trim(),
    )
}

fun decideDedicatedAutoConnect(
    hasSavedPairing: Boolean,
    dedicatedEnabled: Boolean,
    dedicatedPairingPayload: String,
): AutoConnectAction {
    if (dedicatedEnabled && dedicatedPairingPayload.isNotBlank()) {
        return AutoConnectAction.CONNECT_DEDICATED
    }
    if (hasSavedPairing) {
        return AutoConnectAction.RECONNECT_SAVED
    }
    return AutoConnectAction.NONE
}

fun reconcileTrustedMacRegistry(
    registry: TrustedMacRegistry,
    pairing: PairingPayload,
): TrustedMacRegistry {
    val trustedMac = registry.records[pairing.macDeviceId] ?: return registry
    if (trustedMac.macIdentityPublicKey == pairing.macIdentityPublicKey) {
        return registry
    }
    return TrustedMacRegistry(records = registry.records - pairing.macDeviceId)
}

fun prepareTrustedMacRegistryForDedicatedConnect(
    registry: TrustedMacRegistry,
    pairing: PairingPayload,
): TrustedMacRegistry {
    if (!registry.records.containsKey(pairing.macDeviceId)) {
        return registry
    }
    return TrustedMacRegistry(records = registry.records - pairing.macDeviceId)
}
