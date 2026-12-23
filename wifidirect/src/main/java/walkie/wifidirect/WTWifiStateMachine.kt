package walkie.wifidirect

import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pGroup
import android.net.wifi.p2p.WifiP2pInfo
import walkie.talkie.api.wtsystem.NodeIdInt
import walkie.util.Logging
import walkie.util.api.LoggingApi
import walkie.util.getInterfaceIpv4Address
import walkie.util.jvmEnclosingClassSimpleName
import walkie.util.logd
import walkie.util.logdAppend
import walkie.util.logging
import walkie.util.misc.CountDown
import walkie.util.randomString
import walkie.util.simpleNameOrJvm
import java.net.InetAddress
import kotlin.random.Random

enum class P2pConnection {
    Null,
    NoWTService,
    NotConnected,
    InProgress,
    Timeout,
    Connected,
    Retry,
    Fail
}

interface WTWiFiErrorTrackerInt {
    val op: String
    val err: WTWifiDirectResult.Error
    val coolingDown: Boolean
    val description: String
}

class WTWiFiErrorTracker(override val op: String, override val err: WTWifiDirectResult.Error): WTWiFiErrorTrackerInt{
    companion object {
        const val MAX = 17
    }
    private var countDown: CountDown = CountDown(MAX)
    private var age: Int = 0

    init {
        if (err == WTWifiDirectResult.Error.P2p.Busy) {
            countDown.startRandom()
        }
    }

    override val coolingDown: Boolean
        get() = (ttl > 0)

    fun tick(): Int {
        age++
        return countDown.tick()
    }

    val ttl: Int
        get() = countDown.value

    override val description: String
        get() = "$op/${err.errStr}/$age/$ttl"
}

data class WTWifiDirectServiceInfo (
    var id: String,
    var unique: String,
    var rnd: String,
    var localServerPort: String
)

data class WTWifiDirectPeerInfo (
    val device: WifiP2pDevice,
    var p2pConnection: P2pConnection = P2pConnection.Null,
    var serviceInfo: WTWifiDirectServiceInfo? = null,
) {
    val isGroupOwner: Boolean
        get() = device.isGroupOwner
    val name: String
        get() = device.deviceName
    val address: String
        get() = device.deviceAddress
    val uniqueWifiId: String
        get() = device.uniqueWifiId()
    val wifiId: String
        get() = device.deviceName
    companion object {
        /* Connecting in Progress */
        const val CIP = 15
    }
    val wtService: Boolean
        get() = (serviceInfo != null)

    val cip = CountDown(CIP)
}

internal fun WifiP2pDevice.uniqueWifiId(): String {
    return ("${this.deviceName}.${this.deviceAddress}")
}

interface WTWifiDirectEnv {
    fun checkWifiPermissions(): Boolean
}

interface WTWiFiEnabledInt<T> {
    val connecting: T
    val peersDiscovery: T
    val serviceDiscovery: T
    val advertiseLocalService: T
}

sealed class WTWiFiEvent {
    val description: String
        get() = "${jvmEnclosingClassSimpleName()}.${simpleNameOrJvm()}"
    override fun toString(): String {
        return description
    }

    sealed class WTWiFi: WTWiFiEvent() {
        object Timeout: WTWiFi()
        object Default: WTWiFi()
        object WifiStop: WTWiFi()
        object PeersDiscoveryStart: WTWiFi()
        object PeersDiscoveryStop: WTWiFi()
        data class LocalServerPort(val value: Int? = null): WTWiFi()
        object MergePeersServicesInfo: WTWiFi()

        sealed class Command: WTWiFiEvent() {
            data class CancelConnect(val apply: Boolean = true): Command()
            data class PeersDiscovery(val enable: Boolean = true): Command()
            data class ServiceDiscovery(val enable: Boolean = true): Command()
            data class AdvertiseLocalService(val enable: Boolean = true): Command()
        }
    }

