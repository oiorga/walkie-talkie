package walkie.talkie

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.NEARBY_WIFI_DEVICES
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.p2p.WifiP2pManager
import android.net.wifi.p2p.WifiP2pManager.ACTION_WIFI_P2P_LISTEN_STATE_CHANGED
import android.net.wifi.p2p.WifiP2pManager.ACTION_WIFI_P2P_REQUEST_RESPONSE_CHANGED
import android.net.wifi.p2p.WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION
import android.net.wifi.p2p.WifiP2pManager.WIFI_P2P_DISCOVERY_CHANGED_ACTION
import android.net.wifi.p2p.WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION
import android.net.wifi.p2p.WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION
import android.net.wifi.p2p.WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION
import android.os.Build
import android.os.Bundle
import android.os.StrictMode
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Observer
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import walkie.chat.ChatDiscussion
import walkie.chat.ChatGroupId
import walkie.chat.ChatMessage
import walkie.chat.ChatMessageItem
import walkie.chat.ChatMessageItemList
import walkie.chat.Receiver
import walkie.chat.Sender
import walkie.comm.WTComm
import walkie.talkie.api.WTBusMessage
import walkie.talkie.api.WTBusMessageApi
import walkie.talkie.api.WTBusEvent
import walkie.talkie.api.wtModule.WTModuleOpModApi
import walkie.talkie.runtime.WTModuleOpMod
import walkie.talkie.api.WTMessageBusId
import walkie.talkie.api.wtchat.ChatGroupType
import walkie.talkie.api.wtmisc.InfoMap
import walkie.talkie.api.wtmisc.WTNavigation
import walkie.talkie.api.WTMessageBusApi
import walkie.talkie.runtime.WTMessageBus
import walkie.talkie.api.WTRemoteCallApi
import walkie.talkie.runtime.WTRemoteCall
import walkie.talkie.api.WTRemoteCallId
import walkie.talkie.api.wtModule.WTModOpMod
import walkie.talkie.ui.nav.WTNavInit
import walkie.talkie.ui.screens.customComposablesInit
import walkie.talkie.viewmodel.WTViewModel
import walkie.talkie.viewmodel.WTViewModelFactory
import walkie.util.Logging
import walkie.util.api.LoggingApi
import walkie.util.logd
import walkie.util.logging
import walkie.util.randomString
import walkie.util.tryExecute
import walkie.util.tryExecuteSuspend
import kotlin.getValue
import kotlin.system.exitProcess

