package walkie.talkie

import android.app.Application
import android.content.Context
import android.net.wifi.p2p.WifiP2pManager
import android.provider.Settings
import androidx.compose.foundation.lazy.LazyListState
import kotlinx.coroutines.CoroutineScope
import walkie.chat.ChatGroupId
import walkie.chat.ChatGroupList
import walkie.talkie.api.WTBusMessage
import walkie.talkie.api.chat.ChatGroupType
import walkie.talkie.api.debug.WTDebugApi
import walkie.talkie.api.module.WTModOpMod
import walkie.talkie.common.UpdateUILiveData
import walkie.talkie.common.WTRoot
import walkie.talkie.common.InitializationStage
import walkie.talkie.node.NodeId
import walkie.talkie.playground.commSquirrelWheel
import walkie.util.Logging
import walkie.util.api.LoggingApi
import walkie.util.api.busAdd
import walkie.util.misc.generateBinaryRec
import walkie.util.genericListOf
import walkie.util.logd
import walkie.util.logging
import walkie.util.randomString
import walkie.wifidirect.WifiDirectManager
import walkie.wifidirect.WifiDirectBroadcastReceiver
import kotlin.random.Random

class WalkieTalkie():
    LoggingApi by Logging,
    Application(),
    WTDebugApi {

    companion object {
        const val TAG = "WalkieTalkie"
        val tagKClass = WalkieTalkie::class
    }
    val tag = TAG

    val root: WTRoot = WTRoot()

    init {
        Logging.setGlobal(true)
        logging(true)
        Logging.enable(enclosingClass = LazyListState::class, true)
        Logging.enable(enclosingClass = CoroutineScope::class, true)
    }

    override fun onCreate() {
        super.onCreate()

        rootInit(stage = 0)
        rootInit(stage = 1)
        rootInit(stage = 2)
    }

    override fun onTerminate() {
        super.onTerminate()
    }

    override fun onLowMemory() {
        super.onLowMemory()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
    }

    override fun debug(onOff: Boolean?): Boolean {
        return root.debug.debug(onOff)
    }
}

internal fun WalkieTalkie.rootInit(stage: Int) : WTRoot {
    logd(tag,"WalkieTalkie.rootInit called stage: $stage init")

    val initializationStage = when (stage) {
        0 -> InitializationStage.Core
        1 -> InitializationStage.Services
        2 -> InitializationStage.Debug
        else -> null
    }

    if (initializationStage == null) {
        logd(
            tag,
            "WalkieTalkie.rootInit stage: $stage out of range?"
        )
        return root
    }

    if (!root.beginInitialization(initializationStage)) {
        logd(
            tag,
            "WalkieTalkie.rootInit stage: $stage unavailable for current initialization state"
        )
        return root
    }

    try {
        when (stage) {
            0 -> {
                debug(onOff = BuildConfig.DEBUG)
                root.deviceName =
                    Settings.Global.getString(contentResolver, Settings.Global.DEVICE_NAME)
                root.systemNodeId = NodeId(root.deviceName, randomString(4U))
                root.initializeRuntimeIfNeeded()

                root.moduleOperations.subscribe(
                    to = WTModOpMod.To.CommonData,
                    onEvent = WTModOpMod.OnEvent(
                        scope = root.scope,
                        onEventCall = { busId, message ->
                            root.onCommonDataMessage(
                                busId = busId,
                                message = WTBusMessage(message.value!!)
                            )
                        }
                    )
                )
            }

            1 -> {
                wifiDInit()
                root.updateUiLiveData = UpdateUILiveData()
                root.initializeChat()
                root.globalDiscussionMap.updateUiLiveData =
                    root.updateUiLiveData

                val comm = root.initializeCommunication()

                root.messageBus.busAdd(
                    root.globalDiscussionMap,
                    comm,
                    root.wifiDirectManager,
                    root.broadcastReceiver,
                    comm.prmComm,
                    comm.prmComm.ipComm
                )

            }

            2 -> {
                customDebugInit()
            }
        }
    } catch (error: Throwable) {
        root.failInitialization(initializationStage, error)
        throw error
    }

    root.completeInitialization(initializationStage)
    return root
}

internal fun WalkieTalkie.wifiDInit() {
    val manager: WifiP2pManager = getSystemService(Context.WIFI_P2P_SERVICE) as WifiP2pManager
    root.wifiDirectManager = WifiDirectManager(manager, root.systemNodeId, root.scope)
    root.broadcastReceiver = WifiDirectBroadcastReceiver(root.scope)
}

internal fun WalkieTalkie.customDebugInit() {
    /* Peers List - testing */
    root.globalGroupMap[ChatGroupId(
        groupId = "WIFI Direct Info",
        groupName = "WIFI Direct Info",
        type = ChatGroupType.LocalDebug
    )] =
        ChatGroupList(
            ChatGroupId(
                groupId = "WIFI Direct Info",
                groupName = "WIFI Direct Info",
                ChatGroupType.LocalDebug
            ), mutableListOf()
        )

    /* Wi-Fi Direct Initial Testing - testing */
    root.globalGroupMap[ChatGroupId(
        groupId = "WIFI Direct All",
        groupName = "WIFI Direct All",
        ChatGroupType.LocalDebug
    )] =
        ChatGroupList(
            ChatGroupId(
                groupId = "WIFI Direct All",
                groupName = "WIFI Direct All",
                type = ChatGroupType.LocalDebug
            ), mutableListOf()
        )

    root.globalGroupMap[ChatGroupId("Direct Peers", type = ChatGroupType.RemoteChatTesting)] =
        ChatGroupList(
            ChatGroupId("Direct Peers", type = ChatGroupType.RemoteChatTesting),
            mutableListOf()
        )

    for (i in 0..17) {
        val groupId =
            "${Random.nextInt(2)}.${Random.nextInt(2)}.${Random.nextInt(2)}.${
                Random.nextInt(
                    2
                )
            }"
        root.globalGroupMap[ChatGroupId(groupId, type = ChatGroupType.LocalChatTesting)] =
            ChatGroupList(
                ChatGroupId(groupId, type = ChatGroupType.LocalChatTesting),
                mutableListOf()
            )
        generateBinaryRec(
            baseList = genericListOf(
                Random.nextInt(2),
                Random.nextInt(2),
                Random.nextInt(2),
                Random.nextInt(2)
            ),
            base = 2,
            length = 4,
            count = 7
        ).toList().forEach {
            root.globalGroupMap[ChatGroupId(
                groupId = groupId,
                type = ChatGroupType.LocalChatTesting
            )]?.add(NodeId(it, ""))
        }

        commSquirrelWheel(scope = root.scope, delay = 6000L, addRandom = 5L)
    }
}
