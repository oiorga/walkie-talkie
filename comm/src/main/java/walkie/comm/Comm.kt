package walkie.comm

import kotlinx.coroutines.CoroutineScope
import walkie.comm.ip.ipCommMain
import walkie.comm.prm.PrmComm
import walkie.talkie.api.wtmodule.WTModuleOpModApi
import walkie.talkie.runtime.WTModuleOpMod
import walkie.talkie.runtime.WTMessageBus
import walkie.talkie.api.WTMessageBusApi
import walkie.talkie.api.wtmodule.WTModOpMod
import walkie.talkie.api.WTBusMessage
import walkie.talkie.api.WTBusMessageApi
import walkie.talkie.api.WTBusEvent
import walkie.talkie.api.WTMessageBusId
import walkie.talkie.api.wtchat.ChatGroupType
import walkie.talkie.api.wtcomm.CommPacket
import walkie.talkie.api.wtcomm.CommPacketInt
import walkie.talkie.api.wtcomm.WTCommChatMessageIn
import walkie.talkie.api.wtcomm.WTCommChatMessageOut
import walkie.talkie.api.wtcomm.WTCommPacketIn
import walkie.talkie.api.wtcomm.WTCommPacketOut
import walkie.talkie.api.wtsystem.NodeIdInt
import walkie.util.Logging
import walkie.util.api.LoggingApi
import walkie.util.api.MeshDispatchEventId
import walkie.util.logd
import walkie.util.logging
import walkie.util.randomString

class Comm (
    private val nodeId: NodeIdInt,
    val scope: CoroutineScope,
    private val _busMux: WTMessageBus = WTMessageBus(),
    private val _moduleOp: WTModuleOpModApi = WTModuleOpMod(
        messageBus = _busMux,
        remoteCall = null),
) :
    WTMessageBusApi by _busMux,
    WTModuleOpModApi by _moduleOp,
    LoggingApi by Logging,
    WTCommChatMessageIn,
    WTCommChatMessageOut,
    WTCommPacketOut,
    WTCommPacketIn
{
    val prmComm: PrmComm = PrmComm(nodeId, scope)

    companion object {
        const val TAG = "Comm"
        val tagKClass = Comm::class
    }

    val tag = TAG

    private fun directNodes(): List<String> {
        return prmComm.directNodesSnapshot
    }

    fun directNodesInfo(): List<CommPeerInfo> {
        val tag = "directNodesInfo/${randomString(2U)}"
        val directNodesList = mutableListOf<CommPeerInfo>()

        directNodes().filter { peer ->
            peer != nodeId.uid()
        }.forEach { peer ->
            val directPeer = prmComm.directPeer(peer)
            if (null != directPeer) {
                directNodesList.add(directPeer)
            } else {
                logd(tag, "$peer has directPeer NULL")
                throw (NullPointerException("$peer has directPeer NULL"))
            }
        }
        return directNodesList
    }

    init {
        logging(true)
        logd(tag, "Init Entry")

        /*
        this.registerReceiver(PipeId.ToPRMComm, prmComm.scope, prmComm)
        prmComm.ipComm.registerReceiver(PipeId.ToComm, scope, this)
        */

        /*
        pipeSubscribe(PipeId.ToComm, scope, true, ::onPipeMessage)
        */

        subscribe(
            to = WTModOpMod.To.Comm,
            onEvent = WTModOpMod.OnEvent(
                scope = scope,
                onEventCall = { busId, message ->
                    onBusMessage(busId, WTBusMessage(message.value!!))
                })
        )

        prmComm.subscribeEvent(MeshDispatchEventId.MeshNewPeer) { _ ->
            send(
                to = WTModOpMod.To.CommonData,
                modMsg = WTModOpMod.Msg(
                    event = WTBusEvent.UpdatePeersUI
                )
            )
        }
        prmComm.subscribeEvent(CommDispatchEventId.ServerPort) { serverPort ->
            logd(tag, "$this sending serverPort: $serverPort to RCToWifi")

            send(
                to = WTModOpMod.To.Wifi,
                modMsg = WTModOpMod.Msg(
                    WTBusEvent.LocalServerPort(serverPort!! as Int)
                )
            )
        }
        logd(tag, "Init Exit")
    }

    fun start() {
        prmComm.ipComm.ipCommMain(scope)
    }

    private suspend fun chatMessageLoopback(commPacket: CommPacketInt) {
        chatMessageOut(commPacket)
    }

    override suspend fun chatMessageIn(commPacket: CommPacketInt) {
        commPacketOut(commPacket)
    }

    override suspend fun chatMessageOut(commPacket: CommPacketInt) {
        send(
            to = WTModOpMod.To.Chat,
            modMsg = WTModOpMod.Msg(
                WTBusEvent.CommToChatPacket(commPacket as CommPacket)
            )
        )
    }

    override suspend fun commPacketOut(commPacket: CommPacketInt) {
        val tag = "commPacketOut/${randomString(2U)}"
        val logF = (commPacket.groupIdType == ChatGroupType.RemoteChat || commPacket.groupIdType == ChatGroupType.RemoteChatTesting)
        logd(tag, "Entry", logF)
        commPacket.logD(tag, logF)
        if (commPacket.groupIdType == ChatGroupType.RemoteChat ||
            commPacket.groupIdType == ChatGroupType.RemoteChatTesting) {
            prmComm.sendCommPacket(commPacket as CommPacket)
        }
    }

    override suspend fun onBusMessage(busId: WTMessageBusId, msg: WTBusMessageApi) {
        val tag = "channelOnReceive/${randomString(2U)}"
        val event = msg.data ?: return
        val type = event.type
        val logF = (event is WTBusEvent.ChatMessage || event is WTBusEvent.ChatMessageLoopback)
        logd(tag, "channelOnReceive: channelId: $busId inputType: $type")

        when (busId) {
            WTMessageBusId.ToComm -> {
                when (event) {
                    is WTBusEvent.WifiMessage -> {
                        commPacketIn(event.packet)
                    }
                    is WTBusEvent.ChatMessage -> {
                        commPacketOut(event.packet)
                    }
                    is WTBusEvent.ChatMessageLoopback -> {
                        chatMessageLoopback(event.packet)
                    }
                    is WTBusEvent.LocalIp -> {
                        send(
                            to = WTModOpMod.To.PRMComm,
                            modMsg = WTModOpMod.Msg(
                                event
                            )
                        )
                    }
                    is WTBusEvent.GroupInfo -> {
                        send(
                            to = WTModOpMod.To.PRMComm,
                            modMsg = WTModOpMod.Msg(
                                event
                            )
                        )
                    }
                    else -> {
                        throw (NotImplementedError("$TAG: channelOnReceive: channelId: $busId: inputType: $type Not Implemented "))
                    }
                }
            }
            else -> {
                throw (NotImplementedError("$TAG: channelOnReceive: channelId: $busId: inputType: $type Not Implemented "))
            }
        }
    }

    override suspend fun commPacketIn(commPacket: CommPacketInt) {
        val tag = "commPacketIn/${randomString(2U)}"
        /* val logF = (commPacket.groupIdType == ChatGroupType.RemoteChat || commPacket.groupIdType == ChatGroupType.RemoteChatTesting) */
        commPacket.logD(tag)
        chatMessageOut(commPacket)
    }
}