    sealed class P2p: WTWiFiEvent() {
        /* When first received form the bcast receiver */
        object WifiEnabled: P2p()
        /* When checked though requestP2pState */
        object WifiIsEnabled: P2p()
        data class WifiDisabled (
            val wifiPermissions: Boolean = false
        ) : P2p()
        object PermissionGranted: P2p()
        object PermissionWithdrawn: P2p()
        object PeersChanged: P2p()
        object ConnectionChanged: P2p()
        object ThisDeviceChanged: P2p()
        object PeersDiscoveryStarted: P2p()
        object PeersDiscoveryStopped: P2p()
        data class TxtRecordListener(
            val fullDomain: String,
            val record: Map<String, String>,
            val device: WifiP2pDevice
        ): P2p()
        data class ServiceResponseListener(
            val instanceName: String,
            val registrationType: String,
            val resourceType: WifiP2pDevice
        ): P2p()
    }
}

sealed class WTWiFiState {
    val description: String
        get() = "${jvmEnclosingClassSimpleName()}.${simpleNameOrJvm()}"
    override fun toString(): String {
        return description
    }
    data class Disabled (
        val wifiPermissions: Boolean = false,
    ) : WTWiFiState()

    data class Enabled(
        override val connecting: Boolean = false,
        override val peersDiscovery: Boolean = false,
        override val serviceDiscovery: Boolean = false,
        override val advertiseLocalService: Boolean = false,
    ): WTWiFiEnabledInt<Boolean>, WTWiFiState()
}

