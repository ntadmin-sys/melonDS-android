package me.magnum.melonds.ui.settings.fragments

import android.os.Bundle
import android.widget.Toast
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

        scanPreference.summary = getString(R.string.multiplayer_scanning)
        scanJob = viewLifecycleOwner.lifecycleScope.launch {
            val sessions = withContext(Dispatchers.IO) {
                try {
                    if (!MultiplayerManager.startDiscovery()) {
                        return@withContext emptyList<MultiplayerManager.Session>()
                    }

                    val discoveredSessions = mutableMapOf<String, MultiplayerManager.Session>()
                    repeat(10) {
                        MultiplayerManager.scanSessions().forEach { session ->
                            discoveredSessions[session.hostAddress] = session
                        }
                        delay(300)
                    }
                    discoveredSessions.values.sortedBy { it.name }
                } finally {
                    MultiplayerManager.stopDiscovery()
                }
            }

            if (!isAdded)
                return@launch

            scanPreference.summary = getString(R.string.multiplayer_scan_sessions_summary)
            if (sessions.isEmpty()) {
                Toast.makeText(requireContext(), R.string.multiplayer_no_sessions_found, Toast.LENGTH_SHORT).show()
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