class WTActivity(
    private val _busMux: WTMessageBus = WTMessageBus(),
    private val _callMap: WTRemoteCall = WTRemoteCall(),
    private val moduleOp: WTModuleOpModApi = WTModuleOpMod(_busMux, _callMap),
) :
    ComponentActivity(),
    LoggingApi by Logging,
    WTModuleOpModApi by moduleOp,
    WTMessageBusApi by _busMux,
    WTRemoteCallApi by _callMap {

        companion object {
            const val TAG = "WTActivity"
            val TAGKClass = WTActivity::class
            const val PERMISSION_REQUEST_CODE = 2
    }

    val intentFilter = IntentFilter().apply {
        addAction(WIFI_P2P_STATE_CHANGED_ACTION)
        addAction(WIFI_P2P_PEERS_CHANGED_ACTION)
        addAction(WIFI_P2P_CONNECTION_CHANGED_ACTION)
        addAction(WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
        addAction(WIFI_P2P_DISCOVERY_CHANGED_ACTION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            addAction(ACTION_WIFI_P2P_REQUEST_RESPONSE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            addAction(ACTION_WIFI_P2P_LISTEN_STATE_CHANGED)
        }
    }

    val tag = TAG

    private val walkieTalkie by lazy {
        application as WalkieTalkie
    }

    private val wtRoot by lazy {
        walkieTalkie.wtRoot
    }

    val wtHub by lazy {
        wtRoot.legacyHub
    }

    val wtVModel by viewModels<WTViewModel> {
        WTViewModelFactory(wtHub)
    }

    val wtComm: WTComm
        get() = wtHub.wtComm

    val wtScope: CoroutineScope
        get() = wtHub.wtScope

    fun wtDebug (): Boolean {
        return wtHub.wtDebug()
    }

    init {
        /*
        Logging.ONE.setGlobal(true)
        Logging.enable(enclosingClass = LazyListState::class, true)
        Logging.enable(enclosingClass = CoroutineScope::class, true)
        */
        logging(true)
    }

    private suspend fun wifiCleanUp() {
        val tag = "wifiCleanUp/${randomString(2U)}"
        logd(tag, "wifiCleanUp")
        wtHub.wtWifiD.stop()
    }

    override fun onStart() {
        val tag = "wifiCleanUp/${randomString(2U)}"
        logd(tag, "onStart")
        super.onStart()
    }

    override fun onRestart() {
        val tag = "wifiCleanUp/${randomString(2U)}"
        logd(tag, "onRestart")
        super.onRestart()
    }

    override fun onStop() {
        val tag = "wifiCleanUp/${randomString(2U)}"
        logd(tag, "onStop")
        super.onStop()

        if (wtDebug()) {
            kill()
        }
    }

    override fun onDestroy() {
        val tag = "wifiCleanUp/${randomString(2U)}"
        logd(tag, "onDestroy")

        super.onDestroy()
        if (wtDebug()) {
            kill()
        }
    }

    private fun kill() {
        wtScope.launch() {
            withContext(NonCancellable) {
                wifiCleanUp()
                wtScope.cancel()
                finishAffinity()
                finishAndRemoveTask()
                exitProcess(0)
            }
        }
    }

    override fun onResume() {
        val tag = "wifiCleanUp/${randomString(2U)}"
        logd(tag, "onResume")

        super.onResume()
        wtHub.wtBcastReceiver.also { bcastReceiver ->
            ContextCompat.registerReceiver(this, bcastReceiver, intentFilter, ContextCompat.RECEIVER_EXPORTED)
        }
    }

    override fun onPause() {
        val tag = "wifiCleanUp/${randomString(2U)}"
        logd(tag, "onPause")

        super.onPause()
        wtHub.wtBcastReceiver.also { bcastReceiver ->
            this.unregisterReceiver(bcastReceiver)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val tag = "wifiCleanUp/${randomString(2U)}"

        logd(tag, "onCreate")

        super.onCreate(savedInstanceState)

        wtVModel.lateInit()
        wtHub.updateUiLiveData.counter.observe(this, Observer<Long> { wtVModel.changed() })

        customComposablesInit()

        wtCustomInit()

        installSplashScreen()
        /* In order to be able to use Java sockets from this activity */
        StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder().permitAll().build())
        enableEdgeToEdge()

        /* In order to have the topBar not to scroll up when textInput. To Revisit */
        /* Redundant with
           <activity android:windowSoftInputMode="adjustResize" </activity>
           in AndroidManifest.xml
        */
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        logd(tag, "navDest: ${wtVModel.currentScreen()}")

        setContent {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {

                logd(tag, "navDest: ${wtVModel.currentScreen()}")
                WTNavInit(
                    navController = rememberNavController(),
                    startDestination = WTNavigation.WT
                )
            }
        }

        wtHub.wtWifiD.main(1000L)
    }

    private val groupIdWDI = "WIFI Direct Info"
    private val info1 = InfoMap(groupIdWDI)
    override suspend fun onBusMessage(
        busId: WTMessageBusId,
        msg: WTBusMessageApi
    ) {
        when (busId) {
            WTMessageBusId.ToActivity -> {
                when (val event = msg.data) {
                    is WTBusEvent.WifiDebugInfoMessage -> {
                        val data = event.message
                        val groupId = groupIdWDI
                        if (info1["b"] != data) {
                            info1["b"] = data
                            wtHub.wtGlobalDiscussionMap.replaceDiscussion(
                                ChatGroupId(
                                    groupId = groupId,
                                    type = ChatGroupType.LocalDebug
                                ), ChatDiscussion(ChatGroupId(groupId = groupIdWDI, type = ChatGroupType.LocalDebug))
                            )
                            val message = ChatMessage(
                                sender = Sender(wtHub.wtSystemNodeId),
                                receiver = Receiver(
                                    wtHub.wtSystemNodeId,
                                    ChatGroupId(groupId = groupId, type = ChatGroupType.LocalDebug)
                                ),
                                groupId = ChatGroupId(groupId = groupId, type = ChatGroupType.LocalDebug),
                                chatMessageItemList = ChatMessageItemList(
                                    mutableListOf(
                                        ChatMessageItem.Builder().value(info1.toString).build()
                                    )
                                )
                            )
                            wtHub.sendChatMessage(message)
                        }
                    }
                    is WTBusEvent.MeshDebugInfoMessage -> {
                        val data = event.message
                        val groupId = groupIdWDI
                        if (info1["a"] != data) {
                            info1["a"] = data
                            wtHub.wtGlobalDiscussionMap.replaceDiscussion(
                                ChatGroupId(
                                    groupId = groupId,
                                    type = ChatGroupType.LocalDebug
                                ), ChatDiscussion(ChatGroupId(groupId = groupId, type = ChatGroupType.LocalDebug))
                            )
                            val message = ChatMessage(
                                sender = Sender(wtHub.wtSystemNodeId),
                                receiver = Receiver(
                                    wtHub.wtSystemNodeId,
                                    ChatGroupId(groupId = groupId, type = ChatGroupType.LocalDebug)
                                ),
                                groupId = ChatGroupId(groupId = groupId, type = ChatGroupType.LocalDebug),
                                chatMessageItemList = ChatMessageItemList(
                                    mutableListOf(
                                        ChatMessageItem.Builder().value(info1.toString).build()
                                    )
                                )
                            )
                            wtHub.sendChatMessage(message)
                        }
                    }
                    WTBusEvent.WifiRestartChannel -> {
                        logd(tag, "RCWifiRestartChannel")
                        wifiRestartChannel()
                        wtHub.wtComm.wtPRMComm.wtIPComm.stop()
                    }
                    else -> {
                        logd(tag, "channelOnReceive channelMessageType $busId/${event?.type}. Not implemented.")
                        throw (NotImplementedError("$tag: channelOnReceive channelMessageType $busId/${event?.type}. Not implemented."))
                    }
                }
            }
            else -> {
                logd(tag, "channelOnReceive channelId $busId not implemented.")
                throw (NotImplementedError("$tag: channelId channelMessageType: $busId not implemented."))
            }
        }
    }
}

internal fun WTActivity.wifiInitChannel() {
    val tag = "wifiStartChannel/${randomString(2u)}"

    logd(tag, "Entry")

    val manager = wtHub.wtWifiD.manager
    val channel: WifiP2pManager.Channel? =
        manager.initialize(this.applicationContext, mainLooper, null)
    logd(tag, "Requested new channel ${channel.toString()}")

    channel?.also {
        wtHub.wtWifiD.attachChannel(it)
    }
}

internal fun WTActivity.wifiBindReceiver() {
    val tag = "wifiBindReceiver/${randomString(2u)}"

    logd(tag, "Entry")

    wtHub.wtBcastReceiver.let { bCastReceiver ->
        tryExecute (
            rethrowException = false,
            crashOnException = false,
            tryBlock = {
                unregisterReceiver(bCastReceiver)
            },
            onException = { e ->
                logd(tag, "Broadcast receiver not registered: ${e.toString()}")
            }
        )

        ContextCompat.registerReceiver(
            this,
            wtHub.wtBcastReceiver,
            intentFilter,
            ContextCompat.RECEIVER_EXPORTED
        )
    }
}

internal fun WTActivity.wifiRestartChannel() {
    val tag = "wifiRestartChannel/${randomString(2u)}"

    logd(tag, "Entry")

    wifiInitChannel()
    wifiBindReceiver()
    wtHub.wtWifiD.main(1000L)
}

internal fun WTActivity.wtDeviceName() : String{
    return Settings.Global.getString(contentResolver, Settings.Global.DEVICE_NAME)
}

internal fun WTActivity.requestWifiPermissions() {
    logd(tag, "WTActivity.requestWifiPermissions")
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ActivityCompat.requestPermissions(
            this,
            arrayOf(ACCESS_FINE_LOCATION, NEARBY_WIFI_DEVICES /*, ACCESS_BACKGROUND_LOCATION */),
            WTActivity.PERMISSION_REQUEST_CODE
        )
    } else {
        ActivityCompat.requestPermissions(
            this,
            arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION),
            WTActivity.PERMISSION_REQUEST_CODE
        )
    }
}

