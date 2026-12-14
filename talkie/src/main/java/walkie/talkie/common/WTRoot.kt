package walkie.talkie.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.coroutines.CoroutineScope
import walkie.talkie.api.WTRemoteCallApi
import walkie.talkie.api.WTBusMessageApi
import walkie.talkie.api.WTBusEvent
import walkie.talkie.api.WTMessageBusId
import walkie.talkie.api.WTMessageBusApi
import walkie.talkie.api.wtModule.WTModuleOpModApi
import walkie.chat.ChatDiscussionMap
import walkie.chat.ChatGroupMap
import walkie.comm.WTComm
import walkie.talkie.globalmap.DiscussionMap
import walkie.talkie.runtime.WTMessageBus
import walkie.talkie.runtime.WTModuleOpMod
import walkie.talkie.runtime.WTRemoteCall
import walkie.talkie.ui.screens.WTUITheme
import walkie.util.CoroutineRuntime
import walkie.util.Logging
import walkie.util.api.LoggingApi
import walkie.util.logd
import walkie.util.randomString

/**
 * Composition root for the Walkie Talkie application runtime.
 */
class WTRoot : LoggingApi by Logging {
    val wtState: WTState = WTState()
    val wtDebug: WTDebug = WTDebug()

    var wtSystemNodeId: walkie.talkie.api.wtsystem.NodeIdInt
        get() = wtState.systemNodeId
        set(value) { wtState.systemNodeId = value }

    var wtDeviceName: String
        get() = wtState.deviceName
        set(value) { wtState.deviceName = value }

    var wtCurrentDiscussionId: walkie.talkie.api.wtchat.ChatGroupIdInt?
        get() = wtState.currentDiscussionId
        set(value) { wtState.currentDiscussionId = value }

    private val callMap: WTRemoteCallApi by lazy { WTRemoteCall() }
    private val busMux: WTMessageBus by lazy { WTMessageBus() }
    private val moduleOp: WTModuleOpModApi by lazy {
        WTModuleOpMod(
            messageBus = busMux,
            remoteCall = callMap
        )
    }

    val messageBus: WTMessageBusApi
        get() = busMux

    val moduleOperations: WTModuleOpModApi
        get() = moduleOp

    val remoteCalls: WTRemoteCallApi
        get() = callMap

    private var runtimeInstance: CoroutineRuntime? = null

    val wtRuntime: CoroutineRuntime
        get() = runtimeInstance ?: error("Coroutine runtime has not been initialized")

    val wtScope: CoroutineScope
        get() = wtRuntime.scope

    lateinit var updateUiLiveData: UpdateUiLiveData
    val wtChat: WTChat
        get() = requireChat()
    val wtGlobalDiscussionMap: DiscussionMap
        get() = wtChat.discussionMap
    val wtGlobalGroupMap: ChatGroupMap
        get() = wtChat.groupMap
    val wtComm: WTComm
        get() = requireCommunication()
    lateinit var wtWifiD: walkie.wifidirect.WTWifiDirectManager
    lateinit var wtBcastReceiver: walkie.wifidirect.WiFiDirectBroadcastReceiver
    var customComposables: MutableMap<String, @Composable (Modifier, WTUITheme) -> Unit> = mutableMapOf()

    internal fun initializeRuntimeIfNeeded(): CoroutineRuntime = synchronized(this) {
        runtimeInstance ?: CoroutineRuntime.Custom(
            CoroutineRuntime.RunJob.Supervisor,
            CoroutineRuntime.RunDispatcher.Main
        ).also { runtimeInstance = it }
    }

    private var commInstance: WTComm? = null

    internal fun initializeCommunication(): WTComm = synchronized(this) {
        check(commInstance == null) { "WTComm has already been initialized" }
        val runtime = wtRuntime
        WTComm(
            nodeId = wtState.systemNodeId,
            scope = runtime.scope
        ).also { commInstance = it }
    }

    private fun requireCommunication(): WTComm =
        commInstance ?: error("WTComm has not been initialized")

    internal suspend fun onCommonDataMessage(
        busId: WTMessageBusId,
        message: WTBusMessageApi,
    ) {
        val tag = "channelOnReceive/${randomString(2U)}"
        val event = message.data ?: return
        logd(tag, "channelId: $busId inputType: ${event.type} input: $event")
        if (busId == WTMessageBusId.TOCommonData) {
            updateUiLiveData.update(event)
        } else {
            throw NoSuchElementException("$this: channelId: $busId no service available")
        }
    }

    internal fun beginInitialization(stage: InitializationStage): Boolean =
        wtState.beginInitialization(stage)

    internal fun completeInitialization(stage: InitializationStage) {
        wtState.completeInitialization(stage)
    }

    internal fun failInitialization(stage: InitializationStage, error: Throwable) {
        wtState.failInitialization(stage, error)
    }

    private var chatInstance: WTChat? = null

    internal fun requireChat(): WTChat =
        chatInstance ?: error("WTChat has not been initialized")

    internal fun initializeChat(): WTChat = synchronized(this) {
        check(chatInstance == null) { "WTChat has already been initialized" }
        val runtime = wtRuntime
            ?: error("Coroutine runtime must be initialized before WTChat")
        val groupMap = ChatGroupMap()
        val discussionMap = DiscussionMap(
            discussionMap = ChatDiscussionMap(),
            groupMap = groupMap,
            systemNode = wtState.systemNodeId,
            scope = runtime.scope
        )
        WTChat(
            state = wtState,
            groupMap = groupMap,
            discussionMap = discussionMap
        ).also { chatInstance = it }
    }

    suspend fun sendChatMessage(chatMessage: walkie.talkie.api.wtchat.ChatMessageAbs) {
        wtChat.sendMessage(chatMessage)
    }
}
