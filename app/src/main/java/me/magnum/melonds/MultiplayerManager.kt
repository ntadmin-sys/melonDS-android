package me.magnum.melonds

import android.content.Context
import android.net.wifi.WifiManager

/**
 * Exposes the local multiplayer session discovery to the settings UI.
 *
 * Sessions are announced over the local network and can be joined by another
 * device running melonDS. All the networking is performed by the native
 * multiplayer interface.
 *
 * Android filters broadcast traffic on Wi-Fi unless a multicast lock is held, so
 * one is acquired while discovery is active. Without it session announcements are
 * silently dropped by the Wi-Fi chipset on most devices.
 */
object MultiplayerManager {
    enum class SessionState {
        INACTIVE,
        HOST,
        CLIENT,
    }

    data class Session(
        val name: String,
        val hostAddress: String,
        val players: Int,
        val maxPlayers: Int,
    )

    external fun nativeStartDiscovery(): Boolean
    external fun nativeGetDiscoveredSessions(): Array<String>
    external fun nativeGetSessionState(): Int
    external fun nativeStopDiscovery()

    private var multicastLock: WifiManager.MulticastLock? = null

    /**
     * Starts discovery and holds a multicast lock so broadcast packets reach the app.
     */
    fun startDiscovery(context: Context): Boolean {
        acquireMulticastLock(context)
        val started = nativeStartDiscovery()
        if (!started)
            releaseMulticastLock()

        return started
    }

    fun stopDiscovery() {
        nativeStopDiscovery()
        releaseMulticastLock()
    }

    fun getSessionState(): SessionState {
        return when (nativeGetSessionState()) {
            1 -> SessionState.HOST
            2 -> SessionState.CLIENT
            else -> SessionState.INACTIVE
        }
    }

    /**
     * Polls the discovered sessions. Must be called periodically while discovery
     * is active, as the native side processes incoming announcements on each call.
     */
    fun scanSessions(): List<Session> {
        return nativeGetDiscoveredSessions().mapNotNull { parseSession(it) }
    }

    private fun acquireMulticastLock(context: Context) {
        if (multicastLock?.isHeld == true)
            return

        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
        multicastLock = wifiManager.createMulticastLock("melonDS-multiplayer-discovery").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun releaseMulticastLock() {
        multicastLock?.let {
            if (it.isHeld)
                it.release()
        }
        multicastLock = null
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
