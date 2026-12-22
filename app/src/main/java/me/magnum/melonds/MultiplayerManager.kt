package me.magnum.melonds

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import me.magnum.melonds.domain.model.MultiplayerMode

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

    data class Lobby(
        val state: SessionState,
        val players: Int,
        val maxPlayers: Int,
        val hostsOnline: Int,
    )

    data class LobbyPlayer(
        val name: String,
        val ping: Int,
        val status: Int,
        val isLocal: Boolean,
    )

    external fun nativeStartDiscovery(): Boolean
    external fun nativeGetDiscoveredSessions(): Array<String>
    external fun nativeGetSessionState(): Int
    external fun nativeGetLobbyInfo(): String
    external fun nativeGetPlayers(): Array<String>
    external fun nativeLeaveSession(): Boolean
    external fun nativeStopDiscovery()

    private var multicastLock: WifiManager.MulticastLock? = null
    private var highPerformanceLock: WifiManager.WifiLock? = null
    private var discoveryActive = false
    @Volatile private var emulatorRunning = false
    @Volatile private var restartRequested = false

    /**
     * Starts discovery and holds a multicast lock so broadcast packets reach the app.
     */
    fun startDiscovery(context: Context): Boolean {
        acquireMulticastLock(context)
        val started = nativeStartDiscovery()
        discoveryActive = started
        if (!started)
            releaseMulticastLock()

        return started
    }

    fun stopDiscovery() {
        nativeStopDiscovery()
        discoveryActive = false
        // 会话仍在进行时保留 multicast 锁，否则关闭设置页后游戏内就再也收不到主机公告
        releaseMulticastLockIfUnused()
    }

    fun getSessionState(): SessionState {
        return when (nativeGetSessionState()) {
            1 -> SessionState.HOST
            2 -> SessionState.CLIENT
            else -> SessionState.INACTIVE
        }
    }

    /**
     * Reads the current session state, player counts and how many hosts are
     * currently announcing themselves on the network.
     */
    fun getLobby(): Lobby {
        val fields = nativeGetLobbyInfo().split("|")
        val state = when (fields.getOrNull(0)?.toIntOrNull()) {
            1 -> SessionState.HOST
            2 -> SessionState.CLIENT
            else -> SessionState.INACTIVE
        }

        return Lobby(
            state = state,
            players = fields.getOrNull(1)?.toIntOrNull() ?: 0,
            maxPlayers = fields.getOrNull(2)?.toIntOrNull() ?: 0,
            hostsOnline = fields.getOrNull(3)?.toIntOrNull() ?: 0,
        )
    }

    fun getPlayers(): List<LobbyPlayer> {
        return nativeGetPlayers().mapNotNull { rawPlayer ->
            val fields = rawPlayer.split("|")
            if (fields.size < 4)
                return@mapNotNull null

            LobbyPlayer(
                name = fields[0].ifBlank { "Player" },
                ping = fields[1].toIntOrNull() ?: 0,
                status = fields[2].toIntOrNull() ?: 0,
                isLocal = fields[3] == "1",
            )
        }
    }

    fun leaveSession(): Boolean {
        val left = nativeLeaveSession()
        if (left)
            releaseMulticastLockIfUnused()

        return left
    }

    fun isEmulatorRunning(): Boolean = emulatorRunning

    fun requestEmulatorRestart() {
        restartRequested = true
    }

    @Synchronized
    fun consumeEmulatorRestartRequest(): Boolean {
        val requested = restartRequested
        restartRequested = false
        return requested
    }

    @Synchronized
    fun onEmulatorStart(context: Context, mode: MultiplayerMode) {
        emulatorRunning = true

        if (mode != MultiplayerMode.LAN_HOST &&
            mode != MultiplayerMode.LAN_CLIENT
        ) {
            return
        }

        // 游戏内的房间搜索/公告同样依赖广播包，进入联机后也必须继续持有 multicast 锁，
        // 否则别的设备能开出主机，却在这台设备上搜不到
        acquireMulticastLock(context)

        if (highPerformanceLock?.isHeld == true)
            return

        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
        // WIFI_MODE_FULL_HIGH_PERF is a no-op from Android 10 onwards; only the
        // low latency mode actually reduces the latency spikes that cause
        // multiplayer frame drops.
        val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
        }
        // 该锁只是降低延迟的优化手段，获取失败不能影响游戏启动
        highPerformanceLock = try {
            wifiManager.createWifiLock(lockMode, "melonDS-multiplayer").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (e: Exception) {
            Log.w("MultiplayerManager", "Failed to acquire high performance Wi-Fi lock", e)
            null
        }
    }

    @Synchronized
    fun onEmulatorStop() {
        emulatorRunning = false
        highPerformanceLock?.let {
            try {
                if (it.isHeld)
                    it.release()
            } catch (e: Exception) {
                Log.w("MultiplayerManager", "Failed to release high performance Wi-Fi lock", e)
            }
        }
        highPerformanceLock = null

        // 联机结束后释放 multicast 锁，但设置页仍在扫描时保持持有
        if (!discoveryActive)
            releaseMulticastLock()
    }

    /**
     * Polls the discovered sessions. Must be called periodically while discovery
     * is active, as the native side processes incoming announcements on each call.
     */
    fun scanSessions(): List<Session> {
        return nativeGetDiscoveredSessions().mapNotNull { parseSession(it) }
    }

    private fun releaseMulticastLockIfUnused() {
        if (!discoveryActive && highPerformanceLock?.isHeld != true)
            releaseMulticastLock()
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
