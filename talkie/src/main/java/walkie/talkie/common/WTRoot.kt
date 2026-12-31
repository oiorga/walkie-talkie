package walkie.talkie.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.coroutines.CoroutineScope
import walkie.talkie.api.WTRemoteCallApi
import walkie.talkie.api.WTBusMessageApi
import walkie.talkie.api.WTMessageBusId
import walkie.talkie.api.WTMessageBusApi
import walkie.talkie.api.wtmodule.WTModuleOpModApi
import walkie.chat.ChatDiscussionMap
import walkie.chat.ChatGroupMap
import walkie.comm.Comm
import walkie.talkie.globalmap.DiscussionMap
import walkie.talkie.runtime.WTMessageBus
import walkie.talkie.runtime.WTModuleOpMod
import walkie.talkie.runtime.WTRemoteCall
import walkie.talkie.ui.screens.WTUiTheme
import walkie.util.CoroutineRuntime
import walkie.util.Logging
import walkie.util.api.LoggingApi
import walkie.util.logd
import walkie.util.randomString
import walkie.wifidirect.WifiDirectBroadcastReceiver
import walkie.wifidirect.WifiDirectManager

/**
 * Composition root for the Walkie Talkie application runtime.
 */
class WTRoot : LoggingApi by Logging {
    val state: WTState = WTState()
    val debug: WTDebug = WTDebug()

    var systemNodeId: walkie.talkie.api.wtsystem.NodeIdInt
        get() = state.systemNodeId
        set(value) { state.systemNodeId = value }

    var deviceName: String
        get() = state.deviceName
        set(value) { state.deviceName = value }

    var currentDiscussionId: walkie.talkie.api.wtchat.ChatGroupIdInt?
        get() = state.currentDiscussionId
        set(value) { state.currentDiscussionId = value }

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

    val runtime: CoroutineRuntime
        get() = runtimeInstance ?: error("Coroutine runtime has not been initialized")

    val scope: CoroutineScope
        get() = runtime.scope

    lateinit var updateUiLiveData: UpdateUiLiveData
    val chat: WTChat
        get() = requireChat()
    val globalDiscussionMap: DiscussionMap
        get() = chat.discussionMap
    val globalGroupMap: ChatGroupMap
        get() = chat.groupMap
    val comm: Comm
        get() = requireCommunication()
    lateinit var wifiDirectManager: WifiDirectManager
    lateinit var broadcastReceiver: WifiDirectBroadcastReceiver
    var customComposables: MutableMap<String, @Composable (Modifier, WTUiTheme) -> Unit> = mutableMapOf()

    internal fun initializeRuntimeIfNeeded(): CoroutineRuntime = synchronized(this) {
        runtimeInstance ?: CoroutineRuntime.Custom(
            CoroutineRuntime.RunJob.Supervisor,
            CoroutineRuntime.RunDispatcher.Main
        ).also { runtimeInstance = it }
    }

    private var commInstance: Comm? = null

    internal fun initializeCommunication(): Comm = synchronized(this) {
        check(commInstance == null) { "Comm has already been initialized" }
        val runtime = runtime
        Comm(
            nodeId = state.systemNodeId,
            scope = runtime.scope
        ).also { commInstance = it }
    }

    private fun requireCommunication(): Comm =
        commInstance ?: error("Comm has not been initialized")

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
        state.beginInitialization(stage)

    internal fun completeInitialization(stage: InitializationStage) {
        state.completeInitialization(stage)
    }

    internal fun failInitialization(stage: InitializationStage, error: Throwable) {
        state.failInitialization(stage, error)
    }

    private var chatInstance: WTChat? = null

    internal fun requireChat(): WTChat =
        chatInstance ?: error("Chat has not been initialized")

    internal fun initializeChat(): WTChat = synchronized(this) {
        check(chatInstance == null) { "Chat has already been initialized" }
        val runtime = runtime
        val groupMap = ChatGroupMap()
        val discussionMap = DiscussionMap(
            discussionMap = ChatDiscussionMap(),
            groupMap = groupMap,
            systemNode = state.systemNodeId,
            scope = runtime.scope
        )
        WTChat(
            state = state,
            groupMap = groupMap,
            discussionMap = discussionMap
        ).also { chatInstance = it }
    }

    suspend fun sendChatMessage(chatMessage: walkie.talkie.api.wtchat.ChatMessageAbs) {
        chat.sendMessage(chatMessage)
    }
}
