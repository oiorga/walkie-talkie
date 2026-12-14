package walkie.talkie.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import kotlinx.coroutines.CoroutineScope
import walkie.chat.ChatGroupMap
import walkie.comm.WTComm
import walkie.talkie.BuildConfig
import walkie.talkie.api.WTBusMessageApi
import walkie.talkie.api.WTBusEvent
import walkie.talkie.api.wtchat.ChatGroupIdInt
import walkie.talkie.api.wtchat.ChatGroupType
import walkie.talkie.api.wtchat.ChatMessageAbs
import walkie.talkie.api.wtsystem.NodeIdInt
import walkie.talkie.globalmap.DiscussionMap
import walkie.talkie.ui.nav.wtChatUpdateUI
import walkie.talkie.ui.screens.WTUITheme
import walkie.talkie.viewmodel.WTViewModel
import walkie.talkie.api.wtModule.WTModuleOpModApi
import walkie.talkie.api.WTMessageBusId
import walkie.talkie.api.wtdebug.WTDebugInt
import walkie.talkie.api.WTMessageBusApi
import walkie.talkie.runtime.WTMessageBus
import walkie.talkie.api.WTRemoteCallApi
import walkie.util.CoroutineRuntime
import walkie.util.Logging
import walkie.util.api.LoggingApi
import walkie.util.logd
import walkie.util.logging
import walkie.util.randomString
import walkie.wifidirect.WTWifiDirectManager
import walkie.wifidirect.WiFiDirectBroadcastReceiver

class WTDataHub internal constructor (
    private val _callMap: WTRemoteCallApi,
    private val _busMux: WTMessageBus,
    private val _moduleOp: WTModuleOpModApi,
    private val wtState: WTState,
    private val commProvider: () -> WTComm,
) :
    LoggingApi by Logging,
    WTRemoteCallApi by _callMap,
    WTMessageBusApi by _busMux,
    WTModuleOpModApi by _moduleOp,
    WTDebugInt
{
    companion object {
        private var installed: WTDataHub? = null

        val ONE: WTDataHub
            get() = synchronized(this) {
                installed ?: error("WTDataHub has not been installed by WTRoot")
            }

        internal fun install(
            callMap: WTRemoteCallApi,
            busMux: WTMessageBus,
            moduleOp: WTModuleOpModApi,
            state: WTState,
            commProvider: () -> WTComm,
        ): WTDataHub = synchronized(this) {
            check(installed == null) { "WTDataHub has already been installed" }
            WTDataHub(callMap, busMux, moduleOp, state, commProvider)
                .also { installed = it }
        }

        const val TAG = "WTDataHub"
    }

    val tag = TAG

    init {
        logging(true)
        logd(tag, "init")
        /* registerRemoteCall(RemoteCallId.RCUpdateUI) { run { updateUiLiveData.update() } } */
    }

    // They say view model should not be exposed here, in the global data structures that keeps general info related to app modules
    var wtVModel: WTViewModel? = null

    var wtSystemNodeId: NodeIdInt
        get() = wtState.systemNodeId
        set(value) {
            wtState.systemNodeId = value
        }

    var wtDeviceName: String
        get() = wtState.deviceName
        set(value) {
            wtState.deviceName = value
        }

    lateinit var updateUiLiveData: UpdateUiLiveData
    var wtCurrentDiscussionId: ChatGroupIdInt?
        get() = wtState.currentDiscussionId
        set(value) {
            wtState.currentDiscussionId = value
        }
    lateinit var wtChat: WTChat

    val wtGlobalDiscussionMap: DiscussionMap
        get() = wtChat.discussionMap

    val wtGlobalGroupMap: ChatGroupMap
        get() = wtChat.groupMap

    val wtComm: WTComm
        get() = commProvider()
    lateinit var wtWifiD: WTWifiDirectManager
    lateinit var wtBcastReceiver: WiFiDirectBroadcastReceiver

    lateinit var wtRuntime: CoroutineRuntime
    lateinit var wtScope: CoroutineScope

    /* lateinit var wtLCObs: LifeCycleObserver */

    private var wtDebug: Boolean? = BuildConfig.DEBUG

    var customComposables: MutableMap<String, @Composable (Modifier, WTUITheme) -> Unit> = mutableMapOf()

    override fun wtDebug(onOff: Boolean? ): Boolean {
        if (null != onOff) wtDebug = onOff
        return (true == wtDebug)
    }

    override suspend fun onBusMessage(
        busId: WTMessageBusId,
        msg: WTBusMessageApi
        ) {
        val tag = "channelOnReceive/${randomString(2U)}"
        val event = msg.data ?: return
        val type = event.type

        logd(tag, "channelId: $busId inputType: $type input: $event")
        when (busId) {
            WTMessageBusId.TOCommonData -> {
                if (updateUI(event))
                    updateUiLiveData.update()
            }
            else -> {
                logd(tag, "channelId: $busId no service available")
                throw (NoSuchElementException("${this}: channelId: $busId no service available"))
            }
        }
    }

    suspend fun sendChatMessage(chatMessage: ChatMessageAbs) {
        wtChat.sendMessage(chatMessage)
    }
}

internal fun WTDataHub.updateUI(
    event: WTBusEvent
): Boolean {
    val tag = "updateUI/${randomString(2U)}"
    val updateUI: Boolean = when (event) {
        is WTBusEvent.UpdateChatUI -> {
            wtChatUpdateUI(event.groupType, wtVModel?.currentScreen())
        }
        else -> {
            true
        }
    }
    return updateUI
}

class UpdateUiLiveData {
    private var _counter: MutableLiveData<Long> = MutableLiveData<Long>()

    init {
        _counter.value = 0
    }

    val counter: LiveData<Long>
        get() = _counter

    fun update() {
        _counter.value = _counter.value?.plus(1)
    }
}
