package walkie.wifidirect

import android.annotation.SuppressLint
import android.content.Intent
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pConfig.GROUP_OWNER_INTENT_MIN
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pGroup
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.net.wifi.p2p.WifiP2pManager.Channel
import android.net.wifi.p2p.WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION
import android.net.wifi.p2p.WifiP2pManager.WIFI_P2P_DISCOVERY_CHANGED_ACTION
import android.net.wifi.p2p.WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION
import android.net.wifi.p2p.WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION
import android.net.wifi.p2p.WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import walkie.talkie.api.WTBusMessage
import walkie.talkie.api.WTBusMessageApi
import walkie.talkie.api.WTBusEvent
import walkie.talkie.api.wtmodule.WTModuleOpModApi
import walkie.talkie.runtime.WTModuleOpMod
import walkie.talkie.api.WTMessageBusId
import walkie.talkie.api.wtdebug.wtError
import walkie.talkie.api.wtsystem.NodeIdInt
import walkie.talkie.api.WTMessageBusApi
import walkie.talkie.api.wtmodule.WTModOpMod
import walkie.talkie.runtime.WTMessageBus
import walkie.talkie.api.WTRemoteCallApi
import walkie.talkie.runtime.WTRemoteCall
import walkie.talkie.api.wtmodule.getPropVal
import walkie.util.GenericList
import walkie.util.Logging
import walkie.util.Mailbox
import walkie.util.MailboxData
import walkie.util.api.LoggingApi
import walkie.util.logd
import walkie.util.logdAppend
import walkie.util.logging
import walkie.util.randomString
import walkie.wifidirect.WifiDB.Companion.SERVICE_ID
import walkie.wifidirect.WifiDB.Companion.SERVICE_LOCAL_SERVER_PORT
import walkie.wifidirect.WifiDB.Companion.SERVICE_RND
import walkie.wifidirect.WifiDB.Companion.SERVICE_UNIQUE
import walkie.wifidirect.WifiDB.Companion.SERVICE_WALKIETALKIE
import walkie.wifidirect.WifiDirectResult.Error.App.ChannelNotInitialized.dataOrNull
import java.net.InetAddress
import kotlin.math.max
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

