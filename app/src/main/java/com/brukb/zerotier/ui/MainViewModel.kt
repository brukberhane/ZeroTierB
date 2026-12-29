package com.brukb.zerotier.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.brukb.zerotier.ZerotierBApplication
import com.brukb.zerotier.connection.OrchestratorState
import com.brukb.zerotier.connection.PhysicalLink
import com.brukb.zerotier.connection.Runtime
import com.brukb.zerotier.connection.RuntimePlan
import com.brukb.zerotier.connection.NetworkRuntimeStatus
import com.brukb.zerotier.connection.NodeLifecycleStatus
import com.brukb.zerotier.connection.resolveNetworkRuntime
import com.brukb.zerotier.connection.resolveNodeLifecycle
import com.brukb.zerotier.R
import com.brukb.zerotier.data.AppPreferences
import com.brukb.zerotier.data.RootsRepository
import com.brukb.zerotier.data.WorldBlobParseResult
import com.brukb.zerotier.data.WorldBlobParser
import com.brukb.zerotier.data.model.GlobalMode
import com.brukb.zerotier.data.model.LinkKind
import com.brukb.zerotier.data.model.LinkMode
import com.brukb.zerotier.data.model.LinkProfile
import com.brukb.zerotier.data.model.Moon
import com.brukb.zerotier.data.model.PlanetSource
import com.brukb.zerotier.data.model.UplinkDnsPreference
import com.brukb.zerotier.data.model.ZerotierBNetwork
import com.brukb.zerotier.proxy.ProxyModeService
import com.brukb.zerotier.proxy.ProxyServiceState
import com.brukb.zerotier.system.BatteryOptimizationHelper
import com.brukb.zerotier.system.ProxyWatchdog
import com.brukb.zerotier.system.ShizukuPermissionHelper
import com.brukb.zerotier.vpn.VpnServiceState
import com.brukb.zerotier.vpn.ZerotierBVpnService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private data class DnsUiBundle(
    val failOpen: Boolean,
    val verbose: Boolean,
    val servers: List<String>,
    val skipProbe: Boolean,
    val heal: Boolean,
    val uplinkPref: UplinkDnsPreference,
)

data class RootsUiState(
    val moons: List<Moon> = emptyList(),
    val airgap: Boolean = false,
    val airgapWithoutMoons: Boolean = false,
    val planetSource: PlanetSource = PlanetSource.EARTH,
    val customPlanetPresent: Boolean = false,
)

sealed class PendingRootsImport {
    abstract val worldId: String

    data class MoonBinary(override val worldId: String, val bytes: ByteArray) : PendingRootsImport()

    data class MoonJson(override val worldId: String, val seed: String?) : PendingRootsImport()

    data class Planet(override val worldId: String, val bytes: ByteArray) : PendingRootsImport()
}

