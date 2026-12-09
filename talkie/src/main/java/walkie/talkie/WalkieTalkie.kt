package walkie.talkie

import android.app.Application
import android.content.Context
import android.net.wifi.p2p.WifiP2pManager
import android.provider.Settings
import androidx.compose.foundation.lazy.LazyListState
import kotlinx.coroutines.CoroutineScope
import walkie.chat.ChatDiscussionMap
import walkie.chat.ChatGroupId
import walkie.chat.ChatGroupList
import walkie.chat.ChatGroupMap
import walkie.comm.WTComm
import walkie.talkie.api.WTBusMessage
import walkie.talkie.api.wtchat.ChatGroupType
import walkie.talkie.api.wtdebug.WTDebugInt
import walkie.talkie.api.wtModule.WTModOpMod
import walkie.talkie.common.UpdateUiLiveData
import walkie.talkie.common.WTDataHub
import walkie.talkie.common.WTRoot
import walkie.talkie.common.InitializationStage
import walkie.talkie.globalmap.DiscussionMap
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
import walkie.wifidirect.WTWifiDirectManager
import walkie.wifidirect.WiFiDirectBroadcastReceiver
import kotlin.random.Random

class WalkieTalkie():
    LoggingApi by Logging,
    Application(),
    WTDebugInt {

    companion object {
        const val TAG = "WalkieTalkie"
        val TAGKClass = WalkieTalkie::class
    }
    val tag = TAG

    val wtRoot: WTRoot = WTRoot()
    val wtHub: WTDataHub = wtRoot.legacyHub

    init {
        Logging.setGlobal(true)
        logging(true)
        Logging.enable(enclosingClass = LazyListState::class, true)
        Logging.enable(enclosingClass = CoroutineScope::class, true)
    }

    override fun onCreate() {
        super.onCreate()

        wtHubInit(stage = 0)
        wtHubInit(stage = 1)
        wtHubInit(stage = 2)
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

    override fun wtDebug(onOff: Boolean?): Boolean {
        return wtHub.wtDebug(onOff)
    }
}

internal fun WalkieTalkie.wtHubInit(stage: Int) : WTDataHub {
    logd(tag,"WalkieTalkie.wtHubInit called stage: $stage init")

    val initializationStage = when (stage) {
        0 -> InitializationStage.Core
        1 -> InitializationStage.Services
        2 -> InitializationStage.Debug
        else -> null
    }

    if (initializationStage == null) {
        logd(
            tag,
            "WalkieTalkie.wtHubInit stage: $stage out of range?"
        )
        return wtHub
    }

    if (!wtRoot.beginInitialization(initializationStage)) {
        logd(
            tag,
            "WalkieTalkie.wtHubInit stage: $stage unavailable for current initialization state"
        )
        return wtHub
    }

    try {
        when (stage) {
        0 -> {
            wtDebug(onOff = BuildConfig.DEBUG)
            wtHub.wtDeviceName = Settings.Global.getString(contentResolver, Settings.Global.DEVICE_NAME)
            wtHub.wtSystemNodeId = NodeId(wtHub.wtDeviceName, randomString(4U))
            val runtime = wtRoot.initializeRuntimeIfNeeded()
            wtHub.wtRuntime = runtime
            wtHub.wtScope = runtime.scope

            wtHub.subscribe(
                to = WTModOpMod.To.CommonData,
                onEvent = WTModOpMod.OnEvent(
                    scope = wtHub.wtScope,
                    onEventCall = { busId, message ->
                        wtHub.onBusMessage(
                            busId = busId,
                            msg = WTBusMessage(message.value!!)
                        )
                    }
                )
            )
        }
        1 -> {
            wifiDInit()
            wtHub.updateUiLiveData = UpdateUiLiveData()
            wtHub.wtGlobalGroupMap = ChatGroupMap()

            wtHub.wtGlobalDiscussionMap =
                DiscussionMap(
                    discussionMap = ChatDiscussionMap(),
                    groupMap = wtHub.wtGlobalGroupMap,
                    systemNode = wtHub.wtSystemNodeId,
                    wtHub.wtScope
                )
            wtHub.wtGlobalDiscussionMap.updateUiLiveData =
                wtHub.updateUiLiveData

            wtHub.wtComm = WTComm(wtHub.wtSystemNodeId, wtHub.wtScope)

            wtHub.busAdd(
                wtHub.wtGlobalDiscussionMap,
                wtHub.wtComm,
                wtHub.wtWifiD,
                wtHub.wtBcastReceiver,
                wtHub.wtComm.wtPRMComm,
                wtHub.wtComm.wtPRMComm.wtIPComm)

        }
        2 -> {
            customDebugInit()
        }
        }
    } catch (error: Throwable) {
        wtRoot.failInitialization(initializationStage, error)
        throw error
    }

    wtRoot.completeInitialization(initializationStage)
    return wtHub
}

internal fun WalkieTalkie.wifiDInit() {
    val manager: WifiP2pManager = getSystemService(Context.WIFI_P2P_SERVICE) as WifiP2pManager
    wtHub.wtWifiD = WTWifiDirectManager(manager, wtHub.wtSystemNodeId, wtHub.wtScope)
    wtHub.wtBcastReceiver = WiFiDirectBroadcastReceiver(wtHub.wtScope)
}

internal fun WalkieTalkie.customDebugInit() {
    /* Peers List - testing */
    wtHub.wtGlobalGroupMap[ChatGroupId(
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
    wtHub.wtGlobalGroupMap[ChatGroupId(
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

    wtHub.wtGlobalGroupMap[ChatGroupId("Direct Peers", type = ChatGroupType.RemoteChatTesting)] =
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
        wtHub.wtGlobalGroupMap[ChatGroupId(groupId, type = ChatGroupType.LocalChatTesting)] =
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
            wtHub.wtGlobalGroupMap[ChatGroupId(
                groupId = groupId,
                type = ChatGroupType.LocalChatTesting
            )]?.add(NodeId(it, ""))
        }

        commSquirrelWheel(scope = wtHub.wtScope, delay = 6000L, addRandom = 5L)
    }
}
