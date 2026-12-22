package me.magnum.melonds.ui.settings.fragments

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.Preference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.magnum.melonds.MultiplayerManager
import me.magnum.melonds.R
import me.magnum.melonds.domain.model.MultiplayerMode
import me.magnum.melonds.ui.settings.PreferenceFragmentTitleProvider
import me.magnum.melonds.utils.enumValueOfIgnoreCase
import java.net.Inet4Address

class MultiplayerPreferencesFragment : BasePreferenceFragment(), PreferenceFragmentTitleProvider {

    private var statusJob: Job? = null
    private var discoveredSessions: List<MultiplayerManager.Session> = emptyList()

    override fun getTitle() = getString(R.string.category_multiplayer)

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.pref_multiplayer, rootKey)

        val modePreference = findPreference<ListPreference>("multiplayer_mode")!!
        val scanPreference = findPreference<Preference>("multiplayer_scan_sessions")!!
        val hostAddressPreference = findPreference<EditTextPreference>("multiplayer_host_address")!!
        val playerNamePreference = findPreference<EditTextPreference>("multiplayer_player_name")!!

        // "Local (same app)" is no longer offered; clear any value left over from
        // a previous version so the list does not show an unknown entry.
        if (modePreference.value == "local")
            modePreference.value = MultiplayerMode.DISABLED.name.lowercase()

        modePreference.setOnPreferenceChangeListener { _, newValue ->
            updatePreferenceVisibility(newValue as String)
            true
        }
        scanPreference.setOnPreferenceClickListener {
            scanSessions()
            true
        }
        hostAddressPreference.setOnPreferenceChangeListener { preference, newValue ->
            preference.summary = (newValue as String?).takeUnless { it.isNullOrBlank() }
                ?: getString(R.string.not_set)
            true
        }
        hostAddressPreference.summary = hostAddressPreference.text?.takeUnless { it.isNullOrBlank() }
            ?: getString(R.string.not_set)

        playerNamePreference.setOnPreferenceChangeListener { preference, newValue ->
            preference.summary = (newValue as String?).takeUnless { it.isNullOrBlank() }
                ?: getString(R.string.not_set)
            true
        }
        playerNamePreference.summary = playerNamePreference.text?.takeUnless { it.isNullOrBlank() }
            ?: getString(R.string.not_set)

        findPreference<Preference>("multiplayer_leave_session")?.setOnPreferenceClickListener {
            MultiplayerManager.leaveSession()
            updateSessionStatus()
            true
        }

        findPreference<Preference>("multiplayer_hosts")?.setOnPreferenceClickListener {
            showHostList()
            true
        }

        findPreference<Preference>("multiplayer_apply_restart")?.setOnPreferenceClickListener {
            restartRunningGame()
            true
        }

        updatePreferenceVisibility(modePreference.value)
        updateLocalAddress()
    }

    override fun onResume() {
        super.onResume()
        updateLocalAddress()
        startStatusPolling()
    }

    override fun onPause() {
        statusJob?.cancel()
        statusJob = null
        MultiplayerManager.stopDiscovery()
        super.onPause()
    }

    private fun updateLocalAddress() {
        val localAddressPreference = findPreference<Preference>("multiplayer_local_ip") ?: return
        localAddressPreference.summary = getLocalWifiAddress() ?: getString(R.string.multiplayer_local_ip_unavailable)
    }

    private fun getLocalWifiAddress(): String? {
        val connectivityManager = requireContext().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return null
        val activeNetwork = connectivityManager.activeNetwork ?: return null
        val capabilities = connectivityManager.getNetworkCapabilities(activeNetwork) ?: return null
        if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))
            return null

        return connectivityManager.getLinkProperties(activeNetwork)?.linkAddresses
            ?.firstOrNull { it.address is Inet4Address }
            ?.address
            ?.hostAddress
    }

    private fun updatePreferenceVisibility(modeValue: String?) {
        val mode = enumValueOfIgnoreCase<MultiplayerMode>(modeValue ?: "disabled")
        val isLanClient = mode == MultiplayerMode.LAN_CLIENT
        val isLanHost = mode == MultiplayerMode.LAN_HOST

        findPreference<Preference>("multiplayer_scan_sessions")?.isVisible = isLanClient
        findPreference<Preference>("multiplayer_host_address")?.isVisible = isLanClient
        findPreference<Preference>("multiplayer_max_players")?.isVisible = isLanHost
        findPreference<Preference>("multiplayer_apply_restart")?.isVisible = MultiplayerManager.isEmulatorRunning()
    }

    /**
     * Keeps session state, player list and online hosts up to date. Hosts announce
     * themselves once per second, so polling continuously also makes the scan
     * button obsolete for simply seeing who is online.
     */
    private fun startStatusPolling() {
        statusJob?.cancel()
        statusJob = viewLifecycleOwner.lifecycleScope.launch {
            val applicationContext = requireContext().applicationContext
            withContext(Dispatchers.IO) {
                MultiplayerManager.startDiscovery(applicationContext)
            }

            while (isActive) {
                val data = withContext(Dispatchers.IO) {
                    Triple(
                        MultiplayerManager.getLobby(),
                        MultiplayerManager.getPlayers(),
                        MultiplayerManager.scanSessions(),
                    )
                }

                if (!isAdded)
                    return@launch

                discoveredSessions = data.third
                updateStatusViews(data.first, data.second, data.third)
                delay(1000)
            }
        }
    }

    private fun updateStatusViews(
        lobby: MultiplayerManager.Lobby,
        players: List<MultiplayerManager.LobbyPlayer>,
        sessions: List<MultiplayerManager.Session>,
    ) {
        val statusPreference = findPreference<Preference>("multiplayer_session_status") ?: return

        statusPreference.summary = when (lobby.state) {
            MultiplayerManager.SessionState.HOST ->
                getString(R.string.multiplayer_lobby_hosting, lobby.players, lobby.maxPlayers)
            MultiplayerManager.SessionState.CLIENT ->
                getString(R.string.multiplayer_lobby_joined, lobby.players)
            else -> getString(R.string.multiplayer_lobby_inactive)
        }

        findPreference<Preference>("multiplayer_leave_session")?.isVisible =
            lobby.state != MultiplayerManager.SessionState.INACTIVE

        val playersPreference = findPreference<Preference>("multiplayer_connected_players")
        playersPreference?.isVisible = lobby.state != MultiplayerManager.SessionState.INACTIVE
        playersPreference?.summary = if (players.isEmpty()) {
            getString(R.string.multiplayer_lobby_no_players)
        } else {
            players.joinToString("\n") { player ->
                val role = when {
                    player.isLocal -> R.string.multiplayer_lobby_role_local
                    player.status == 2 -> R.string.multiplayer_lobby_role_host
                    else -> R.string.multiplayer_lobby_role_client
                }
                getString(R.string.multiplayer_lobby_player, player.name, getString(role), player.ping)
            }
        }

        val hostsPreference = findPreference<Preference>("multiplayer_hosts")
        hostsPreference?.summary = buildString {
            append(getString(R.string.multiplayer_lobby_hosts_online, sessions.size))
            if (sessions.isNotEmpty()) {
                append('\n')
                append(getString(R.string.multiplayer_hosts_hint))
                sessions.forEach { session ->
                    append('\n')
                    append(getString(R.string.multiplayer_session_entry, session.name, session.players, session.maxPlayers))
                    append(" — ")
                    append(session.hostAddress)
                }
            }
        }
        hostsPreference?.isEnabled = sessions.isNotEmpty()
    }

    private fun updateSessionStatus() {
        val lobby = MultiplayerManager.getLobby()
        updateStatusViews(lobby, MultiplayerManager.getPlayers(), discoveredSessions)
    }

    private fun showHostList() {
        if (discoveredSessions.isEmpty())
            return

        val sessions = discoveredSessions
        val sessionNames = sessions.map {
            getString(R.string.multiplayer_session_entry, it.name, it.players, it.maxPlayers)
        }.toTypedArray()

        AlertDialog.Builder(requireContext())
            .setTitle(R.string.multiplayer_hosts)
            .setItems(sessionNames) { _, which ->
                joinSession(sessions[which])
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun joinSession(session: MultiplayerManager.Session) {
        val modePreference = findPreference<ListPreference>("multiplayer_mode") ?: return
        val hostAddressPreference = findPreference<EditTextPreference>("multiplayer_host_address") ?: return

        modePreference.value = MultiplayerMode.LAN_CLIENT.name.lowercase()
        hostAddressPreference.text = session.hostAddress
        hostAddressPreference.summary = session.hostAddress
        updatePreferenceVisibility(modePreference.value)

        if (MultiplayerManager.isEmulatorRunning())
            restartRunningGame()
    }

    private fun restartRunningGame() {
        MultiplayerManager.requestEmulatorRestart()
        requireActivity().finish()
    }

    private fun scanSessions() {
        // The polling loop already listens for announcements, so just present what
        // is currently known instead of starting a second concurrent discovery.
        if (discoveredSessions.isEmpty()) {
            AlertDialog.Builder(requireContext())
                .setTitle(R.string.multiplayer_no_sessions_found)
                .setMessage(R.string.multiplayer_no_sessions_hint)
                .setPositiveButton(android.R.string.ok, null)
                .show()
        } else {
            showHostList()
        }
    }

    override fun onDestroyView() {
        statusJob?.cancel()
        statusJob = null
        super.onDestroyView()
    }
}
