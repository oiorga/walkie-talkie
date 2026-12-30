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
import walkie.wifidirect.WTWiFiDB.Companion.WT_SERVICE_ID
import walkie.wifidirect.WTWiFiDB.Companion.WT_SERVICE_LOCAL_SERVER_PORT
import walkie.wifidirect.WTWiFiDB.Companion.WT_SERVICE_RND
import walkie.wifidirect.WTWiFiDB.Companion.WT_SERVICE_UNIQUE
import walkie.wifidirect.WTWiFiDB.Companion.WT_SERVICE_WALKIETALKIE
import walkie.wifidirect.WTWifiDirectResult.Error.App.ChannelNotInitialized.dataOrNull
import java.net.InetAddress
import kotlin.math.max
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

class WTWifiDirectManager(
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
        const val TAG = "WTWifiDirectManager"
        val tagKClass = WTWifiDirectManager::class
    }

    private var wtWiFiDirect: WTWifiDirect? = null
    private val wtWiFiDirectEnv = object : WTWifiDirectEnv {
        override fun checkWifiPermissions(): Boolean {
            return this@WTWifiDirectManager.checkWifiPermissions()
        }
    }

    fun attachChannel(channel: Channel) {
        wtWiFiDirect = WTWifiDirect(manager, channel, wtWiFiDirectEnv)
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

    private val mainLoopInbox = Mailbox<WtWifiEvent>(10)

    var wtWiFi = WTWiFiDB(
        nodeId = node,
        state = WtWifiState.Disabled(wifiPermissions = false)
    )

    val wifiP2pEnable: Boolean
        get() = wtWiFi.isWifiEnabled

    val directWTPeers: Map<String, WTWifiDirectPeerInfo>
        get() = wtWiFi.directWTPeers

    val directWifiServices: Map<String, WTWifiDirectServiceInfo>
        get() = wtWiFi.directServices

    val wtWiFiP2pInfo: WifiP2pInfo?
        get() = wtWiFi.p2pInfo

    val wtGroupOwner: WTWifiDirectPeerInfo?
        get() = wtWiFi.groupOwner

    val thisDevice: WifiP2pDevice?
        get() = wtWiFi.thisDevice

    val wtLocalServiceRecord: Map<String, String>?
        get() = wtWiFi.localServiceRecord

    val wtCachedServiceRecord: Map<String, String>?
        get() = wtWiFi.cachedServiceRecord

    val wtLocalIp: InetAddress?
        get() = wtWiFi.localIp

    val wtLocalServerPort: Int?
        get() = wtWiFi.localServerPort

    val wtGroupServerPort: Int?
        get() = wtWiFi.groupServerPort

    val wtIsGroupOwner: Boolean
        get() = wtWiFi.isGroupOwner

    val wtIsGroupFormed: Boolean
        get() = wtWiFi.isGroupFormed

    val wtGroupIp: InetAddress?
        get() = wtWiFi.groupIpAddress

    val wtGroupOwnerName: String?
        get() = wtWiFi.groupOwnerName

    val deviceId: String
        get() = node.id()

    val connectToDevice: WTWifiDirectPeerInfo?
        get() = wtWiFi.connectToDevice

    val channelCountdown
        get() = wtWiFi.tick

    val connectingAllowed: Boolean
        get() = ((wtWiFi.state is WtWifiState.Enabled) && (wtWiFi.isWTServicePeerPresent))

    val isConnectedToGroup: Boolean
        get() = wtWiFi.isConnected

    fun restartChannel(yes: Boolean? = null): Boolean {
        if (yes == true) {
            wtWiFi.restartChannel()
        }
        return wtWiFi.restartChannel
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
                        mainLoopInbox.send(WtWifiEvent.WTWiFi.LocalServerPort(event.port))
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
        wtWiFi = wtWiFi.reset()
    }

    suspend fun requestPeersInfo(): GenericList<WifiP2pDevice> {
        val tag = "requestPeersInfo/${randomString(2u)}"

        logd(tag, "Entry")

        val newPeersList = GenericList<WifiP2pDevice>()
        wtWiFiDirect?.requestPeersInfo()?.dataOrNull()?.deviceList?.let { newPeersList.addAll(it) }

        return newPeersList
    }

    suspend fun requestDeviceInfo(): WifiP2pDevice? {
        val tag = "requestDeviceInfo/${randomString(2u)}"

        val device = wtWiFiDirect?.requestDeviceInfo()?.dataOrNull()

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
        return wtWiFiDirect?.requestGroupInfo()?.dataOrNull()
    }

    suspend fun removeGroup() {
        val tag = "removeGroup/${randomString(2u)}"

        val wifiDirect = wtWiFiDirect ?: run {
            wtError(tag, "wtWiFiDirect is null")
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

        val wifiDirect = wtWiFiDirect ?: run {
            wtError(tag, "wtWiFiDirect is null")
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
            WTWifiDirectResult.Success -> {
                P2pConnection.InProgress
            }

            else -> {
                P2pConnection.Fail
            }
        }
    }

    suspend fun cancelConnect() {
        val tag = "cancelConnect/${randomString(2u)}"

        val wifiDirect = wtWiFiDirect ?: run {
            wtError(tag, "wtWiFiDirect is null")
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

    suspend fun connectTo(device: WTWifiDirectPeerInfo): P2pConnection {
        val tag = "connectTo/${randomString(2u)}"

        logd(tag, "connect to ${device.uniqueWifiId} ${device.wtService} ${device.p2pConnection}")

        if (device.name == deviceUid) {
            logd(tag, "Connecting to self: ${device.name}/${device.address} == $deviceUid")
            throw (Exception("$tag Connecting to self: ${device.name}/${device.address} == $deviceUid"))
        }

        when (device.p2pConnection) {
            P2pConnection.NoWtService -> {
                if (device.wtService) {
                    device.p2pConnection = P2pConnection.NotConnected
                }
            }

            P2pConnection.Null -> {
                if (!device.wtService) {
                    device.p2pConnection = P2pConnection.NoWtService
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
                                "wtLocalIp: $wtLocalIp wtIsGroupFormed: $wtIsGroupFormed wtGroupIp: $wtGroupIp"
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
            "Exit connect to ${device.uniqueWifiId} ${device.wtService} ${device.p2pConnection}"
        )

        return device.p2pConnection
    }

    suspend fun requestConnectionInfo(): WifiP2pInfo? {
        return wtWiFiDirect?.requestConnectionInfo()?.dataOrNull()
    }

    suspend fun mainLoop(cadence: Long) {
        val tag = "mainLoop/${randomString(2u)}"
        var p2pInfo: Triple<InetAddress?, InetAddress?, Int?> =
            Triple(wtGroupIp, wtLocalIp, wtGroupServerPort)
        var rndDelay = Random.nextLong(50)

        while (scope.isActive) {
            checkGroupInfoChange(p2pInfo, Triple(wtGroupIp, wtLocalIp, wtGroupServerPort))
            p2pInfo = Triple(wtGroupIp, wtLocalIp, wtGroupServerPort)

            continuousOp()

            rndDelay = max(Random.nextLong(50 + rndDelay), 75)
            val event = when (val v = mainLoopInbox.await((cadence + rndDelay).milliseconds)) {
                is MailboxData.Message -> {
                    v.value
                }

                MailboxData.Timeout -> {
                    WtWifiEvent.WTWiFi.Timeout
                }
            }

            processEvent(event)

            if (restartChannel()) {
                logd(tag, "Restart channel")
                break
            }
        }

        stop()
    }

    suspend fun processEvent(event: WtWifiEvent) {
        val tag = "processEvent/${randomString(2u)}"
        var logStr = "\n\tevent: ${event.description}"

        logd(tag, event.description)

        when (event) {
            is WtWifiEvent.WTWiFi.LocalServerPort -> {
                wtWiFi = wtWiFi.transition(event)
            }

            WtWifiEvent.WTWiFi.MergePeersServicesInfo -> {
                wtWiFi = wtWiFi.transition(event)
            }

            WtWifiEvent.WTWiFi.Default,
            WtWifiEvent.WTWiFi.Timeout -> {
                wtWiFi = wtWiFi.transition(event)
                processEventTimeout()
            }

            is WtWifiEvent.P2p.WifiDisabled -> {
                wtWiFi = wtWiFi.transition(event)
                if (!wtWiFi.hasWifiPermissions) requestWifiPermissions()
            }

            WtWifiEvent.P2p.WifiIsEnabled,
            WtWifiEvent.P2p.WifiEnabled -> {
                logStr += "\n\tP2P state changed to enabled"
                wtWiFi = wtWiFi.transition(
                    event,
                    thisDevice = requestDeviceInfo()
                )
            }

            WtWifiEvent.P2p.PeersChanged -> {
                logStr += "\n\tP2P peers changed"
                wtWiFi = wtWiFi.transition(
                    event,
                    p2pPeers = requestPeersInfo()
                )
            }

            WtWifiEvent.P2p.ConnectionChanged -> {
                val p2pInfo = requestConnectionInfo()
                logStr += "\n\tP2P Connection changed: groupFormed: ${p2pInfo?.groupFormed} isGroupOwner: ${p2pInfo?.isGroupOwner}"
                wtWiFi = wtWiFi.transition(
                    event,
                    p2pInfo = p2pInfo,
                    thisDevice = requestDeviceInfo(),
                    groupInfo = requestGroupInfo()
                )
            }

            WtWifiEvent.P2p.ThisDeviceChanged -> {
                logd(tag, "P2P this device changed")
                logStr += "\n\tP2P this device changed"
                wtWiFi = wtWiFi.transition(
                    event,
                    thisDevice = requestDeviceInfo(),
                    groupInfo = requestGroupInfo()
                )
            }

            is WtWifiEvent.P2p.TxtRecordListener -> {
                logStr += "\n\tP2P Process TxtRecordListener info"
                wtWiFi = wtWiFi.transition(
                    event,
                    directServices = dnsSdTxtRecordListener(
                        event.fullDomain,
                        event.record,
                        event.device
                    )
                )
            }

            is WtWifiEvent.P2p.ServiceResponseListener -> {
                logStr += "\n\tP2P Process ServiceResponseListener info"
                /*
                wtWiFi = wtWiFi.transition(
                    event,
                    directServices = dnsSdServiceResponseListener(event.instanceName, event.registrationType, event.resourceType))
                */
            }

            is WtWifiEvent.WTWiFi.Command.AdvertiseLocalService -> {
                if (event.enable) {
                    addLocalService(removeFirst = true)
                } else {
                    removeLocalService()
                }
            }

            is WtWifiEvent.WTWiFi.Command.ServiceDiscovery -> {
                if (event.enable) {
                    addServiceRequest(removeFirst = true)
                    discoverServices()
                }
            }

            is WtWifiEvent.WTWiFi.Command.CancelConnect -> {
                if (event.apply) {
                    logStr += "\n\tRequest removing group"
                    cancelConnect()
                }
            }

            else -> {
                logStr += "\n\tUnprocessed WifiD Event: ${event.toString()}"
            }
        }

        wtWiFi.onEngineCoolingDown { errInfo ->
            logStr += "\n\tGot P2p Action Error: ${errInfo.description}"
        } ?: run {
            wtWiFi.consumeNextEvents().forEach { nEvent ->
                mainLoopInbox.send(nEvent)
            }
        }

        logd(tag, logStr)
    }

    fun continuousOp() {
        val tag = "continuousOp/${randomString(2u)}"
        logd(
            tag, "\n\tthisDevice: ${thisDevice?.deviceName}" +
                    "\n\tisWifiP2pEnabled: $wifiP2pEnable" +
                    "\n\twtIsGroupFormed: $wtIsGroupFormed" +
                    "\n\tchannelCountdown: $channelCountdown" +
                    "\n\tdeviceName = ${deviceId}/${deviceUid}" +
                    "\n\tlocalIp = ${this.wtLocalIp}"
        )

        send(
            to = WTModOpMod.To.Activity,
            modMsg = WTModOpMod.Msg(
                event = WTBusEvent.WifiDebugInfoMessage(wtWifiDirectInfo())
            )
        )
    }

    suspend fun processWifiPermissions(): Boolean {
        val currentP2pPermissions = checkWifiPermissions()

        if (currentP2pPermissions != wtWiFi.hasWifiPermissions) {
            mainLoopInbox.send(WtWifiEvent.P2p.WifiDisabled(currentP2pPermissions))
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

        if (!wifiP2pEnable) {
            logd(tag, "Wifi State machine is Disabled. Requesting system state.")
            val wifiDirect = wtWiFiDirect ?: run {
                wtError(tag, "wtWiFiDirect is null")
                return
            }
            if (wifiDirect.isP2pStateEnabled()) {
                mainLoopInbox.send(WtWifiEvent.P2p.WifiIsEnabled)
            }
            return
        }

        wtWiFi.onEngineCoolingDown {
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
                event = WTBusEvent.WifiDebugInfoMessage(wtWifiDirectInfo())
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
        val (wtGroupIp, wtLocalIp, wtGroupServerPort) = newInfo

        logd(
            tag, "\ngroupIp: $oldGroupIp -> $wtGroupIp" +
                    "\nlocalIp: $oldLocalIp -> $wtLocalIp" +
                    "\nserverPort: $oldGroupServerPort -> $wtGroupServerPort" +
                    "\nwtGroupOwnerName: $wtGroupOwnerName" +
                    "\nwtIsGroupOwner: $wtIsGroupOwner"
        )

        if (oldInfo == newInfo) {
            return
        }

        if (oldInfo != newInfo) {
            var localIpAlreadyChanged = false
            if (null == wtGroupIp) {
                logd(
                    tag,
                    "Group info changed(Null): wtGroupIp: $oldGroupIp -> $wtGroupIp wtLocalIp: $oldLocalIp -> $wtLocalIp"
                )
                send(
                    to = WTModOpMod.To.Comm,
                    modMsg = WTModOpMod.Msg(
                        event = WTBusEvent.GroupInfo(null, null, null)
                    )
                )
            }

            if (!wtIsGroupOwner &&
                null != wtGroupServerPort &&
                null != wtGroupIp &&
                null != wtGroupOwnerName &&
                null != wtLocalIp
            ) {
                logd(
                    tag,
                    "Group info changed(Group): wtGroupIp: $oldGroupIp -> $wtGroupIp wtGroupServerPort: $oldGroupServerPort -> $wtGroupServerPort wtLocalIp: $oldLocalIp -> $wtLocalIp"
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
                        event = WTBusEvent.GroupInfo(wtGroupOwnerName, wtGroupIp, wtGroupServerPort)
                    )
                )

                send(
                    to = WTModOpMod.To.Comm,
                    modMsg = WTModOpMod.Msg(
                        event = WTBusEvent.LocalIp(wtLocalIp)
                    )
                )

                localIpAlreadyChanged = true
            }

            if (localIpAlreadyChanged) {
                logd(
                    tag,
                    "Local IP info changed(IP): wtLocalIp: $oldLocalIp -> $wtLocalIp. Already Sent Info."
                )
            }

            if (wtLocalIp != oldLocalIp && !localIpAlreadyChanged) {
                logd(tag, "Local IP info changed(IP): wtLocalIp: $oldLocalIp -> $wtLocalIp")

                send(
                    to = WTModOpMod.To.Comm,
                    modMsg = WTModOpMod.Msg(
                        event = WTBusEvent.LocalIp(wtLocalIp)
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
                wtWiFi.eraseP2pError()
                mainLoopInbox.send(
                    WtWifiEvent.WTWiFi.Command.CancelConnect()
                )
            }
        }

        logd(tag)
    }

    suspend fun removeLocalService() {
        val tag = "removeLocalService/${randomString(2u)}"
        val instanceName = WT_SERVICE_WALKIETALKIE// + "." + deviceUid()
        /* val serviceType = "_presence._tcp" */
        val serviceType = WT_SERVICE_WALKIETALKIE

        logd(tag, "Entry: $wtLocalServiceRecord $wtCachedServiceRecord")

        val cachedServiceRecord = wtCachedServiceRecord ?: run { return }

        val wifiDirect = wtWiFiDirect ?: run {
            wtError(tag, "wtWiFiDirect is null")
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
        val instanceName = WT_SERVICE_WALKIETALKIE /* + "." + deviceUid() */
        /* val serviceType = "_presence._tcp" */
        val serviceType = WT_SERVICE_WALKIETALKIE

        logd(tag, "Entry: $wtLocalServiceRecord wtLocalServerPort: $wtLocalServerPort")

        val wifiDirect = wtWiFiDirect ?: run {
            wtError(tag, "wtWiFiDirect is null")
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
                wtLocalServiceRecord!!
            )
        }
    }

    suspend fun removeServiceRequest() {
        val tag = "removeServiceRequest/${randomString(2u)}"
        val instanceName = WT_SERVICE_WALKIETALKIE /* + "." + deviceUid() */
        /* val serviceType = "_presence._tcp" */
        val serviceType = WT_SERVICE_WALKIETALKIE

        val wifiDirect = wtWiFiDirect ?: run {
            wtError(tag, "wtWiFiDirect is null")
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
        val instanceName = WT_SERVICE_WALKIETALKIE /* + "." + deviceUid() */
        /* val serviceType = "_presence._tcp" */
        val serviceType = WT_SERVICE_WALKIETALKIE

        val wifiDirect = wtWiFiDirect ?: run {
            wtError(tag, "wtWiFiDirect is null")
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
    ): Map<String, WTWifiDirectServiceInfo> {
        val tag = "dnsSdTxtRecordListener/${randomString(2u)}"

        logd(
            tag,
            "DnsSdTxtRecord available: [$fullDomain] [$record] [${device.deviceName}]"
        )

        val newDirectWifiServices = directWifiServices.toMutableMap()

        val wtService = record[WT_SERVICE_WALKIETALKIE] ?: run { return newDirectWifiServices }
        val id = record[WT_SERVICE_ID] ?: run { return newDirectWifiServices }
        val unique = record[WT_SERVICE_UNIQUE] ?: run { return newDirectWifiServices }
        val rnd = record[WT_SERVICE_RND] ?: run { return newDirectWifiServices }
        val localServerPort =
            record[WT_SERVICE_LOCAL_SERVER_PORT] ?: run { return newDirectWifiServices }

        if (wtService == WT_SERVICE_WALKIETALKIE) {
            if (null == newDirectWifiServices[device.uniqueWifiId()]) {
                newDirectWifiServices[device.uniqueWifiId()] =
                    WTWifiDirectServiceInfo(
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
                                     resourceType: WifiP2pDevice): Map<String, WTWifiDirectServiceInfo> {
        val tag = "dnsSdServiceResponseListener/${randomString(2u)}"
        logd(tag,
            "onBonjourServiceAvailable [$instanceName] [$registrationType] [${resourceType.deviceName}]"
        )


        val newDirectWifiServices = directWifiServices.toMutableMap()

        if (WT_SERVICE_WALKIETALKIE == instanceName.subSequence(WT_SERVICE_WALKIETALKIE.indices)) {
            logd(
                tagKClass,
                tag,
                "device.deviceName: ${resourceType.deviceName} resourceType.uniqueWifiId: ${resourceType.uniqueWifiId()} ${directWTPeers[resourceType.uniqueWifiId()]?.name}"
            )
            /*
            if (null == newDirectWifiServices[resourceType.uniqueWifiId()]) {
                newDirectWifiServices[resourceType.uniqueWifiId()] = WTWifiDirectServiceInfo()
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
                mainLoopInbox.send(WtWifiEvent.P2p.TxtRecordListener(fullDomain, record, device))
            }
        }

        val servListener =
            WifiP2pManager.DnsSdServiceResponseListener { instanceName, registrationType, resourceType ->
                scope.launch {
                    mainLoopInbox.send(
                        WtWifiEvent.P2p.ServiceResponseListener(
                            instanceName,
                            registrationType,
                            resourceType
                        )
                    )
                }
            }

        logd(tag, "Registering listeners...")
        wtWiFiDirect?.registerServiceListeners(txtListener, servListener)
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

        val wifiDirect = wtWiFiDirect ?: run {
            wtError(tag, "wtWiFiDirect is null")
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

        val wifiDirect = wtWiFiDirect ?: run {
            wtError(tag, "wtWiFiDirect is null")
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

        val wifiDirect = wtWiFiDirect ?: run {
            wtError(tag, "wtWiFiDirect is null")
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
                        WtWifiEvent.P2p.PeersDiscoveryStarted
                    } else {
                        WtWifiEvent.P2p.PeersDiscoveryStopped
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
                        WtWifiEvent.P2p.WifiEnabled
                    } else {
                        WtWifiEvent.P2p.WifiDisabled(checkWifiPermissions())
                    }
                )
            }

            WIFI_P2P_PEERS_CHANGED_ACTION -> {
                logd(tag, "P2P peers changed")
                mainLoopInbox.send(WtWifiEvent.P2p.PeersChanged)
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
                mainLoopInbox.send(WtWifiEvent.P2p.ConnectionChanged)
            }

            WIFI_P2P_THIS_DEVICE_CHANGED_ACTION -> {
                logd(tag, "P2P this device changed")
                mainLoopInbox.send(WtWifiEvent.P2p.ThisDeviceChanged)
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
        val tag = "wtWiFiDirectMain/${randomString(2u)}"

        logd(tag, "Entry")

        resetData()

        mainLoopJob = scope.launch {
            logd(tagKClass, tag, "wtWiFiDirectMain Starting WifiD main loop")
            mainLoopInit()
            mainLoop(cadence)
        }
    }

    suspend fun stop() {
        val tag = "wtWiFiDirectStop/${randomString(2u)}"

        logd(tag, "Entry")

        cancelConnect()
        clearAllServices()
        stopPeersDiscovery()
        removeGroup()
        clearAllServices()

        wtWiFiDirect?.channelClose()

        resetData()

        send(
            to = WTModOpMod.To.Activity,
            modMsg = WTModOpMod.Msg(
                event = WTBusEvent.WifiDebugInfoMessage(wtWifiDirectInfo())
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
        action: () -> WTWifiDirectResult<Unit>,
    ): WTWifiDirectResult<Unit> {
        val localTag = "wifiDirectP2pAction/${randomString(2U)}"

        wtWiFi.onEngineCoolingDown { errT ->
            logd(localTag, "P2p engine cooling down: ${errT.description}")
            return@onEngineCoolingDown errT.err
        }?.let {
            return it
        }

        return when (val res = action()) {
            is WTWifiDirectResult.Success -> {
                if (!ignoreP2pError) wtWiFi.eraseP2pError()
                logd(tagKClass, localTag, successMessage ?: "wifiDirectP2pAction Success")
                logd(tagKClass, tag, successMessage ?: "wifiDirectP2pAction Success")
                res
            }

            is WTWifiDirectResult.Error -> {
                if (!ignoreP2pError) wtWiFi.wifiError(tag, res)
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

            is WTWifiDirectResult.Data<*> -> {
                logd(
                    tagKClass,
                    localTag,
                    "Invalid State"
                )
                wtError(tag, "Invalid state")
                WTWifiDirectResult.Error.App.InvalidState
            }
        }
    }
}
