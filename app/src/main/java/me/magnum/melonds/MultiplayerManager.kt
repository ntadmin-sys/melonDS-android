package me.magnum.melonds

/**
 * Exposes the local multiplayer session discovery to the settings UI.
 *
 * Sessions are announced over the local network and can be joined by another
 * device running melonDS. All the networking is performed by the native
 * multiplayer interface.
 */
object MultiplayerManager {
    data class Session(
        val name: String,
        val hostAddress: String,
        val players: Int,
        val maxPlayers: Int,
    )

    external fun startDiscovery(): Boolean
    external fun getDiscoveredSessions(): Array<String>
    external fun stopDiscovery()

    /**
     * Polls the discovered sessions. Must be called periodically while discovery
     * is active, as the native side processes incoming announcements on each call.
     */
    fun scanSessions(): List<Session> {
        return getDiscoveredSessions().mapNotNull { parseSession(it) }
    }

    private fun parseSession(rawSession: String): Session? {
        val fields = rawSession.split("|")
        if (fields.size < 4)
            return null

        return Session(
            name = fields[0].ifBlank { "melonDS" },
            hostAddress = fields[1],
            players = fields[2].toIntOrNull() ?: 0,
            maxPlayers = fields[3].toIntOrNull() ?: 0,
        )
    }
}