data class WTWiFiDB(
    val nodeId: NodeIdInt,
    val state: WTWiFiState,
    val thisDevice: WifiP2pDevice? = null,
    val p2pInfo: WifiP2pInfo? = null,
    val groupInfo: WifiP2pGroup? = null,
    val localServerPort: Int? = null,
    val p2pPeers: List<WifiP2pDevice> = emptyList(),
    val directWTPeers: Map<String, WTWifiDirectPeerInfo> = emptyMap(),
    val directServices: Map<String, WTWifiDirectServiceInfo> = emptyMap(),
    private var connectToDeviceCached: WTWifiDirectPeerInfo? = null,
    var tick: Int = 0,
    private var cycle: Int  = CYCLE + Random.nextInt(CYCLE / 2),
    private var errTracker: WTWiFiErrorTracker? = null,
) : LoggingApi by Logging {
    companion object {
        const val TAG = "WTWiFiDB"
        val TAGKClass = WTWiFiDB::class
        const val CYCLE = 7
        const val WT_SERVICE_WALKIETALKIE = "WalkieTalkie"
        const val WT_SERVICE_WALKIETALKIE_GO = "WalkieTalkieGO"
        const val WT_SERVICE_ID = "PeerId"
        const val WT_SERVICE_UNIQUE = "PeerUnique"
        const val WT_SERVICE_RND = "Rnd"
        const val WT_SERVICE_LOCAL_SERVER_PORT = "LocalServerPort"
    }
    private val serviceDiscoveryCycle: Int
        get() = (1 * cycle + 1)
    private val advLocalServiceCycle: Int
        get() = (2 * cycle - 1)
    private val enabledCycleCountdown: Int
        get() = 4 * cycle
    private val restartChannelTimeout: Int
        get() = (enabledCycleCountdown * 3)

    val tag = TAG

    private var nextEventList: List<WTWiFiEvent> = emptyList()

    fun consumeNextEvents(): List<WTWiFiEvent> =
        nextEventList.also {
            nextEventList = emptyList()
        }

    fun wifiError(op: String, err: WTWifiDirectResult.Error) {
        errTracker = WTWiFiErrorTracker(op, err)
    }

    fun eraseP2pError() = run { errTracker = null }

    fun <T>onEngineCoolingDown(block: (WTWiFiErrorTrackerInt) -> T): T? {
        errTracker?.let { errT ->
            if (errT.coolingDown) {
                return block(errT)
            }
        }
        return null
    }

    private fun wifiErrorTick(): Int {
        errTracker?.let { errT ->
            return errT.tick()
        }
        return 0
    }

    init {
        logging(true)
    }

    fun transition(
        event: WTWiFiEvent,
        thisDevice: WifiP2pDevice? = null,
        p2pInfo: WifiP2pInfo? = null,
        groupInfo: WifiP2pGroup? = null,
        p2pPeers: List<WifiP2pDevice> = emptyList(),
        directServices: Map<String, WTWifiDirectServiceInfo>? = emptyMap()
    ): WTWiFiDB {
        val tag = "transition/${randomString(2U)}"

        logdAppend(tag, "\n\tevent: ${event.description} state: $state")

        val newWifiDB = when (event) {
            WTWiFiEvent.P2p.WifiIsEnabled,
            WTWiFiEvent.P2p.WifiEnabled -> {
                if (state is WTWiFiState.Enabled) {
                    this
                } else {
                    nextEventList = listOf(WTWiFiEvent.WTWiFi.Default)
                    copy(
                        state = WTWiFiState.Enabled(),
                        thisDevice = thisDevice ?: this.thisDevice
                    )
                }
            }

            is WTWiFiEvent.P2p.WifiDisabled -> {
                if (this.state == WTWiFiState.Disabled(event.wifiPermissions)) {
                    this
                }
                else {
                    copy(state = WTWiFiState.Disabled(event.wifiPermissions))
                }
            }

            WTWiFiEvent.P2p.ThisDeviceChanged -> {
                logdAppend(tag, "\n\tdeviceName: ${thisDevice?.deviceName}")
                copy(
                    thisDevice = thisDevice,
                    groupInfo = groupInfo,
                    directWTPeers = if (null == groupInfo) emptyMap() else this.directWTPeers,
                    directServices = if (null == groupInfo) emptyMap() else this.directServices
                )
            }

            WTWiFiEvent.P2p.ConnectionChanged -> {
                logdAppend(tag, "\n\tp2pInfo: ${p2pInfo?.isGroupOwner} / Formed: ${p2pInfo?.groupFormed}")
                /* Force an advLocalService bounce */
                if ((true == p2pInfo?.groupFormed) && p2pInfo.isGroupOwner) {

                    tick = advLocalServiceCycle * (1 + tick / advLocalServiceCycle) + 1
                }
                /* Force a service discovery initiation */
                if ((true == p2pInfo?.groupFormed) && !p2pInfo.isGroupOwner) {
                    tick = serviceDiscoveryCycle * (1 + tick / serviceDiscoveryCycle) + 7
                }
                copy(
                    p2pInfo = p2pInfo,
                    groupInfo = groupInfo,
                    thisDevice = thisDevice ?: this.thisDevice,
                    directWTPeers = if (null == groupInfo) emptyMap() else this.directWTPeers,
                    directServices = if (null == groupInfo) emptyMap() else this.directServices
                )
            }

            WTWiFiEvent.P2p.PeersChanged -> {
                logdAppend(tag,"\n\tPeersChanged: ${
                    p2pPeers.joinToString(" ") { device ->
                        "${device.deviceName} " 
                    }
                }")
                nextEventList = listOf(WTWiFiEvent.WTWiFi.MergePeersServicesInfo)
                copy(p2pPeers = p2pPeers)
            }

            is WTWiFiEvent.P2p.TxtRecordListener,
            is WTWiFiEvent.P2p.ServiceResponseListener -> {
                logdAppend(tag, "\n\tPeersChanged: ${
                    directServices?.values?.joinToString(" ") { serviceInfo ->
                        "${serviceInfo.id} ${serviceInfo.unique} ${serviceInfo.localServerPort}"
                    }
                }")

                nextEventList = listOf(WTWiFiEvent.WTWiFi.MergePeersServicesInfo)
                copy(directServices = directServices ?: this.directServices)
            }

            is WTWiFiEvent.WTWiFi.LocalServerPort -> {
                event.value!!
                copy(localServerPort = event.value)
            }

            WTWiFiEvent.WTWiFi.Timeout,
            WTWiFiEvent.WTWiFi.Default -> {
                processTick()
                processDefault()
            }

            WTWiFiEvent.WTWiFi.MergePeersServicesInfo -> {
                copy(directWTPeers = mergePeersServicesInfo(),
                    p2pPeers = emptyList())
            }

            else -> {
                logdAppend(tag, "\n\tUnprocessed transition event")
                this
            }
        }

        newWifiDB.nextEventList = nextEventList

        logdAppend(tag, "\n\tnextEvent: ${newWifiDB.nextEventList}")

        logd(tag)

        return newWifiDB
    }

    fun processTick() {
        logdAppend(tag, "\n\ttick: $tick")
        if (tick > 0) tick--
        if ((tick == 0) && isReady) {
            tick = restartChannelTimeout
        }
    }

    fun processDefault(): WTWiFiDB {
        val tag = "processDefault/${randomString(2U)}"

        return if (0 != wifiErrorTick()) {
            this
        } else {
            processEnabledState()
        }
    }

    fun processEnabledState(): WTWiFiDB {
        val tag = "processEnabled/${randomString(2U)}"
        val currentState = state

        logd(tag, "tick: $tick state: ${state.toString()}")

        return when (currentState) {
            is WTWiFiState.Enabled -> {
                var peersDiscovery: Boolean? = null
                var serviceDiscovery: Boolean? = null
                var advertiseLocalService: Boolean? = null
                var connecting: Boolean? = null

                if (!state.peersDiscovery) {
                    peersDiscovery = true
                    serviceDiscovery = false
                    advertiseLocalService = true
                    tick = restartChannelTimeout
                } else if (!isReady) {
                    if (isWTServicePeerPresent && !isGroupFormed && !state.connecting) {
                        logd(tag, "directWTPeers: $directWTPeers")
                        connecting = true
                    }

                    if (!state.serviceDiscovery) {
                        serviceDiscovery = true
                    }

                    if (state.serviceDiscovery && ((tick % serviceDiscoveryCycle) == 0)) {
                        serviceDiscovery = false
                    }

                    if (!state.advertiseLocalService && !isGroupFormed) {
                        advertiseLocalService = true
                    }

                    if (state.advertiseLocalService && !isGroupFormed && ((tick % advLocalServiceCycle) == 0)) {
                        advertiseLocalService = false
                    }

                    if (state.advertiseLocalService && isGroupFormed && !isGroupOwner) {
                        advertiseLocalService = false
                    }
                } else {
                    /*
                    if (isGroupOwner && state.advertiseLocalService && ((tick % advLocalServiceCycle) == 0)) {
                        advertiseLocalService = false
                    }

                    if (isGroupOwner && !state.advertiseLocalService) {
                        advertiseLocalService = true
                    }

                    if (!isGroupOwner && state.advertiseLocalService) {
                        advertiseLocalService = false
                    }
                    */

                    if (state.advertiseLocalService && ((tick % advLocalServiceCycle) == 0)) {
                        advertiseLocalService = false
                    }

                    if (!state.advertiseLocalService) {
                        advertiseLocalService = true
                    }

                    if (state.serviceDiscovery) {
                        serviceDiscovery = false
                    }
                }

                if ((peersDiscovery != null) || (serviceDiscovery != null) || (advertiseLocalService != null)) {
                    nextEventList = buildList {
                        peersDiscovery?.let { add(WTWiFiEvent.WTWiFi.Command.PeersDiscovery(it)) }
                        serviceDiscovery?.let { add(WTWiFiEvent.WTWiFi.Command.ServiceDiscovery(it)) }
                        advertiseLocalService?.let { add(WTWiFiEvent.WTWiFi.Command.AdvertiseLocalService(it)) }
                    }
                }
                logd(tag, "nextEvent: $nextEventList")

                if ((connecting != null) || (peersDiscovery != null) || (serviceDiscovery != null) || (advertiseLocalService != null)) {
                    copy(
                        state = WTWiFiState.Enabled(
                            connecting ?: state.connecting,
                            peersDiscovery ?: state.peersDiscovery,
                            serviceDiscovery ?: state.serviceDiscovery,
                            advertiseLocalService ?: state.advertiseLocalService
                        )
                    )
                } else {
                    this
                }
            }

            else -> {
                this
            }
        }
    }

    fun restartChannel() {
        tick = 0
    }
    fun resetChannelCountdown() {
        tick = restartChannelTimeout
    }

    val restartChannel: Boolean
        get() = (0 == tick)
    val isConnected: Boolean
        get() = (
                isGroupFormed &&
                null != localServerPort &&
                null != localIp
                )

    val isReady: Boolean
        get() = (
                isGroupFormed &&
                null != localServerPort &&
                null != localIp &&
                null != groupServerPort
                )

    val restartCountDownOn: Boolean
        get() = run {
            val tag = "restartCountDownOn"
            logd(
                tag,
                "!isConnected: ${!isConnected} " +
                        "directWTPeers: ${directWTPeers.isEmpty()} " +
                        "directServices: ${directServices.isEmpty()} "
            )
            (!isConnected || directWTPeers.isEmpty())
        }
    val hasWifiPermissions: Boolean
        get() = (state != WTWiFiState.Disabled(false))
    val isWifiEnabled: Boolean
        get() = (state is WTWiFiState.Enabled)
    val isGroupOwner: Boolean
        get() = ((true == p2pInfo?.groupFormed) && p2pInfo.isGroupOwner)
    val isGroupFormed: Boolean
        get() = (true == p2pInfo?.groupFormed)
    val groupIpAddress: InetAddress?
        get() = p2pInfo?.groupOwnerAddress
    val networkName: String?
        get() = groupInfo?.networkName
    val clientList: List<WifiP2pDevice>?
        get() = groupInfo?.clientList?.toList()
    val groupInterface: String?
        get() = groupInfo?.`interface`
    val groupInterfaceIpAddress: InetAddress?
        get() = groupInterface?.let { getInterfaceIpv4Address(it) }

    val groupOwnerName: String?
        get() = (if (isGroupOwner) thisDevice?.deviceName else groupInfo?.owner?.deviceName)
    val groupOwnerDevice: WifiP2pDevice?
        get() = if (isGroupOwner) thisDevice else groupInfo?.owner
    val localIp: InetAddress?
        get() = groupInfo?.`interface`?.let { iFace ->
            getInterfaceIpv4Address(iFace)
        }
    val groupOwner: WTWifiDirectPeerInfo?
        get() = let { _ ->
            val p2pOwner = if (isGroupOwner) thisDevice else groupInfo?.owner
            directWTPeers[p2pOwner?.uniqueWifiId()]
                ?: p2pOwner?.let { device -> WTWifiDirectPeerInfo(device) }
        }
    val groupServerPort: Int?
        get() =
            (if (isGroupOwner) (localServerPort)
            else if (isGroupFormed) (directWTPeers[groupOwnerDevice?.uniqueWifiId()]?.serviceInfo?.localServerPort?.toInt())
            else (null))
    val isWTServicePeerPresent: Boolean
        get() = directWTPeers.values.any { it.wtService }
    val localServiceRecord: Map<String, String>?
        get() =
            if (localServerPort == null)
                null
            else
                mapOf(
                    WT_SERVICE_WALKIETALKIE to WT_SERVICE_WALKIETALKIE,
                    WT_SERVICE_ID to deviceId,
                    WT_SERVICE_UNIQUE to deviceUnique,
                    WT_SERVICE_RND to randomString(8U),
                    WT_SERVICE_LOCAL_SERVER_PORT to localServerPort.toString()
                )
    val cachedServiceRecord: Map<String, String>?
        get() =
            if ((state is WTWiFiState.Enabled) && state.advertiseLocalService)
                localServiceRecord
            else
                null
    val deviceId: String
        get() = nodeId.id()
    val deviceUnique: String
        get() = nodeId.unique()

    val connectToDevice: WTWifiDirectPeerInfo?
        get() = run {
            connectToDeviceCached?.let { cached ->
                if (cached !in directWTPeers.values) {
                    connectToDeviceCached = null
                }
            }

            if (connectToDeviceCached?.p2pConnection == P2pConnection.InProgress) {
                return@run connectToDeviceCached
            }
            connectToDeviceCached = selectNextConnectToDevice()
            connectToDeviceCached
        }

    private fun selectNextConnectToDevice():  WTWifiDirectPeerInfo? {
        if (isReady)
            return null
        
        if (groupOwner?.wtService != null && !isGroupOwner) {
            return groupOwner
        }
        
        directWTPeers.values.forEach { peer ->
            if (peer.device == thisDevice) {
                error("KBOOM1")
            }

            if (peer.device.uniqueWifiId() == thisDevice?.uniqueWifiId()) {
                error("KBOOM2")
            }

            if (peer.device.deviceName == thisDevice?.deviceName) {
                error("KBOOM3")
            }

            if (peer.device.deviceAddress == thisDevice?.deviceName) {
                error("KBOOM3")
            }

            if (!peer.wtService) {
                peer.p2pConnection = P2pConnection.NoWTService
                return@forEach
            }
            when (peer.p2pConnection) {
                P2pConnection.Null,
                P2pConnection.NotConnected,
                P2pConnection.NoWTService -> {
                    peer.p2pConnection = P2pConnection.NotConnected
                    return@selectNextConnectToDevice peer
                }
                P2pConnection.Fail,
                P2pConnection.Timeout -> {
                    peer.p2pConnection = P2pConnection.Retry
                    peer.cip.startRandom()
                }
                P2pConnection.Retry -> {
                    if (0 == peer.cip.tick())
                        peer.p2pConnection = P2pConnection.NotConnected
                }
                P2pConnection.InProgress -> {
                    error("Should not get here")
                }
                /*
                P2pConnection.NoWTService -> {
                    peer.p2pConnection = P2pConnection.NotConnected
                }
                */
                P2pConnection.Connected -> { }
            }
        }
        return null
    }

    fun reset(): WTWiFiDB = copy(
            nodeId = this.nodeId,
            state = WTWiFiState.Disabled(),
            thisDevice = this.thisDevice,
            p2pInfo = null,
            groupInfo = null,
            localServerPort = this.localServerPort,
            p2pPeers = emptyList(),
            directWTPeers = emptyMap(),
            directServices = emptyMap(),
            connectToDeviceCached = null,
            tick = restartChannelTimeout,
            cycle = CYCLE + Random.nextInt(CYCLE / 2)
        )

    fun mergePeersServicesInfo(): Map<String, WTWifiDirectPeerInfo> {
        val tag = "mergePeersServicesInfo/${randomString(2u)}"

        logdAppend(tag, "Entry: \n\t")

        val newDirectWifiPeers = directWTPeers.toMutableMap()

        p2pPeers.forEach { device ->
            newDirectWifiPeers[device.uniqueWifiId()] =
                newDirectWifiPeers[device.uniqueWifiId()] ?: WTWifiDirectPeerInfo(device)
            val wifiPeer = newDirectWifiPeers[device.uniqueWifiId()]!!

            val wtService = directServices[device.uniqueWifiId()]
            wifiPeer.serviceInfo = wtService ?: wifiPeer.serviceInfo

            logdAppend(tag, "[${thisDevice?.deviceName} ${device.uniqueWifiId()}  ${device.deviceName}] ")
        }

        logd(tag, "\nExit")

        return newDirectWifiPeers
    }
}