internal fun WTActivity.hasWifiPermissions(): Boolean {
    val ret = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        (ActivityCompat.checkSelfPermission(
            this,
            NEARBY_WIFI_DEVICES
        ) == PackageManager.PERMISSION_GRANTED || ActivityCompat.checkSelfPermission(
            this,
            ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED)
    } else {
        (ActivityCompat.checkSelfPermission(
            this,
            ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED || ActivityCompat.checkSelfPermission(
            this,
            ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED)
    }

    logd(tag, "WTActivity.wifiDPermission: $ret")
    return ret
}

internal fun WTActivity.wtCustomInit(){
    logd(tag,"WTActivity.wtHubInit")

    if (!hasWifiPermissions())
        requestWifiPermissions()
    wifiInitChannel()
    wifiBindReceiver()

    registerRemoteCall(WTRemoteCallId.RCCheckWifiDPermissions) { _ -> hasWifiPermissions() }
    registerRemoteCall(WTRemoteCallId.RCRequestWifiDPermissions) { _ -> requestWifiPermissions() }
    remoteCallAdd( wtHub.wtWifiD)
    busJoin(wtHub)

    /*
    pipeSubscribe(PipeId.ToActivity, wtScope, true,::onPipeMessage)
    */

    subscribe(
        to = WTModOpMod.To.Activity,
        onEvent = WTModOpMod.OnEvent(
            scope = wtScope,
            onEventCall = { busId, message ->
                onBusMessage(
                    busId,
                    WTBusMessage(message.value!!))
            }
        )
    )

    /* To move to App init section */
    wtHub.wtComm.start()

}
