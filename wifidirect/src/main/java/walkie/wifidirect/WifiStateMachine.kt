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
    NoService,
    NotConnected,
    InProgress,
    Timeout,
    Connected,
    Retry,
    Fail
}

interface WifiErrorTrackerInt {
    val op: String
    val err: WifiDirectResult.Error
    val coolingDown: Boolean
    val description: String
}

class WifiErrorTracker(override val op: String, override val err: WifiDirectResult.Error): WifiErrorTrackerInt{
    companion object {
        const val MAX = 17
    }
    private var countDown: CountDown = CountDown(MAX)
    private var age: Int = 0

    init {
        if (err == WifiDirectResult.Error.P2p.Busy) {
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

data class WifiDirectServiceInfo (
    var id: String,
    var unique: String,
    var rnd: String,
    var localServerPort: String
)

data class WifiDirectPeerInfo (
    val device: WifiP2pDevice,
    var p2pConnection: P2pConnection = P2pConnection.Null,
    var serviceInfo: WifiDirectServiceInfo? = null,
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
    val hasService: Boolean
        get() = (serviceInfo != null)

    val cip = CountDown(CIP)
}

internal fun WifiP2pDevice.uniqueWifiId(): String {
    return ("${this.deviceName}.${this.deviceAddress}")
}

interface WifiDirectEnv {
    fun checkWifiPermissions(): Boolean
}

interface WifiEnabledInt<T> {
    val connecting: T
    val peersDiscovery: T
    val serviceDiscovery: T
    val advertiseLocalService: T
}

sealed class WifiEvent {
    val description: String
        get() = "${jvmEnclosingClassSimpleName()}.${simpleNameOrJvm()}"
    override fun toString(): String {
        return description
    }

    sealed class Wifi: WifiEvent() {
        object Timeout: Wifi()
        object Default: Wifi()
        object WifiStop: Wifi()
        object PeersDiscoveryStart: Wifi()
        object PeersDiscoveryStop: Wifi()
        data class LocalServerPort(val value: Int? = null): Wifi()
        object MergePeersServicesInfo: Wifi()

        sealed class Command: WifiEvent() {
            data class CancelConnect(val apply: Boolean = true): Command()
            data class PeersDiscovery(val enable: Boolean = true): Command()
            data class ServiceDiscovery(val enable: Boolean = true): Command()
            data class AdvertiseLocalService(val enable: Boolean = true): Command()
        }
    }

    sealed class P2p: WifiEvent() {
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

sealed class WifiState {
    val description: String
        get() = "${jvmEnclosingClassSimpleName()}.${simpleNameOrJvm()}"
    override fun toString(): String {
        return description
    }
    data class Disabled (
        val wifiPermissions: Boolean = false,
    ) : WifiState()

    data class Enabled(
        override val connecting: Boolean = false,
        override val peersDiscovery: Boolean = false,
        override val serviceDiscovery: Boolean = false,
        override val advertiseLocalService: Boolean = false,
    ): WifiEnabledInt<Boolean>, WifiState()
}

data class WifiDB(
    val nodeId: NodeIdInt,
    val state: WifiState,
    val thisDevice: WifiP2pDevice? = null,
    val p2pInfo: WifiP2pInfo? = null,
    val groupInfo: WifiP2pGroup? = null,
    val localServerPort: Int? = null,
    val p2pPeers: List<WifiP2pDevice> = emptyList(),
    val directPeers: Map<String, WifiDirectPeerInfo> = emptyMap(),
    val directServices: Map<String, WifiDirectServiceInfo> = emptyMap(),
    private var connectToDeviceCached: WifiDirectPeerInfo? = null,
    var tick: Int = 0,
    private var cycle: Int  = CYCLE + Random.nextInt(CYCLE / 2),
    private var errTracker: WifiErrorTracker? = null,
) : LoggingApi by Logging {
    companion object {
        const val TAG = "WifiDB"
        val tagKClass = WifiDB::class
        const val CYCLE = 7
        const val SERVICE_WALKIETALKIE = "WalkieTalkie"
        const val SERVICE_WALKIETALKIE_GO = "WalkieTalkieGO"
        const val SERVICE_ID = "PeerId"
        const val SERVICE_UNIQUE = "PeerUnique"
        const val SERVICE_RND = "Rnd"
        const val SERVICE_LOCAL_SERVER_PORT = "LocalServerPort"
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

    private var nextEventList: List<WifiEvent> = emptyList()

    fun consumeNextEvents(): List<WifiEvent> =
        nextEventList.also {
            nextEventList = emptyList()
        }

    fun wifiError(op: String, err: WifiDirectResult.Error) {
        errTracker = WifiErrorTracker(op, err)
    }

    fun eraseP2pError() = run { errTracker = null }

    fun <T>onEngineCoolingDown(block: (WifiErrorTrackerInt) -> T): T? {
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
        event: WifiEvent,
        thisDevice: WifiP2pDevice? = null,
        p2pInfo: WifiP2pInfo? = null,
        groupInfo: WifiP2pGroup? = null,
        p2pPeers: List<WifiP2pDevice> = emptyList(),
        directServices: Map<String, WifiDirectServiceInfo>? = emptyMap()
    ): WifiDB {
        val tag = "transition/${randomString(2U)}"

        logdAppend(tag, "\n\tevent: ${event.description} state: $state")

        val newWifiDB = when (event) {
            WifiEvent.P2p.WifiIsEnabled,
            WifiEvent.P2p.WifiEnabled -> {
                if (state is WifiState.Enabled) {
                    this
                } else {
                    nextEventList = listOf(WifiEvent.Wifi.Default)
                    copy(
                        state = WifiState.Enabled(),
                        thisDevice = thisDevice ?: this.thisDevice
                    )
                }
            }

            is WifiEvent.P2p.WifiDisabled -> {
                if (this.state == WifiState.Disabled(event.wifiPermissions)) {
                    this
                }
                else {
                    copy(state = WifiState.Disabled(event.wifiPermissions))
                }
            }

            WifiEvent.P2p.ThisDeviceChanged -> {
                logdAppend(tag, "\n\tdeviceName: ${thisDevice?.deviceName}")
                copy(
                    thisDevice = thisDevice,
                    groupInfo = groupInfo,
                    directPeers = if (null == groupInfo) emptyMap() else this.directPeers,
                    directServices = if (null == groupInfo) emptyMap() else this.directServices
                )
            }

            WifiEvent.P2p.ConnectionChanged -> {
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
                    directPeers = if (null == groupInfo) emptyMap() else this.directPeers,
                    directServices = if (null == groupInfo) emptyMap() else this.directServices
                )
            }

            WifiEvent.P2p.PeersChanged -> {
                logdAppend(tag,"\n\tPeersChanged: ${
                    p2pPeers.joinToString(" ") { device ->
                        "${device.deviceName} " 
                    }
                }")
                nextEventList = listOf(WifiEvent.Wifi.MergePeersServicesInfo)
                copy(p2pPeers = p2pPeers)
            }

            is WifiEvent.P2p.TxtRecordListener,
            is WifiEvent.P2p.ServiceResponseListener -> {
                logdAppend(tag, "\n\tPeersChanged: ${
                    directServices?.values?.joinToString(" ") { serviceInfo ->
                        "${serviceInfo.id} ${serviceInfo.unique} ${serviceInfo.localServerPort}"
                    }
                }")

                nextEventList = listOf(WifiEvent.Wifi.MergePeersServicesInfo)
                copy(directServices = directServices ?: this.directServices)
            }

            is WifiEvent.Wifi.LocalServerPort -> {
                event.value!!
                copy(localServerPort = event.value)
            }

            WifiEvent.Wifi.Timeout,
            WifiEvent.Wifi.Default -> {
                processTick()
                processDefault()
            }

            WifiEvent.Wifi.MergePeersServicesInfo -> {
                copy(directPeers = mergePeersServicesInfo(),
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

    fun processDefault(): WifiDB {
        val tag = "processDefault/${randomString(2U)}"

        return if (0 != wifiErrorTick()) {
            this
        } else {
            processEnabledState()
        }
    }

    fun processEnabledState(): WifiDB {
        val tag = "processEnabled/${randomString(2U)}"
        val currentState = state

        logd(tag, "tick: $tick state: ${state.toString()}")

        return when (currentState) {
            is WifiState.Enabled -> {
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
                    if (isServicePeerPresent && !isGroupFormed && !state.connecting) {
                        logd(tag, "directPeers: $directPeers")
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
                        peersDiscovery?.let { add(WifiEvent.Wifi.Command.PeersDiscovery(it)) }
                        serviceDiscovery?.let { add(WifiEvent.Wifi.Command.ServiceDiscovery(it)) }
                        advertiseLocalService?.let { add(WifiEvent.Wifi.Command.AdvertiseLocalService(it)) }
                    }
                }
                logd(tag, "nextEvent: $nextEventList")

                if ((connecting != null) || (peersDiscovery != null) || (serviceDiscovery != null) || (advertiseLocalService != null)) {
                    copy(
                        state = WifiState.Enabled(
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
                        "directPeers: ${directPeers.isEmpty()} " +
                        "directServices: ${directServices.isEmpty()} "
            )
            (!isConnected || directPeers.isEmpty())
        }
    val hasWifiPermissions: Boolean
        get() = (state != WifiState.Disabled(false))
    val isWifiEnabled: Boolean
        get() = (state is WifiState.Enabled)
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
    val groupOwner: WifiDirectPeerInfo?
        get() = let { _ ->
            val p2pOwner = if (isGroupOwner) thisDevice else groupInfo?.owner
            directPeers[p2pOwner?.uniqueWifiId()]
                ?: p2pOwner?.let { device -> WifiDirectPeerInfo(device) }
        }
    val groupServerPort: Int?
        get() =
            (if (isGroupOwner) (localServerPort)
            else if (isGroupFormed) (directPeers[groupOwnerDevice?.uniqueWifiId()]?.serviceInfo?.localServerPort?.toInt())
            else (null))
    val isServicePeerPresent: Boolean
        get() = directPeers.values.any { it.hasService }
    val localServiceRecord: Map<String, String>?
        get() =
            if (localServerPort == null)
                null
            else
                mapOf(
                    SERVICE_WALKIETALKIE to SERVICE_WALKIETALKIE,
                    SERVICE_ID to deviceId,
                    SERVICE_UNIQUE to deviceUnique,
                    SERVICE_RND to randomString(8U),
                    SERVICE_LOCAL_SERVER_PORT to localServerPort.toString()
                )
    val cachedServiceRecord: Map<String, String>?
        get() =
            if ((state is WifiState.Enabled) && state.advertiseLocalService)
                localServiceRecord
            else
                null
    val deviceId: String
        get() = nodeId.id()
    val deviceUnique: String
        get() = nodeId.unique()

    val connectToDevice: WifiDirectPeerInfo?
        get() = run {
            connectToDeviceCached?.let { cached ->
                if (cached !in directPeers.values) {
                    connectToDeviceCached = null
                }
            }

            if (connectToDeviceCached?.p2pConnection == P2pConnection.InProgress) {
                return@run connectToDeviceCached
            }
            connectToDeviceCached = selectNextConnectToDevice()
            connectToDeviceCached
        }

    private fun selectNextConnectToDevice():  WifiDirectPeerInfo? {
        if (isReady)
            return null
        
        if (groupOwner?.hasService != null && !isGroupOwner) {
            return groupOwner
        }
        
        directPeers.values.forEach { peer ->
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

            if (!peer.hasService) {
                peer.p2pConnection = P2pConnection.NoService
                return@forEach
            }
            when (peer.p2pConnection) {
                P2pConnection.Null,
                P2pConnection.NotConnected,
                P2pConnection.NoService -> {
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
                P2pConnection.NoService -> {
                    peer.p2pConnection = P2pConnection.NotConnected
                }
                */
                P2pConnection.Connected -> { }
            }
        }
        return null
    }

    fun reset(): WifiDB = copy(
            nodeId = this.nodeId,
            state = WifiState.Disabled(),
            thisDevice = this.thisDevice,
            p2pInfo = null,
            groupInfo = null,
            localServerPort = this.localServerPort,
            p2pPeers = emptyList(),
            directPeers = emptyMap(),
            directServices = emptyMap(),
            connectToDeviceCached = null,
            tick = restartChannelTimeout,
            cycle = CYCLE + Random.nextInt(CYCLE / 2)
        )

    fun mergePeersServicesInfo(): Map<String, WifiDirectPeerInfo> {
        val tag = "mergePeersServicesInfo/${randomString(2u)}"

        logdAppend(tag, "Entry: \n\t")

        val newDirectWifiPeers = directPeers.toMutableMap()

        p2pPeers.forEach { device ->
            newDirectWifiPeers[device.uniqueWifiId()] =
                newDirectWifiPeers[device.uniqueWifiId()] ?: WifiDirectPeerInfo(device)
            val wifiPeer = newDirectWifiPeers[device.uniqueWifiId()]!!

            val hasService = directServices[device.uniqueWifiId()]
            wifiPeer.serviceInfo = hasService ?: wifiPeer.serviceInfo

            logdAppend(tag, "[${thisDevice?.deviceName} ${device.uniqueWifiId()}  ${device.deviceName}] ")
        }

        logd(tag, "\nExit")

        return newDirectWifiPeers
    }
}