/*
@Deprecated("Renamed to Comm", level = DeprecationLevel.WARNING, replaceWith = ReplaceWith("Comm"))
typealias WTComm = Comm

@Deprecated("Renamed to CommDispatchEventId", level = DeprecationLevel.WARNING, replaceWith = ReplaceWith("CommDispatchEventId"))
typealias WTCommDispatchEventId = CommDispatchEventId

@Deprecated("Renamed to CommPeerInfo", level = DeprecationLevel.WARNING, replaceWith = ReplaceWith("CommPeerInfo"))
typealias WTCommPeerInfo = CommPeerInfo

@Deprecated("Renamed to IpMesh", level = DeprecationLevel.WARNING, replaceWith = ReplaceWith("IpMesh"))
typealias WTIpMesh = IpMesh

@Deprecated("Renamed to IpCommStatic", level = DeprecationLevel.WARNING, replaceWith = ReplaceWith("IpCommStatic"))
typealias WTIpCommStatic = IpCommStatic

@Deprecated("Renamed to IpComm", level = DeprecationLevel.WARNING, replaceWith = ReplaceWith("IpComm"))
typealias WTIpComm = IpComm

@Deprecated("Renamed to IpPacketComm", level = DeprecationLevel.WARNING, replaceWith = ReplaceWith("IpPacketComm"))
typealias WTIpPacketComm = IpPacketComm

@Deprecated("Renamed to IpCommPacketType", level = DeprecationLevel.WARNING, replaceWith = ReplaceWith("IpCommPacketType"))
typealias WTIpCommPacketType = IpCommPacketType

@Deprecated("Renamed to PrmComm", level = DeprecationLevel.WARNING, replaceWith = ReplaceWith("PrmComm"))
typealias WTPrmComm = PrmComm
*/