class WifiDirectManager(
    val manager: WifiP2pManager,
    val node: NodeIdInt,
    val scope: CoroutineScope,
    private val _busMux: WTMessageBus = WTMessageBus(),
    private val _callMap: WTRemoteCall = WTRemoteCall(),
    private val _moduleOp: WTModuleOpModApi = WTModuleOpMod(_busMux, _callMap),
) : LoggingApi by Logging,
    WTModuleOpModApi by _moduleOp,
    WTMessageBusApi by _busMux,
    WTRemoteCallApi by _callMap {

    companion object {
        const val TAG = "WifiDirectManager"
        val tagKClass = WifiDirectManager::class
    }

    private var wifiDirect: WifiDirect? = null
    private val wifiDirectEnv = object : WifiDirectEnv {
        override fun checkWifiPermissions(): Boolean {
            return this@WifiDirectManager.checkWifiPermissions()
        }
    }

    fun attachChannel(channel: Channel) {
        wifiDirect = WifiDirect(manager, channel, wifiDirectEnv)
    }

    fun checkWifiPermissions(): Boolean {
        /* return (true == typedCall<Boolean>(RemoteCallId.RcCheckWifiDirectPermissions)) */
        /* return (true == (get(WTModOpArg.Prop.WifiPerm) as? WTModOpArg.Out<Boolean>)?.value) */
        val hasWifiPermissions = getPropVal<Boolean>(WTModOpMod.Prop.WifiPerm)
        return hasWifiPermissions ?: run {
            wtError(TAG, "checkWifiPermissions returned NULL: Check callback register.")
            false
        }
    }

    fun requestWifiPermissions() {
        /* remoteCall(RemoteCallId.RcRequestWifiDirectPermissions) */
        execute(WTModOpMod.Cmd.WifiPermRequest)
    }

    val deviceUid: String
        get() = node.uid()

    private var mainLoopJob: Job? = null

    private val mainLoopInbox = Mailbox<WifiEvent>(10)

    var wifi = WifiDB(
        nodeId = node,
        state = WifiState.Disabled(wifiPermissions = false)
    )

    val isWifiP2pEnabled: Boolean
        get() = wifi.isWifiEnabled

    val directPeers: Map<String, WifiDirectPeerInfo>
        get() = wifi.directPeers

    val directWifiServices: Map<String, WifiDirectServiceInfo>
        get() = wifi.directServices

    val wifiP2pInfo: WifiP2pInfo?
        get() = wifi.p2pInfo

    val groupOwner: WifiDirectPeerInfo?
        get() = wifi.groupOwner

    val thisDevice: WifiP2pDevice?
        get() = wifi.thisDevice

    val localServiceRecord: Map<String, String>?
        get() = wifi.localServiceRecord

    val cachedServiceRecord: Map<String, String>?
        get() = wifi.cachedServiceRecord

    val localIp: InetAddress?
        get() = wifi.localIp

    val localServerPort: Int?
        get() = wifi.localServerPort

    val groupServerPort: Int?
        get() = wifi.groupServerPort

    val isGroupOwner: Boolean
        get() = wifi.isGroupOwner

    val isGroupFormed: Boolean
        get() = wifi.isGroupFormed

    val groupIp: InetAddress?
        get() = wifi.groupIpAddress

    val groupOwnerName: String?
        get() = wifi.groupOwnerName

    val deviceId: String
        get() = node.id()

    val connectToDevice: WifiDirectPeerInfo?
        get() = wifi.connectToDevice

    val channelCountdown
        get() = wifi.tick

    val isConnectingAllowed: Boolean
        get() = ((wifi.state is WifiState.Enabled) && (wifi.isServicePeerPresent))

    val isConnectedToGroup: Boolean
        get() = wifi.isConnected

    fun shouldRestartChannel(yes: Boolean? = null): Boolean {
        if (yes == true) {
            wifi.restartChannel()
        }
        return wifi.restartChannel
    }

    init {
        logging(true)

        subscribe(
            to = WTModOpMod.To.Wifi,
            onEvent = WTModOpMod.OnEvent(scope = scope, onEventCall = { busId, message ->
                onBusMessage(busId, WTBusMessage(message.value!!))
            })
        )
    }

    override suspend fun onBusMessage(
        busId: WTMessageBusId,
        msg: WTBusMessageApi
    ) {
        val tag = "channelOnReceive/${randomString(2U)}"

        logd(tag, "channelId: $busId inputType: ${msg.type}")
        when (busId) {
            WTMessageBusId.ToWifi -> {
                when (val event = msg.data) {
                    is WTBusEvent.WifiBroadcastReceiver -> {
                        processBcastReceiverMessage(event.intent)
                    }

                    is WTBusEvent.LocalServerPort -> {
                        mainLoopInbox.send(WifiEvent.Wifi.LocalServerPort(event.port))
                    }

                    else -> {
                        throw (NotImplementedError("$tag: channelOnReceive: channelId: $busId: inputType: $msg.type Not Implemented "))
                    }
                }
            }

            else -> {
                throw (NotImplementedError("$tag: channelOnReceive: channelId: $busId: inputType: $msg.type Not Implemented "))
            }
        }
    }

    fun resetData() {
        val tag = "resetData/${randomString(2u)}"
        logd(tagKClass, tag, "Entry")

        send(
            to = WTModOpMod.To.Comm,
            modMsg = WTModOpMod.Msg(
                event = WTBusEvent.GroupInfo(null, null, null)
            )
        )

        mainLoopJob?.cancel()
        mainLoopJob = null
        wifi = wifi.reset()
    }

    suspend fun requestPeersInfo(): GenericList<WifiP2pDevice> {
        val tag = "requestPeersInfo/${randomString(2u)}"

        logd(tag, "Entry")

        val newPeersList = GenericList<WifiP2pDevice>()
        wifiDirect?.requestPeersInfo()?.dataOrNull()?.deviceList?.let { newPeersList.addAll(it) }

        return newPeersList
    }

    suspend fun requestDeviceInfo(): WifiP2pDevice? {
        val tag = "requestDeviceInfo/${randomString(2u)}"

        val device = wifiDirect?.requestDeviceInfo()?.dataOrNull()

        logd(
            tag, "device:" +
                    "\n\t\t\t\tGO: ${device?.isGroupOwner}" +
                    "\n\t\t\t\tdeviceName: ${device?.deviceName}" +
                    "\n\t\t\t\tdeviceAddress${device?.deviceAddress}"
        )

        return device
    }

    suspend fun requestGroupInfo(): WifiP2pGroup? {
        val tag = "requestGroupInfo/${randomString(2u)}"
        return wifiDirect?.requestGroupInfo()?.dataOrNull()
    }

    suspend fun removeGroup() {
        val tag = "removeGroup/${randomString(2u)}"

        val wifiDirect = wifiDirect ?: run {
            wtError(tag, "wifiDirect is null")
            return
        }

        wifiDirectP2pAction(
            tag,
            "Success removing group",
            "Failed removing group}",
        ) {
            wifiDirect.removeGroup()
        }
    }

    suspend fun connect(
        device: WifiP2pDevice,
        config: WifiP2pConfig
    ): P2pConnection {
        val tag = "connect: ${randomString(2u)}"

        logd(tag, "Connecting to ${device.uniqueWifiId()}")

        val wifiDirect = wifiDirect ?: run {
            wtError(tag, "wifiDirect is null")
            return P2pConnection.Fail
        }

        return when (wifiDirectP2pAction(
            tag,
            "Success connecting to ${device.uniqueWifiId()}",
            "Failed connecting to ${device.uniqueWifiId()}",
            ignoreP2pError = false
        ) {
            wifiDirect.connect(device, config)
        }) {
            WifiDirectResult.Success -> {
                P2pConnection.InProgress
            }

            else -> {
                P2pConnection.Fail
            }
        }
    }

    suspend fun cancelConnect() {
        val tag = "cancelConnect/${randomString(2u)}"

        val wifiDirect = wifiDirect ?: run {
            wtError(tag, "wifiDirect is null")
            return
        }

        wifiDirectP2pAction(
            tag,
            "Success canceling connect",
            "Failed canceling connect",
        ) {
            wifiDirect.cancelConnect()
        }
    }

    suspend fun connectTo(device: WifiDirectPeerInfo): P2pConnection {
        val tag = "connectTo/${randomString(2u)}"

        logd(tag, "connect to ${device.uniqueWifiId} ${device.hasService} ${device.p2pConnection}")

        if (device.name == deviceUid) {
            logd(tag, "Connecting to self: ${device.name}/${device.address} == $deviceUid")
            throw (Exception("$tag Connecting to self: ${device.name}/${device.address} == $deviceUid"))
        }

        when (device.p2pConnection) {
            P2pConnection.NoService -> {
                if (device.hasService) {
                    device.p2pConnection = P2pConnection.NotConnected
                }
            }

            P2pConnection.Null -> {
                if (!device.hasService) {
                    device.p2pConnection = P2pConnection.NoService
                } else {
                    device.p2pConnection = P2pConnection.NotConnected
                }
            }

            P2pConnection.NotConnected -> {
                device.cip.start()
                val config = WifiP2pConfig().apply {
                    deviceAddress = device.address
                    groupOwnerIntent = GROUP_OWNER_INTENT_MIN
                    wps.setup = WpsInfo.PBC
                }

                device.p2pConnection = connect(device.device, config)
                when (device.p2pConnection) {
                    P2pConnection.InProgress -> {
                        logd(
                            tagKClass,
                            tag,
                            "Connect to: ${device.name}  ${device.address} GO = ${device.isGroupOwner} Success"
                        )
                    }

                    P2pConnection.Fail -> {
                        logd(
                            tagKClass,
                            tag,
                            "Connect to: ${device.name} ${device.address} GO = ${device.isGroupOwner} Failed"
                        )
                    }

                    else -> {
                        throw (NotImplementedError("$tag Connecting to {device.name}  ${device.address} GO = ${device.isGroupOwner} Not Expected result"))
                    }
                }
            }

            P2pConnection.Fail -> {
                wtError(
                    tag,
                    "Connect to: ${device.name} ${device.address} GO = ${device.isGroupOwner} is In Fail. Invalid State"
                )
            }

            P2pConnection.InProgress -> {
                logd(
                    tagKClass,
                    tag,
                    "Connect to: ${device.name} ${device.address} GO = ${device.isGroupOwner} is InProgress connectedToGroup: $isConnectedToGroup",
                )
                if (!isConnectedToGroup) {
                    if (!device.cip.on) {
                        cancelConnect()
                        device.p2pConnection = P2pConnection.Retry
                    } else {
                        device.cip.tick()
                    }
                } else {
                    device.p2pConnection = P2pConnection.Connected
                    device.cip.stop()
                }
            }

            P2pConnection.Connected -> {
                logd(
                    tagKClass,
                    tag,
                    "Connect to: ${device.name} ${device.address} GO = ${device.isGroupOwner} is Already Connected"
                )

                if (!isConnectedToGroup) {
                    device.p2pConnection = P2pConnection.Retry
                    logd(
                        tagKClass,
                        tag,
                        "Connect to: ${device.name} ${device.address} GO = ${device.isGroupOwner} is Connected but there's an anomaly?: " +
                                "localIp: $localIp isGroupFormed: $isGroupFormed groupIp: $groupIp"
                    )
                }
            }

            else -> {
                logd(
                    tagKClass,
                    tag,
                    "Connect to: Connection Status ${device.p2pConnection} NOT handled"
                )
                throw (NotImplementedError("Connect to: Connection Status ${device.p2pConnection} NOT handled"))
            }
        }

        logd(
            tag,
            "Exit connect to ${device.uniqueWifiId} ${device.hasService} ${device.p2pConnection}"
        )

        return device.p2pConnection
    }

    suspend fun requestConnectionInfo(): WifiP2pInfo? {
        return wifiDirect?.requestConnectionInfo()?.dataOrNull()
    }

    suspend fun mainLoop(cadence: Long) {
        val tag = "mainLoop/${randomString(2u)}"
        var p2pInfo: Triple<InetAddress?, InetAddress?, Int?> =
            Triple(groupIp, localIp, groupServerPort)
        var rndDelay = Random.nextLong(50)

        while (scope.isActive) {
            checkGroupInfoChange(p2pInfo, Triple(groupIp, localIp, groupServerPort))
            p2pInfo = Triple(groupIp, localIp, groupServerPort)

            continuousOp()

            rndDelay = max(Random.nextLong(50 + rndDelay), 75)
            val event = when (val v = mainLoopInbox.await((cadence + rndDelay).milliseconds)) {
                is MailboxData.Message -> {
                    v.value
                }

                MailboxData.Timeout -> {
                    WifiEvent.Wifi.Timeout
                }
            }

            processEvent(event)

            if (shouldRestartChannel()) {
                logd(tag, "Restart channel")
                break
            }
        }

        stop()
    }

    suspend fun processEvent(event: WifiEvent) {
        val tag = "processEvent/${randomString(2u)}"
        var logStr = "\n\tevent: ${event.description}"

        logd(tag, event.description)

        when (event) {
            is WifiEvent.Wifi.LocalServerPort -> {
                wifi = wifi.transition(event)
            }

            WifiEvent.Wifi.MergePeersServicesInfo -> {
                wifi = wifi.transition(event)
            }

            WifiEvent.Wifi.Default,
            WifiEvent.Wifi.Timeout -> {
                wifi = wifi.transition(event)
                processEventTimeout()
            }

            is WifiEvent.P2p.WifiDisabled -> {
                wifi = wifi.transition(event)
                if (!wifi.hasWifiPermissions) requestWifiPermissions()
            }

            WifiEvent.P2p.WifiIsEnabled,
            WifiEvent.P2p.WifiEnabled -> {
                logStr += "\n\tP2P state changed to enabled"
                wifi = wifi.transition(
                    event,
                    thisDevice = requestDeviceInfo()
                )
            }

            WifiEvent.P2p.PeersChanged -> {
                logStr += "\n\tP2P peers changed"
                wifi = wifi.transition(
                    event,
                    p2pPeers = requestPeersInfo()
                )
            }

            WifiEvent.P2p.ConnectionChanged -> {
                val p2pInfo = requestConnectionInfo()
                logStr += "\n\tP2P Connection changed: groupFormed: ${p2pInfo?.groupFormed} isGroupOwner: ${p2pInfo?.isGroupOwner}"
                wifi = wifi.transition(
                    event,
                    p2pInfo = p2pInfo,
                    thisDevice = requestDeviceInfo(),
                    groupInfo = requestGroupInfo()
                )
            }

            WifiEvent.P2p.ThisDeviceChanged -> {
                logd(tag, "P2P this device changed")
                logStr += "\n\tP2P this device changed"
                wifi = wifi.transition(
                    event,
                    thisDevice = requestDeviceInfo(),
                    groupInfo = requestGroupInfo()
                )
            }

            is WifiEvent.P2p.TxtRecordListener -> {
                logStr += "\n\tP2P Process TxtRecordListener info"
                wifi = wifi.transition(
                    event,
                    directServices = dnsSdTxtRecordListener(
                        event.fullDomain,
                        event.record,
                        event.device
                    )
                )
            }

            is WifiEvent.P2p.ServiceResponseListener -> {
                logStr += "\n\tP2P Process ServiceResponseListener info"
                /*
                wtWiFi = wifi.transition(
                    event,
                    directServices = dnsSdServiceResponseListener(event.instanceName, event.registrationType, event.resourceType))
                */
            }

            is WifiEvent.Wifi.Command.AdvertiseLocalService -> {
                if (event.enable) {
                    addLocalService(removeFirst = true)
                } else {
                    removeLocalService()
                }
            }

            is WifiEvent.Wifi.Command.ServiceDiscovery -> {
                if (event.enable) {
                    addServiceRequest(removeFirst = true)
                    discoverServices()
                }
            }

            is WifiEvent.Wifi.Command.CancelConnect -> {
                if (event.apply) {
                    logStr += "\n\tRequest removing group"
                    cancelConnect()
                }
            }

            else -> {
                logStr += "\n\tUnprocessed WifiD Event: ${event.toString()}"
            }
        }

        wifi.onEngineCoolingDown { errInfo ->
            logStr += "\n\tGot P2p Action Error: ${errInfo.description}"
        } ?: run {
            wifi.consumeNextEvents().forEach { nEvent ->
                mainLoopInbox.send(nEvent)
            }
        }

        logd(tag, logStr)
    }

    fun continuousOp() {
        val tag = "continuousOp/${randomString(2u)}"
        logd(
            tag, "\n\tthisDevice: ${thisDevice?.deviceName}" +
                    "\n\tisWifiP2pEnabled: $isWifiP2pEnabled" +
                    "\n\tisGroupFormed: $isGroupFormed" +
                    "\n\tchannelCountdown: $channelCountdown" +
                    "\n\tdeviceName = ${deviceId}/${deviceUid}" +
                    "\n\tlocalIp = ${this.localIp}"
        )

        send(
            to = WTModOpMod.To.Activity,
            modMsg = WTModOpMod.Msg(
                event = WTBusEvent.WifiDebugInfoMessage(wifiDirectInfo())
            )
        )
    }

    suspend fun processWifiPermissions(): Boolean {
        val currentP2pPermissions = checkWifiPermissions()

        if (currentP2pPermissions != wifi.hasWifiPermissions) {
            mainLoopInbox.send(WifiEvent.P2p.WifiDisabled(currentP2pPermissions))
        }

        return currentP2pPermissions
    }

    suspend fun processEventTimeout() {
        val tag = "processEventTimeout/${randomString(2u)}"

        logd(tag, "Entry")

        if (!processWifiPermissions()) {
            logd(tag, "Not enough Wifi permissions.")
            return
        }

        if (!isWifiP2pEnabled) {
            logd(tag, "Wifi State machine is Disabled. Requesting system state.")
            val wifiDirect = wifiDirect ?: run {
                wtError(tag, "wifiDirect is null")
                return
            }
            if (wifiDirect.isP2pStateEnabled()) {
                mainLoopInbox.send(WifiEvent.P2p.WifiIsEnabled)
            }
            return
        }

        wifi.onEngineCoolingDown {
            logd(tag, "Wifi Engine cooling down after Busy error.")
            return@onEngineCoolingDown
        }?.let {
            return it
        }

        connectToPeers()
    }

    suspend fun mainLoopInit() {
        val tag = "mainLoopInit/${randomString(2u)}"

        send(
            to = WTModOpMod.To.Activity,
            modMsg = WTModOpMod.Msg(
                event = WTBusEvent.WifiDebugInfoMessage(wifiDirectInfo())
            )
        )

        cancelConnect()
        removeGroup()
        clearAllServices()

        send(
            to = WTModOpMod.To.Comm,
            modMsg = WTModOpMod.Msg(
                event = WTBusEvent.GroupInfo(null, null, null)
            )
        )

        initServices()
    }

    fun checkGroupInfoChange(
        oldInfo: Triple<InetAddress?, InetAddress?, Int?>,
        newInfo: Triple<InetAddress?, InetAddress?, Int?>
    ) {
        val tag = "checkGroupInfoChange/${randomString(2u)}"

        val (oldGroupIp, oldLocalIp, oldGroupServerPort) = oldInfo
        val (groupIp, localIp, groupServerPort) = newInfo

        logd(
            tag, "\ngroupIp: $oldGroupIp -> $groupIp" +
                    "\nlocalIp: $oldLocalIp -> $localIp" +
                    "\nserverPort: $oldGroupServerPort -> $groupServerPort" +
                    "\ngroupOwnerName: $groupOwnerName" +
                    "\nisGroupOwner: $isGroupOwner"
        )

        if (oldInfo == newInfo) {
            return
        }

        if (oldInfo != newInfo) {
            var localIpAlreadyChanged = false
            if (null == groupIp) {
                logd(
                    tag,
                    "Group info changed(Null): groupIp: $oldGroupIp -> $groupIp localIp: $oldLocalIp -> $localIp"
                )
                send(
                    to = WTModOpMod.To.Comm,
                    modMsg = WTModOpMod.Msg(
                        event = WTBusEvent.GroupInfo(null, null, null)
                    )
                )
            }

            if (!isGroupOwner &&
                null != groupServerPort &&
                null != groupIp &&
                null != groupOwnerName &&
                null != localIp
            ) {
                logd(
                    tag,
                    "Group info changed(Group): groupIp: $oldGroupIp -> $groupIp groupServerPort: $oldGroupServerPort -> $groupServerPort localIp: $oldLocalIp -> $localIp"
                )

                send(
                    to = WTModOpMod.To.Comm,
                    modMsg = WTModOpMod.Msg(
                        event = WTBusEvent.GroupInfo(null, null, null)
                    )
                )

                send(
                    to = WTModOpMod.To.Comm,
                    modMsg = WTModOpMod.Msg(
                        event = WTBusEvent.GroupInfo(groupOwnerName, groupIp, groupServerPort)
                    )
                )

                send(
                    to = WTModOpMod.To.Comm,
                    modMsg = WTModOpMod.Msg(
                        event = WTBusEvent.LocalIp(localIp)
                    )
                )

                localIpAlreadyChanged = true
            }

            if (localIpAlreadyChanged) {
                logd(
                    tag,
                    "Local IP info changed(IP): localIp: $oldLocalIp -> $localIp. Already Sent Info."
                )
            }

            if (localIp != oldLocalIp && !localIpAlreadyChanged) {
                logd(tag, "Local IP info changed(IP): localIp: $oldLocalIp -> $localIp")

                send(
                    to = WTModOpMod.To.Comm,
                    modMsg = WTModOpMod.Msg(
                        event = WTBusEvent.LocalIp(localIp)
                    )
                )
            }
        }
    }

    suspend fun connectToPeers() {
        val tag = "connectToPeers/${randomString(2u)}"

        logdAppend(tag, "\n\t\tConnecting to: ${connectToDevice?.name}")

        connectToDevice?.let { device ->
            if (P2pConnection.Fail == connectTo(device)) {
                /* To revisit this */
                wifi.eraseP2pError()
                mainLoopInbox.send(
                    WifiEvent.Wifi.Command.CancelConnect()
                )
            }
        }

        logd(tag)
    }

    suspend fun removeLocalService() {
        val tag = "removeLocalService/${randomString(2u)}"
        val instanceName = SERVICE_WALKIETALKIE// + "." + deviceUid()
        /* val serviceType = "_presence._tcp" */
        val serviceType = SERVICE_WALKIETALKIE

        logd(tag, "Entry: ${wifi.localServiceRecord} ${wifi.cachedServiceRecord}")

        val cachedServiceRecord = wifi.cachedServiceRecord ?: run { return }

        val wifiDirect = wifiDirect ?: run {
            wtError(tag, "wifiDirect is null")
            return
        }

        wifiDirectP2pAction(
            tag,
            "Success removing local service",
            "Failed removing local service"
        ) {
            wifiDirect.removeLocalService(
                instanceName,
                serviceType,
                cachedServiceRecord
            )
        }
    }

    suspend fun addLocalService(removeFirst: Boolean = false) {
        val tag = "addLocalService/${randomString(2u)}"
        val instanceName = SERVICE_WALKIETALKIE /* + "." + deviceUid() */
        /* val serviceType = "_presence._tcp" */
        val serviceType = SERVICE_WALKIETALKIE

        logd(tag, "Entry: ${wifi.localServiceRecord} wtLocalServerPort: $localServerPort")

        val wifiDirect = wifiDirect ?: run {
            wtError(tag, "wifiDirect is null")
            return
        }

        if (removeFirst) {
            removeLocalService()
        }

        wifiDirectP2pAction(
            tag,
            "Success adding local service",
            "Failed adding local service",
            ignoreP2pError = false
        ) {
            wifiDirect.addLocalService(
                instanceName,
                serviceType,
                wifi.localServiceRecord!!
            )
        }
    }

    suspend fun removeServiceRequest() {
        val tag = "removeServiceRequest/${randomString(2u)}"
        val instanceName = SERVICE_WALKIETALKIE /* + "." + deviceUid() */
        /* val serviceType = "_presence._tcp" */
        val serviceType = SERVICE_WALKIETALKIE

        val wifiDirect = wifiDirect ?: run {
            wtError(tag, "wifiDirect is null")
            return
        }

        wifiDirectP2pAction(
            tag,
            "Success removing service request",
            "Failed removing service request"
        ) {
            wifiDirect.removeServiceRequest(
                instanceName,
                serviceType
            )
        }
    }

    suspend fun addServiceRequest(removeFirst: Boolean = false) {
        val tag = "addServiceRequest/${randomString(2u)}"
        val instanceName = SERVICE_WALKIETALKIE /* + "." + deviceUid() */
        /* val serviceType = "_presence._tcp" */
        val serviceType = SERVICE_WALKIETALKIE

        val wifiDirect = wifiDirect ?: run {
            wtError(tag, "wifiDirect is null")
            return
        }

        if (removeFirst) {
            removeServiceRequest()
        }

        wifiDirectP2pAction(
            tag,
            "Success adding service request",
            "Failed adding service request",
            ignoreP2pError = false
        ) {
            wifiDirect.addServiceRequest(
                instanceName,
                serviceType
            )
        }
    }

    fun dnsSdTxtRecordListener(
        fullDomain: String,
        record: Map<String, String>,
        device: WifiP2pDevice
    ): Map<String, WifiDirectServiceInfo> {
        val tag = "dnsSdTxtRecordListener/${randomString(2u)}"

        logd(
            tag,
            "DnsSdTxtRecord available: [$fullDomain] [$record] [${device.deviceName}]"
        )

        val newDirectWifiServices = directWifiServices.toMutableMap()

        val wtService = record[SERVICE_WALKIETALKIE] ?: run { return newDirectWifiServices }
        val id = record[SERVICE_ID] ?: run { return newDirectWifiServices }
        val unique = record[SERVICE_UNIQUE] ?: run { return newDirectWifiServices }
        val rnd = record[SERVICE_RND] ?: run { return newDirectWifiServices }
        val localServerPort =
            record[SERVICE_LOCAL_SERVER_PORT] ?: run { return newDirectWifiServices }

        if (wtService == SERVICE_WALKIETALKIE) {
            if (null == newDirectWifiServices[device.uniqueWifiId()]) {
                newDirectWifiServices[device.uniqueWifiId()] =
                    WifiDirectServiceInfo(
                        id = id,
                        unique = unique,
                        rnd = rnd,
                        localServerPort = localServerPort
                    )
            } else {
                newDirectWifiServices[device.uniqueWifiId()]?.id = id
                newDirectWifiServices[device.uniqueWifiId()]?.unique = unique
                newDirectWifiServices[device.uniqueWifiId()]?.rnd = rnd
                newDirectWifiServices[device.uniqueWifiId()]?.localServerPort = localServerPort
            }
            logd(
                tag,
                "directWifiServices[${device.uniqueWifiId()}] = " +
                        "${newDirectWifiServices[device.uniqueWifiId()]?.id} " +
                        "${newDirectWifiServices[device.uniqueWifiId()]?.unique} " +
                        "${newDirectWifiServices[device.uniqueWifiId()]?.rnd} " +
                        "${newDirectWifiServices[device.uniqueWifiId()]?.localServerPort}"
            )
        }

        return newDirectWifiServices
    }

    /*
    fun dnsSdServiceResponseListener(instanceName: String,
                                     registrationType: String,
                                     resourceType: WifiP2pDevice): Map<String, WifiDirectServiceInfo> {
        val tag = "dnsSdServiceResponseListener/${randomString(2u)}"
        logd(tag,
            "onBonjourServiceAvailable [$instanceName] [$registrationType] [${resourceType.deviceName}]"
        )


        val newDirectWifiServices = directWifiServices.toMutableMap()

        if (SERVICE_WALKIETALKIE == instanceName.subSequence(SERVICE_WALKIETALKIE.indices)) {
            logd(
                tagKClass,
                tag,
                "device.deviceName: ${resourceType.deviceName} resourceType.uniqueWifiId: ${resourceType.uniqueWifiId()} ${directPeers[resourceType.uniqueWifiId()]?.name}"
            )
            /*
            if (null == newDirectWifiServices[resourceType.uniqueWifiId()]) {
                newDirectWifiServices[resourceType.uniqueWifiId()] = WifiDirectServiceInfo()
            }
            */
        }

        return newDirectWifiServices
    }
    */

    fun registerServiceListeners() {
        val tag = "registerServiceListeners/${randomString(2u)}"

        logd(tag, "Entry")

        val txtListener = WifiP2pManager.DnsSdTxtRecordListener { fullDomain, record, device ->
            scope.launch {
                mainLoopInbox.send(WifiEvent.P2p.TxtRecordListener(fullDomain, record, device))
            }
        }

        val servListener =
            WifiP2pManager.DnsSdServiceResponseListener { instanceName, registrationType, resourceType ->
                scope.launch {
                    mainLoopInbox.send(
                        WifiEvent.P2p.ServiceResponseListener(
                            instanceName,
                            registrationType,
                            resourceType
                        )
                    )
                }
            }

        logd(tag, "Registering listeners...")
        wifiDirect?.registerServiceListeners(txtListener, servListener)
    }

    suspend fun initServices() {
        val tag = "initServices/${randomString(2u)}"
        val sem = Semaphore(1, 1)

        logd(tag, "Entry")

        registerServiceListeners()
        clearAllServices()
    }

    @SuppressLint("NewApi")
    suspend fun stopPeersDiscovery() {
        val tag = "stopPeerDiscovery/${randomString(2u)}"

        val wifiDirect = wifiDirect ?: run {
            wtError(tag, "wifiDirect is null")
            return
        }

        wifiDirectP2pAction(
            tag,
            "Success stopping peers discovery",
            "Failed stopping peers discovery"
        ) {
            wifiDirect.stopPeersDiscovery()
        }
    }

    suspend fun discoverServices() {
        val tag = "discoverServices/${randomString(2u)}"

        val wifiDirect = wifiDirect ?: run {
            wtError(tag, "wifiDirect is null")
            return
        }

        wifiDirectP2pAction(
            tag,
            "Success starting discovering services",
            "Failed starting discovering services",
            ignoreP2pError = false
        ) {
            wifiDirect.discoverServices()
        }
    }

    suspend fun clearAllServices() {
        val tag = "clearAllServices/${randomString(2u)}"

        val wifiDirect = wifiDirect ?: run {
            wtError(tag, "wifiDirect is null")
            return
        }

        wifiDirectP2pAction(
            tag,
            "Success clearing service requests",
            "Failed clearing service requests"
        ) {
            wifiDirect.clearServiceRequests()
        }

        wifiDirectP2pAction(
            tag,
            "Success clearing local service",
            "Failed clearing local service"
        ) {
            wifiDirect.clearLocalServices()
        }
    }

    suspend fun processBcastReceiverMessage(intent: Intent) {
        val tag = "WiFiDirectBroadcastReceiver${randomString(2u)}"
        val action = intent.action

        logd(tag, "action: ${action.toString()}")

        when (action) {
            WIFI_P2P_DISCOVERY_CHANGED_ACTION -> {
                val state = intent.getIntExtra(WifiP2pManager.EXTRA_DISCOVERY_STATE, -1)
                logd(
                    tag, "P2P discovery has $state " +
                            if (state == WifiP2pManager.WIFI_P2P_DISCOVERY_STARTED) "Started" else "Stopped"
                )
                mainLoopInbox.send(
                    if (state == WifiP2pManager.WIFI_P2P_DISCOVERY_STARTED) {
                        WifiEvent.P2p.PeersDiscoveryStarted
                    } else {
                        WifiEvent.P2p.PeersDiscoveryStopped
                    }
                )
            }

            WIFI_P2P_STATE_CHANGED_ACTION -> {
                val enabled: Boolean = (WifiP2pManager.WIFI_P2P_STATE_ENABLED == intent.getIntExtra(
                    WifiP2pManager.EXTRA_WIFI_STATE,
                    -1
                ))
                logd(
                    tag, "P2P state changed to " +
                            if (enabled) "enabled" else "disabled" + " " + "manager: \n\t\t\$manager"
                )
                mainLoopInbox.send(
                    if (enabled) {
                        WifiEvent.P2p.WifiEnabled
                    } else {
                        WifiEvent.P2p.WifiDisabled(checkWifiPermissions())
                    }
                )
            }

            WIFI_P2P_PEERS_CHANGED_ACTION -> {
                logd(tag, "P2P peers changed")
                mainLoopInbox.send(WifiEvent.P2p.PeersChanged)
            }

            WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                val p2pInfo = IntentCompat.getParcelableExtra(
                    intent,
                    WifiP2pManager.EXTRA_WIFI_P2P_INFO,
                    WifiP2pInfo::class.java
                )
                logd(
                    tag, "P2P connection changed to: " +
                            if (p2pInfo?.groupFormed == true) "Connected" else "Disconnected"
                )
                mainLoopInbox.send(WifiEvent.P2p.ConnectionChanged)
            }

            WIFI_P2P_THIS_DEVICE_CHANGED_ACTION -> {
                logd(tag, "P2P this device changed")
                mainLoopInbox.send(WifiEvent.P2p.ThisDeviceChanged)
            }

            else -> {
                logd(
                    tag,
                    "P2P changed to ${action.toString()} NOT Addressed"
                )
            }
        }
    }

    fun main(cadence: Long = 1000L) {
        val tag = "wifiDirectMain/${randomString(2u)}"

        logd(tag, "Entry")

        resetData()

        mainLoopJob = scope.launch {
            logd(tagKClass, tag, "wifiDirectMain Starting WifiD main loop")
            mainLoopInit()
            mainLoop(cadence)
        }
    }

    suspend fun stop() {
        val tag = "wifiDirectStop/${randomString(2u)}"

        logd(tag, "Entry")

        cancelConnect()
        clearAllServices()
        stopPeersDiscovery()
        removeGroup()
        clearAllServices()

        wifiDirect?.channelClose()

        resetData()

        send(
            to = WTModOpMod.To.Activity,
            modMsg = WTModOpMod.Msg(
                event = WTBusEvent.WifiDebugInfoMessage(wifiDirectInfo())
            )
        )

        send(
            to = WTModOpMod.To.Activity,
            modMsg = WTModOpMod.Msg(
                event = WTBusEvent.WifiRestartChannel
            )
        )

        resetData()
    }

    internal inline fun wifiDirectP2pAction(
        tag: String,
        successMessage: String? = null,
        errorMessage: String? = null,
        ignoreP2pError: Boolean = true,
        action: () -> WifiDirectResult<Unit>,
    ): WifiDirectResult<Unit> {
        val localTag = "wifiDirectP2pAction/${randomString(2U)}"

        wifi.onEngineCoolingDown { errT ->
            logd(localTag, "P2p engine cooling down: ${errT.description}")
            return@onEngineCoolingDown errT.err
        }?.let {
            return it
        }

        return when (val res = action()) {
            is WifiDirectResult.Success -> {
                if (!ignoreP2pError) wifi.eraseP2pError()
                logd(tagKClass, localTag, successMessage ?: "wifiDirectP2pAction Success")
                logd(tagKClass, tag, successMessage ?: "wifiDirectP2pAction Success")
                res
            }

            is WifiDirectResult.Error -> {
                if (!ignoreP2pError) wifi.wifiError(tag, res)
                logd(
                    tagKClass,
                    localTag,
                    "${errorMessage ?: "wifiDirectP2pAction Error"} : ${res.errStr}"
                )
                logd(
                    tagKClass,
                    tag,
                    "${errorMessage ?: "wifiDirectP2pAction Error"} : ${res.errStr}"
                )
                res
            }

            is WifiDirectResult.Data<*> -> {
                logd(
                    tagKClass,
                    localTag,
                    "Invalid State"
                )
                wtError(tag, "Invalid state")
                WifiDirectResult.Error.App.InvalidState
            }
        }
    }
}