data class MainUiState(
    val globalMode: GlobalMode = GlobalMode.OFF,
    val plan: RuntimePlan? = null,
    val lastLink: PhysicalLink? = null,
    val isApplying: Boolean = false,
    val orchestratorError: String? = null,
    val vpnConsentMissing: Boolean = false,
    val vpn: VpnServiceState = VpnServiceState(),
    val proxy: ProxyServiceState = ProxyServiceState(),
    val networks: List<ZerotierBNetwork> = emptyList(),
    val linkProfiles: List<LinkProfile> = emptyList(),
    val linkDebounceMs: Int = AppPreferences.DEFAULT_LINK_DEBOUNCE_MS,
    val startOnBoot: Boolean = false,
    val privilegedWatchdogEnabled: Boolean = false,
    val pauseNodeInDoze: Boolean = false,
    val reinitNodeOnDozeResume: Boolean = false,
    val dnsFailOpen: Boolean = true,
    val dnsFallbackServers: List<String> = emptyList(),
    val verboseFileLog: Boolean = false,
    val skipUplinkDnsProbe: Boolean = false,
    val uplinkDnsHeal: Boolean = true,
    val uplinkDnsPreference: UplinkDnsPreference = UplinkDnsPreference.WIFI_FIRST,
    val roots: RootsUiState = RootsUiState(),
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ZerotierBApplication

    private val dnsSettings = combine(
        combine(
            app.preferences.dnsFailOpen,
            app.preferences.verboseFileLog,
            app.preferences.dnsFallbackServers,
        ) { failOpen, verbose, servers -> Triple(failOpen, verbose, servers) },
        combine(
            app.preferences.skipUplinkDnsProbe,
            app.preferences.uplinkDnsHeal,
            app.preferences.uplinkDnsPreference,
        ) { skip, heal, pref -> Triple(skip, heal, pref) },
    ) { a, b ->
        DnsUiBundle(
            failOpen = a.first,
            verbose = a.second,
            servers = a.third,
            skipProbe = b.first,
            heal = b.second,
            uplinkPref = b.third,
        )
    }

    private val dozeSettings = combine(
        app.preferences.pauseNodeInDoze,
        app.preferences.reinitNodeOnDozeResume,
    ) { pause, reinit -> pause to reinit }

    private val rootsSettings = combine(
        app.rootsRepository.observeMoons(),
        app.preferences.airgap,
        app.preferences.airgapWithoutMoons,
        app.preferences.planetSource,
        app.rootsRepository.observeCustomPlanetEpoch(),
    ) { moons, airgap, latch, planet, _ ->
        RootsUiState(
            moons = moons,
            airgap = airgap,
            airgapWithoutMoons = latch,
            planetSource = planet,
            customPlanetPresent = app.rootsRepository.customPlanetPresent(),
        )
    }

    val uiState: StateFlow<MainUiState> = combine(
        app.preferences.globalMode,
        app.orchestrator.state,
        ZerotierBVpnService.state,
        ProxyModeService.state,
        app.networkRepository.observeAll(),
        app.linkProfileRepository.observeAll(),
        app.preferences.linkDebounceMs,
        app.preferences.startOnBoot,
        app.preferences.privilegedWatchdogEnabled,
        dozeSettings,
        dnsSettings,
        rootsSettings,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val mode = values[0] as GlobalMode
        val orch = values[1] as OrchestratorState
        val vpn = values[2] as VpnServiceState
        val proxy = values[3] as ProxyServiceState
        val networks = values[4] as List<ZerotierBNetwork>
        val profiles = values[5] as List<LinkProfile>
        val debounce = values[6] as Int
        val boot = values[7] as Boolean
        val watchdog = values[8] as Boolean
        val doze = values[9] as Pair<*, *>
        val pauseDoze = doze.first as Boolean
        val reinitDoze = doze.second as Boolean
        val dns = values[10] as DnsUiBundle
        val roots = values[11] as RootsUiState
        MainUiState(
            globalMode = mode,
            plan = orch.plan,
            lastLink = orch.lastLink,
            isApplying = orch.isApplying,
            orchestratorError = orch.lastError,
            vpnConsentMissing = orch.plan?.vpnConsentMissing == true,
            vpn = vpn,
            proxy = proxy,
            networks = networks,
            linkProfiles = profiles,
            linkDebounceMs = debounce,
            startOnBoot = boot,
            privilegedWatchdogEnabled = watchdog,
            pauseNodeInDoze = pauseDoze,
            reinitNodeOnDozeResume = reinitDoze,
            dnsFailOpen = dns.failOpen,
            dnsFallbackServers = dns.servers,
            verboseFileLog = dns.verbose,
            skipUplinkDnsProbe = dns.skipProbe,
            uplinkDnsHeal = dns.heal,
            uplinkDnsPreference = dns.uplinkPref,
            roots = roots,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState())

    private val _showAddNetwork = MutableStateFlow(false)
    val showAddNetwork: StateFlow<Boolean> = _showAddNetwork

    private val _selectedNetwork = MutableStateFlow<ZerotierBNetwork?>(null)
    val selectedNetwork: StateFlow<ZerotierBNetwork?> = _selectedNetwork

    private val _showLinks = MutableStateFlow(false)
    val showLinks: StateFlow<Boolean> = _showLinks

    private val _showRoots = MutableStateFlow(false)
    val showRoots: StateFlow<Boolean> = _showRoots

    private val _rootsSnack = MutableStateFlow<String?>(null)
    val rootsSnack: StateFlow<String?> = _rootsSnack

    private val _pendingImport = MutableStateFlow<PendingRootsImport?>(null)
    val pendingImport: StateFlow<PendingRootsImport?> = _pendingImport

    private val _showBatteryOptDialog = MutableStateFlow(false)
    val showBatteryOptDialog: StateFlow<Boolean> = _showBatteryOptDialog

    private val _grantError = MutableStateFlow<String?>(null)
    val grantError: StateFlow<String?> = _grantError

    fun setShowLinks(show: Boolean) {
        _showLinks.value = show
    }

    fun setShowRoots(show: Boolean) {
        _showRoots.value = show
    }

    fun clearRootsSnack() {
        _rootsSnack.value = null
    }

    fun addMoonById(worldId: String, seed: String?) {
        viewModelScope.launch {
            val seedOrNull = seed?.takeIf { it.isNotBlank() }
            snackAddMoon(app.rootsRepository.addMoon(worldId, seedOrNull))
        }
    }

    fun removeMoon(worldId: String) {
        viewModelScope.launch {
            val before = uiState.value.roots
            app.rootsRepository.removeMoon(worldId)
            if (before.airgap && !before.airgapWithoutMoons && before.moons.size == 1) {
                app.preferences.setAirgap(false)
                _rootsSnack.value = app.getString(R.string.roots_snack_airgap_ended)
            }
        }
    }

    fun importWorldOpenFailed() {
        _rootsSnack.value = app.getString(R.string.roots_snack_import_failed)
    }

    fun importWorldTooLarge() {
        _rootsSnack.value = app.getString(R.string.roots_snack_too_large)
    }

    fun importWorldBytes(bytes: ByteArray) {
        if (bytes.size > MAX_WORLD_IMPORT_BYTES) {
            importWorldTooLarge()
            return
        }
        when (val parsed = WorldBlobParser.parse(bytes)) {
            is WorldBlobParseResult.Error -> {
                _rootsSnack.value = app.getString(R.string.roots_snack_unrecognized)
            }
            is WorldBlobParseResult.Planet -> {
                _pendingImport.value = PendingRootsImport.Planet(parsed.worldId, bytes)
            }
            is WorldBlobParseResult.Moon -> {
                _pendingImport.value = if (looksLikeJson(bytes)) {
                    PendingRootsImport.MoonJson(parsed.worldId, parsed.seed)
                } else {
                    PendingRootsImport.MoonBinary(parsed.worldId, bytes)
                }
            }
        }
    }

    fun confirmPendingImport() {
        val pending = _pendingImport.value ?: return
        _pendingImport.value = null
        viewModelScope.launch {
            when (pending) {
                is PendingRootsImport.MoonBinary -> {
                    snackAddMoon(
                        app.rootsRepository.addMoon(
                            pending.worldId,
                            seed = null,
                            moonBytes = pending.bytes,
                        ),
                    )
                }
                is PendingRootsImport.MoonJson -> {
                    snackAddMoon(
                        app.rootsRepository.addMoon(
                            pending.worldId,
                            seed = pending.seed,
                            moonBytes = null,
                        ),
                    )
                }
                is PendingRootsImport.Planet -> {
                    app.rootsRepository.saveCustomPlanet(pending.bytes)
                }
            }
        }
    }

    fun cancelPendingImport() {
        _pendingImport.value = null
    }

    fun setAirgap(enabled: Boolean) {
        viewModelScope.launch {
            app.preferences.setAirgap(enabled)
        }
    }

    fun setAirgapWithoutMoons(enabled: Boolean) {
        viewModelScope.launch {
            app.preferences.setAirgapWithoutMoons(enabled)
        }
    }

    fun setPlanetSource(source: PlanetSource) {
        viewModelScope.launch {
            app.preferences.setPlanetSource(source)
        }
    }

    fun deleteCustomPlanet() {
        viewModelScope.launch {
            if (uiState.value.roots.planetSource == PlanetSource.CUSTOM) {
                app.preferences.setPlanetSource(PlanetSource.EARTH)
            }
            app.rootsRepository.deleteCustomPlanet()
        }
    }

    private fun snackAddMoon(result: RootsRepository.AddMoonResult) {
        _rootsSnack.value = when (result) {
            RootsRepository.AddMoonResult.Ok -> null
            RootsRepository.AddMoonResult.Invalid -> app.getString(R.string.roots_snack_invalid)
            RootsRepository.AddMoonResult.Duplicate -> app.getString(R.string.roots_snack_duplicate)
            RootsRepository.AddMoonResult.AtCap -> app.getString(R.string.roots_snack_cap)
        }
    }

    private fun looksLikeJson(bytes: ByteArray): Boolean {
        val text = bytes.toString(Charsets.UTF_8).let { raw ->
            if (raw.startsWith('\uFEFF')) raw.drop(1) else raw
        }.trimStart()
        return text.startsWith("{")
    }

    companion object {
        const val MAX_WORLD_IMPORT_BYTES = 256 * 1024
    }

    fun setGlobalMode(mode: GlobalMode) {
        viewModelScope.launch {
            app.orchestrator.applyGlobalMode(mode)
            if (shouldPromptBatteryOpt(mode)) {
                _showBatteryOptDialog.value = true
            }
        }
    }

    fun dismissBatteryOptDialog() {
        viewModelScope.launch {
            app.preferences.setBatteryOptPrompted()
            _showBatteryOptDialog.value = false
        }
    }

    private suspend fun shouldPromptBatteryOpt(mode: GlobalMode): Boolean {
        if (mode != GlobalMode.PROXY && mode != GlobalMode.AUTO) return false
        if (app.preferences.hasBatteryOptPrompted()) return false
        return !BatteryOptimizationHelper.isIgnoringBatteryOptimizations(getApplication())
    }

    fun togglePinnedMain(network: ZerotierBNetwork) {
        viewModelScope.launch {
            if (network.isPinnedMain) {
                app.networkRepository.clearPinnedMain()
            } else {
                app.networkRepository.setPinnedMain(network.networkId)
            }
            app.orchestrator.refresh()
        }
    }

    fun showAddNetworkDialog(show: Boolean) {
        _showAddNetwork.value = show
    }

    fun addNetwork(networkId: String, name: String = "") {
        if (!ZerotierBNetwork.isValidNetworkId(networkId)) return
        val normalized = ZerotierBNetwork.normalizeNetworkId(networkId)
        viewModelScope.launch {
            app.networkRepository.upsert(
                ZerotierBNetwork(networkId = normalized, name = name.ifBlank { normalized }),
            )
            app.orchestrator.refresh()
        }
        _showAddNetwork.value = false
    }

    fun deleteNetwork(networkId: String) {
        viewModelScope.launch {
            app.networkRepository.delete(networkId)
            app.orchestrator.refresh()
        }
    }

    fun toggleNetworkEnabled(network: ZerotierBNetwork, enabled: Boolean) {
        viewModelScope.launch {
            app.networkRepository.update(network.copy(isEnabled = enabled))
            app.orchestrator.refresh()
        }
    }

    fun setStartOnBoot(enabled: Boolean) {
        viewModelScope.launch {
            app.preferences.setStartOnBoot(enabled)
        }
    }

    fun setPrivilegedWatchdogEnabled(enabled: Boolean): Boolean {
        if (enabled && !ShizukuPermissionHelper.hasApiPermission()) {
            return false
        }
        viewModelScope.launch {
            app.preferences.setPrivilegedWatchdogEnabled(enabled)
            if (enabled) {
                ProxyWatchdog.startIfNeeded(getApplication())
            } else {
                ProxyWatchdog.stop(getApplication())
            }
        }
        return true
    }

    fun setPauseNodeInDoze(enabled: Boolean) {
        viewModelScope.launch {
            app.preferences.setPauseNodeInDoze(enabled)
        }
    }

    fun setReinitNodeOnDozeResume(enabled: Boolean) {
        viewModelScope.launch {
            app.preferences.setReinitNodeOnDozeResume(enabled)
        }
    }

    fun setDnsFailOpen(enabled: Boolean) {
        viewModelScope.launch {
            app.preferences.setDnsFailOpen(enabled)
        }
    }

    fun setDnsFallbackServers(servers: List<String>) {
        viewModelScope.launch {
            app.preferences.setDnsFallbackServers(servers)
        }
    }

    fun setVerboseFileLog(enabled: Boolean) {
        viewModelScope.launch {
            app.preferences.setVerboseFileLog(enabled)
        }
    }

    fun setSkipUplinkDnsProbe(enabled: Boolean) {
        viewModelScope.launch {
            app.preferences.setSkipUplinkDnsProbe(enabled)
        }
    }

    fun setUplinkDnsHeal(enabled: Boolean) {
        viewModelScope.launch {
            app.preferences.setUplinkDnsHeal(enabled)
        }
    }

    fun setPreferWifiDns(enabled: Boolean) {
        viewModelScope.launch {
            app.preferences.setUplinkDnsPreference(
                if (enabled) UplinkDnsPreference.WIFI_FIRST else UplinkDnsPreference.CELLULAR_FIRST,
            )
        }
    }

    fun setLinkDnsPolicy(
        profile: LinkProfile,
        skipUplinkDnsProbe: Boolean,
        healEnabled: Boolean,
        preferWifiDns: Boolean,
    ) {
        viewModelScope.launch {
            app.linkProfileRepository.upsert(
                profile.copy(
                    skipUplinkDnsProbe = skipUplinkDnsProbe,
                    uplinkDnsHealEnabled = healEnabled,
                    uplinkDnsPreference = if (preferWifiDns) {
                        UplinkDnsPreference.WIFI_FIRST
                    } else {
                        UplinkDnsPreference.CELLULAR_FIRST
                    },
                ),
            )
            app.orchestrator.refresh()
        }
    }

    fun openNetworkDetail(network: ZerotierBNetwork) {
        _selectedNetwork.value = network
    }

    fun closeNetworkDetail() {
        _selectedNetwork.value = null
    }

    fun saveNetwork(network: ZerotierBNetwork) {
        viewModelScope.launch {
            if (network.isPinnedMain) {
                app.networkRepository.setPinnedMain(network.networkId)
            }
            app.networkRepository.update(network)
            _selectedNetwork.value = network
            app.orchestrator.refresh()
        }
    }

    fun setLinkMode(profile: LinkProfile, mode: LinkMode) {
        viewModelScope.launch {
            app.linkProfileRepository.upsert(profile.copy(mode = mode))
            app.orchestrator.refresh()
        }
    }

    fun deleteWifiProfile(profile: LinkProfile) {
        if (profile.kind != LinkKind.WIFI) return
        viewModelScope.launch {
            app.linkProfileRepository.delete(profile.id)
            app.orchestrator.refresh()
        }
    }

    fun saveCurrentSsid() {
        val ssid = unsavedWifiSsid(uiState.value.lastLink) ?: return
        viewModelScope.launch {
            app.linkProfileRepository.upsertWifi(ssid)
            app.orchestrator.refresh()
        }
    }

    fun setLinkDebounceMs(ms: Int) {
        viewModelScope.launch {
            app.preferences.setLinkDebounceMs(ms)
        }
    }

    fun grantSecureSettings() {
        viewModelScope.launch {
            _grantError.value = null
            when (val request = ShizukuPermissionHelper.requestPermission()) {
                is ShizukuPermissionHelper.PermissionRequest.Error -> {
                    _grantError.value = request.message
                }
                ShizukuPermissionHelper.PermissionRequest.Requested -> {
                    // Async: Shizuku dialog result listener in ZerotierBApplication
                    // runs the grant + orchestrator refresh.
                }
                ShizukuPermissionHelper.PermissionRequest.AlreadyGranted -> {
                    runGrant()
                }
            }
        }
    }

    private suspend fun runGrant() {
        val result = ShizukuPermissionHelper.grantWriteSecureSettings(getApplication())
        if (result.isSuccess) {
            app.orchestrator.invalidateAppliedPlan()
            app.orchestrator.refresh()
        } else {
            _grantError.value = result.exceptionOrNull()?.message ?: "Grant failed"
        }
    }

    fun activeRuntime(): Runtime? = uiState.value.plan?.runtime

    fun nodeLifecycle(): NodeLifecycleStatus =
        resolveNodeLifecycle(uiState.value.plan?.runtime, uiState.value.proxy, uiState.value.vpn)

    fun networkRuntime(networkId: String): NetworkRuntimeStatus? =
        resolveNetworkRuntime(
            uiState.value.plan?.runtime,
            uiState.value.proxy,
            uiState.value.vpn,
            networkId,
        )

    fun nodeId(): String? = when (uiState.value.plan?.runtime) {
        Runtime.PROXY -> uiState.value.proxy.nodeId
        Runtime.VPN -> uiState.value.vpn.nodeId.takeIf { it.isNotBlank() }
        else -> null
    }

    fun overlapWarning(state: VpnServiceState): String? {
        if (state.overlappingRoutes.isEmpty()) return null
        return "Overlapping routes (same priority): ${state.overlappingRoutes.joinToString()}"
    }
}
