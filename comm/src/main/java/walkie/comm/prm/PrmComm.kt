package walkie.comm.prm

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import walkie.comm.CommDispatchEventId
import walkie.comm.CommPeerInfo
import walkie.comm.IpMesh
import walkie.comm.ip.IpComm
import walkie.comm.ip.IpCommPacketType
import walkie.talkie.api.WTBusMessage
import walkie.talkie.api.WTBusMessageApi
import walkie.talkie.api.WTBusEvent
import walkie.talkie.api.wtmodule.WTModuleOpModApi
import walkie.talkie.runtime.WTModuleOpMod
import walkie.talkie.api.WTMessageBusId
import walkie.talkie.api.wtchat.ChatGroupType
import walkie.talkie.api.wtcomm.CommPacket
import walkie.talkie.api.wtcomm.WTMedium
import walkie.talkie.api.wtsystem.NodeIdInt
import walkie.talkie.api.WTBusMessageType
import walkie.talkie.api.WTMessageBusApi
import walkie.talkie.runtime.WTMessageBus
import walkie.talkie.api.wtmodule.WTModOpMod
import walkie.util.api.MeshDispatchEventId
import walkie.util.api.MeshKey
import walkie.util.EventDispatcher
import walkie.util.Logging
import walkie.util.api.EventDispatcherApi
import walkie.util.api.LoggingApi
import walkie.util.inetToIpString
import walkie.util.logd
import walkie.util.logging
import walkie.util.randomString
import java.net.InetAddress

