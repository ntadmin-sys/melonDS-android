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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.magnum.melonds.MultiplayerManager
import me.magnum.melonds.R
import me.magnum.melonds.domain.model.MultiplayerMode
import me.magnum.melonds.ui.settings.PreferenceFragmentTitleProvider
import me.magnum.melonds.utils.enumValueOfIgnoreCase
import java.net.Inet4Address

class MultiplayerPreferencesFragment : BasePreferenceFragment(), PreferenceFragmentTitleProvider {

    private var scanJob: Job? = null

    override fun getTitle() = getString(R.string.category_multiplayer)

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.pref_multiplayer, rootKey)

        val modePreference = findPreference<ListPreference>("multiplayer_mode")!!
        val scanPreference = findPreference<Preference>("multiplayer_scan_sessions")!!
        val hostAddressPreference = findPreference<EditTextPreference>("multiplayer_host_address")!!

        modePreference.setOnPreferenceChangeListener { _, newValue ->
            updatePreferenceVisibility(newValue as String)
            true
        }
        scanPreference.setOnPreferenceClickListener {
            if (scanJob?.isActive == true)
                return@setOnPreferenceClickListener true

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

        updatePreferenceVisibility(modePreference.value)
        updateLocalAddress()
    }

    override fun onResume() {
        super.onResume()
        updateLocalAddress()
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
    }

    private fun scanSessions() {
        val modePreference = findPreference<ListPreference>("multiplayer_mode") ?: return
        val hostAddressPreference = findPreference<EditTextPreference>("multiplayer_host_address") ?: return
        val scanPreference = findPreference<Preference>("multiplayer_scan_sessions") ?: return

        val applicationContext = requireContext().applicationContext
        scanPreference.summary = getString(R.string.multiplayer_scanning)
        scanJob = viewLifecycleOwner.lifecycleScope.launch {
            val sessions = withContext(Dispatchers.IO) {
                try {
                    if (!MultiplayerManager.startDiscovery(applicationContext)) {
                        return@withContext emptyList<MultiplayerManager.Session>()
                    }

                    val discoveredSessions = mutableMapOf<String, MultiplayerManager.Session>()
                    // Hosts announce themselves once per second, so listen for a few seconds
                    // to cope with lost packets and Wi-Fi power saving.
                    repeat(20) {
                        MultiplayerManager.scanSessions().forEach { session ->
                            discoveredSessions[session.hostAddress] = session
                        }
                        delay(300)
                    }
                    discoveredSessions.values
                        .filter { it.maxPlayers <= 0 || it.players < it.maxPlayers }
                        .sortedBy { it.name }
                } finally {
                    MultiplayerManager.stopDiscovery()
                }
            }

            if (!isAdded)
                return@launch

            scanPreference.summary = getString(R.string.multiplayer_scan_sessions_summary)
            if (sessions.isEmpty()) {
                AlertDialog.Builder(requireContext())
                    .setTitle(R.string.multiplayer_no_sessions_found)
                    .setMessage(R.string.multiplayer_no_sessions_hint)
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
                return@launch
            }

            val sessionNames = sessions.map {
                getString(R.string.multiplayer_session_entry, it.name, it.players, it.maxPlayers)
            }.toTypedArray()

            AlertDialog.Builder(requireContext())
                .setTitle(R.string.multiplayer_scan_sessions)
                .setItems(sessionNames) { _, which ->
                    val session = sessions[which]
                    modePreference.value = MultiplayerMode.LAN_CLIENT.name.lowercase()
                    hostAddressPreference.text = session.hostAddress
                    hostAddressPreference.summary = session.hostAddress
                    updatePreferenceVisibility(modePreference.value)
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    override fun onDestroyView() {
        scanJob?.cancel()
        scanJob = null
        super.onDestroyView()
    }
}
