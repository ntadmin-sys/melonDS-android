package me.magnum.melonds.domain.model

/**
 * Configuration for local multiplayer.
 *
 * The DS local wireless mode is emulated by melonDS and the packets are exchanged
 * between emulator instances. [MultiplayerMode.LOCAL] connects instances running
 * in the same process, while [MultiplayerMode.LAN_HOST] and
 * [MultiplayerMode.LAN_CLIENT] connect devices over the local network.
 */
data class MultiplayerConfiguration(
    val mode: MultiplayerMode,
    val playerName: String,
    /**
     * Address of the host device. Only used by [MultiplayerMode.LAN_CLIENT].
     * This can be either an IP address or a hostname.
     */
    val hostAddress: String,
    val maxPlayers: Int,
) {
    companion object {
        fun default(): MultiplayerConfiguration {
            return MultiplayerConfiguration(
                mode = MultiplayerMode.DISABLED,
                playerName = "Player",
                hostAddress = "",
                maxPlayers = 4,
            )
        }
    }
}

enum class MultiplayerMode {
    DISABLED,
    LOCAL,
    LAN_HOST,
    LAN_CLIENT,
}