class PrmComm (
    private val node: NodeIdInt,
    val scope: CoroutineScope,
    private val _busMux: WTMessageBus = WTMessageBus(),
    private val _dispatchEvent: EventDispatcherApi<Any> = EventDispatcher(),
    private val _moduleOp: WTModuleOpModApi = WTModuleOpMod(
        messageBus = _busMux,
        remoteCall = null),
) :
    LoggingApi by Logging,
    WTMessageBusApi by _busMux,
    WTModuleOpModApi by _moduleOp,
    EventDispatcherApi<Any> by _dispatchEvent {
    val ipComm: IpComm = IpComm(node, scope)

    @Deprecated("Renamed to ipComm", level = DeprecationLevel.WARNING, replaceWith = ReplaceWith("ipComm"))
    val wtIPComm: IpComm
        get() = ipComm

    private val mesh: IpMesh = IpMesh(node.uid(), scope)

    private val prmMutex: Mutex = Mutex()

    @Volatile
    private var directNodes: List<String> = listOf()

    val directNodesSnapshot: List<String>
        get() =  directNodes

    private var groupInfoCache: Pair<String, String>? = null

    companion object {
        const val TAG = "PrmComm"
        val tagKClass = PrmComm::class
    }

    fun directPeer (node: String): CommPeerInfo? {
        return mesh.directPeer(MeshKey.Key(node))
    }

    fun directPeerAgeSeconds (node: String): Long {
        return mesh.directPeerAgeSeconds(MeshKey.Key(node)) ?: 0
    }

    init {
        logging(true)

        subscribe(
            to = WTModOpMod.To.PRMComm,
            onEvent = WTModOpMod.OnEvent(
                scope = scope,
                onEventCall = { busId, message ->
                    onBusMessage(busId, WTBusMessage(message.value!!))
                }
            )
        )

        mesh.registerUpdateCall { destPeer, json ->
            val tag = "meshPRMSend/${randomString(2U)}"
            val dest = destPeer.umCI
            logd(tagKClass, tag, "mesh sending: ${dest}/${inetToIpString(dest[0])} -> $json")
            ipComm.sendIpCommPacket(inetToIpString(dest[0]), dest[1], IpCommPacketType.ControlMesh, json)
        }
        mesh.subscribeEvent(MeshDispatchEventId.MeshNewPeer) { newPeer ->
            val added = prmMutex.withLock {
                if ((newPeer as String) !in directNodes) {
                    directNodes += newPeer
                    true
                } else {
                    false
                }
            }
            if (added) {
                dispatchEvent(MeshDispatchEventId.MeshNewPeer)
            }
            peersUpdateSendDebugInfo()
        }
        ipComm.subscribeEvent(CommDispatchEventId.ServerPort) { serverPort ->
            dispatchEvent(CommDispatchEventId.ServerPort, serverPort!!)
            peersUpdateSendDebugInfo()
        }
        mesh.subscribeEvent(MeshDispatchEventId.MeshResetPeers) { _ ->
            prmMutex.withLock {
                directNodes = emptyList()
            }
            dispatchEvent(MeshDispatchEventId.MeshResetPeers)
            peersUpdateSendDebugInfo()
        }
        mesh.subscribeEvent(MeshDispatchEventId.MeshLostPeer) { newPeer ->
            val removed = prmMutex.withLock {
                if ((newPeer as String) in directNodes) {
                    directNodes -= newPeer
                    true
                } else {
                    false
                }
            }
            if (removed) {
                dispatchEvent(MeshDispatchEventId.MeshLostPeer)
            }
            peersUpdateSendDebugInfo()
        }
        mesh.subscribeEvent(MeshDispatchEventId.MeshGetGroupOwner) { _ ->
            val tag = "CBMeshGetGroupOwner/${randomString(2u)}"

            logd(tag, "Requesting GroupOwnerInfo: groupInfoCache: $groupInfoCache")

            if (null != groupInfoCache) {
                mesh.addPeer(
                    MeshKey.Root,
                    CommPeerInfo(
                        node.id(),
                        node.unique,
                        WTMedium.WifiIp,
                        umCI = listOf(groupInfoCache!!.first, groupInfoCache!!.second),
                    )
                )
            }
            dispatchEvent(MeshDispatchEventId.MeshGetGroupOwner)
            peersUpdateSendDebugInfo()
        }
    }

    suspend fun sendCommPacket(commPacket: CommPacket): Boolean {
        val tag = "sendCommPacket/${randomString(2u)}"
        val directPeer = mesh.directPeer(MeshKey.Key(commPacket.receiverUid()))
        val receiverUid = commPacket.receiverUid()
        val logF =
            (commPacket.groupIdType == ChatGroupType.RemoteChat || commPacket.groupIdType == ChatGroupType.RemoteChatTesting)

        commPacket.logD(tag, logF)
        logd(tag, "${commPacket.senderUid()} -> ${commPacket.receiverUid()}/" + directPeer, logF)

        val umCI = directPeer?.umCI ?: run {
            logd(tag, "directPeer.umCI is NULL: $receiverUid $directPeer")
            return false
        }

        ipComm.sendIpCommPacket(
            umCI[0],
            umCI[1],
            IpCommPacketType.Data,
            commPacket.toJson()
        )
        return true
    }

    override suspend fun onBusMessage(
        busId: WTMessageBusId,
        msg: WTBusMessageApi
    ) {
        val tag = "channelOnReceive/${randomString(2u)}"
        val event = msg.data ?: return
        val type = event.type

        logd(
            tagKClass,
            tag,
            "channelId: $busId inputType: $type"
        )

        when (busId) {
            WTMessageBusId.ToPRMComm -> {
                when (event) {
                    is WTBusEvent.ControlMesh -> {
                        mesh.addPeersJson(event.json)
                    }
                    is WTBusEvent.LocalIp -> {
                        val localIpAddress = event.address
                        logd(tagKClass,
                            tag,
                            "$type localIpAddress: $localIpAddress")

                        send(
                            to = WTModOpMod.To.IpComm,
                            modMsg = WTModOpMod.Msg(
                                WTBusEvent.LocalIp(localIpAddress)
                            )
                        )
                        if (null != localIpAddress) {
                            mesh.addPeer(
                                MeshKey.Key(node.uid()),
                                CommPeerInfo(
                                    node.id(),
                                    node.unique,
                                    WTMedium.WifiIp,
                                    umCI = listOf(localIpAddress.toString(), ipComm.serverPort()!!.toString()),
                                )
                            )
                        } else {
                            /*
                            Don't reset anything in the mesh info. It will delete the group info
                            logd(tagKClass, tag,"Calling resetPeersInfo")
                            mesh.resetPeersInfo()
                            */
                        }
                    }
                    is WTBusEvent.GroupInfo -> {
                        val groupInfo = event
                        val groupOwnerName = groupInfo.ownerName
                        val groupIpAddress = groupInfo.address
                        val groupServerPort = groupInfo.serverPort
                        logd(tagKClass,
                            tag,
                            "$type groupOwnerName/groupIpAddress: $groupOwnerName/$groupIpAddress/$groupServerPort")
                        if (null != groupIpAddress &&
                            null != groupOwnerName &&
                            null != groupServerPort) {
                            /*
                            channelSend(
                                WTChannelId.RCToIpComm,
                                WTChannelMessageType.RCLocalIp,
                                groupIpAddress
                            )
                            */
                            mesh.addPeer(
                                MeshKey.Root,
                                CommPeerInfo(
                                    node.id(),
                                    node.unique,
                                    WTMedium.WifiIp,
                                    umCI = listOf(groupIpAddress.toString(), groupServerPort.toString()),
                                )
                            )
                            groupInfoCache = Pair(groupIpAddress.toString(), groupServerPort.toString())
                        } else {
                            logd(tagKClass, tag,"Calling resetPeersInfo")
                            mesh.resetPeersInfo()
                            groupInfoCache = null
                        }
                    }
                    else -> {
                        logd(tagKClass,
                            tag,
                            "Unprocessed input type $type")
                        throw (NotImplementedError(
                            "Not Implemented: " +
                                    "\nchannelId: $busId " +
                                    "\ninputType: $type " +
                                    "\ninput: $event "
                        ))
                    }
                }
            }
            else -> {
                throw (NotImplementedError("$tag channelId: $busId: inputType: $type Not Implemented "))
            }
        }
    }

    fun PrmComm.peersUpdateSendDebugInfo() {
        scope.launch {
            var str = "Peers List:"
            val directNodesCache = prmMutex.withLock {
                directNodes.toList()
            }
            directNodesCache.forEach { k ->
                val peer = directPeer(k)
                str += peer?.let { "\n\t${peer.uid} ${peer.umCI} ${directPeerAgeSeconds(k)}" }
            }
            send(
                to = WTModOpMod.To.Activity,
                modMsg = WTModOpMod.Msg(
                    WTBusEvent.MeshDebugInfoMessage(str)
                )
            )
        }
    }
}
