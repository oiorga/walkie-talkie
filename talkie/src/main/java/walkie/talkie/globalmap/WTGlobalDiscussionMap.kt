package walkie.talkie.globalmap

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import walkie.chat.ChatDiscussion
import walkie.chat.ChatGroupId
import walkie.chat.ChatGroupMap
import walkie.chat.ChatMessage
import walkie.chat.ChatMessageItem
import walkie.chat.ChatMessageItemList
import walkie.chat.Receiver
import walkie.chat.Sender
import walkie.talkie.api.WTBusMessage
import walkie.talkie.api.WTBusMessageApi
import walkie.talkie.api.WTBusEvent
import walkie.talkie.api.wtModule.WTModuleOpModApi
import walkie.talkie.runtime.WTModuleOpMod
import walkie.talkie.api.WTMessageBusId
import walkie.talkie.api.wtchat.ChatGroupType
import walkie.talkie.api.wtchat.ChatMessageAbs
import walkie.talkie.api.wtchat.DiscussionAbs
import walkie.talkie.api.wtchat.DiscussionMapAbs
import walkie.talkie.api.wtcomm.CommPacket
import walkie.talkie.api.wtsystem.NodeIdInt
import walkie.talkie.runtime.WTMessageBus
import walkie.talkie.api.WTMessageBusApi
import walkie.talkie.runtime.WTRemoteCall
import walkie.talkie.api.WTRemoteCallApi
import walkie.talkie.api.wtModule.WTModOpMod
import walkie.talkie.common.UpdateUiLiveData
import walkie.talkie.node.NodeId
import walkie.util.Logging
import walkie.util.api.LoggingApi
import walkie.util.logd
import walkie.util.logging
import walkie.util.randomString

data class DiscussionMap(
    val discussionMap: DiscussionMapAbs,
    private val groupMap: ChatGroupMap,
    private val systemNode: NodeIdInt,
    val scope: CoroutineScope,
    private val _callMap: WTRemoteCallApi = WTRemoteCall(),
    private val _busMux: WTMessageBus = WTMessageBus(),
    private val _moduleOp: WTModuleOpModApi = WTModuleOpMod(
        messageBus = _busMux,
        remoteCall = _callMap)
) :
    LoggingApi by Logging,
    WTRemoteCallApi by _callMap,
    WTModuleOpModApi by _moduleOp,
    WTMessageBusApi by _busMux
{
    lateinit var updateUiLiveData: UpdateUiLiveData

    companion object {
        const val TAG = "GlobalDiscussionMap"
    }

    val mutex = Mutex()

    init {
        logging(true)
        
        logd(TAG, "init")

        subscribe(
            to = WTModOpMod.To.Chat,
            onEvent = WTModOpMod.OnEvent(
                scope = scope,
                onEventCall = { busId, message ->
                    onBusMessage(
                        busId = busId,
                        msg = WTBusMessage(message.value!!)
                    )
                }
            )
        )
    }

    private suspend fun addMessage(chatMessage: ChatMessageAbs) {
        val tag = "addMessage/${randomString(2U)}"
        val logF = (chatMessage.groupId.type == ChatGroupType.RemoteChatTesting || chatMessage.groupId.type == ChatGroupType.RemoteChat)

        val type = chatMessage.groupId.type
        val gIdSender = ChatGroupId(chatMessage.sender.node.uid(), chatMessage.sender.node.id(), type = type)
        val gIdGroup = ChatGroupId(chatMessage.groupId.groupId, chatMessage.groupId.groupName, type = type)
        val gIdReceiver = ChatGroupId(chatMessage.receiver.node.uid(), chatMessage.receiver.node.id(), type = type)
        val gIdMe = ChatGroupId(systemNode.uid(), systemNode.id(), type = type)
        val gIdBogus = ChatGroupId("Bogus", "Bogus", type = ChatGroupType.Etc)

        mutex.withLock {
            val gId: ChatGroupId =
                if (gIdMe == gIdSender && groupMap.groupExists(gIdGroup)) gIdGroup
                else if (groupMap.groupExists(gIdSender) && gIdGroup == gIdReceiver) gIdSender
                else if (groupMap.groupExists(gIdGroup)) gIdGroup
                else gIdBogus
            logd(
                tag,
                "\ngIdSender: $gIdSender " + groupMap.groupExists(gIdSender) + " " +
                        "\ngIdReceiver: $gIdReceiver " + groupMap.groupExists(gIdReceiver) + " " +
                        "\ngIdGroup: $gIdGroup " + groupMap.groupExists(gIdGroup) + " " +
                        "\ngIdBogus: $gIdBogus " + groupMap.groupExists(gIdBogus) + " " +
                        "\ngId ELECTED: $gId",
                logF
            )
            chatMessage.logD(tag, logF)

            var tempVar: DiscussionAbs? = discussionMap[gId]

            if (null == tempVar) {
                tempVar = ChatDiscussion(gId)
                logd(tag, "(1) ${discussionMap[gId]} was null", logF)
            } else {
                discussionMap.remove(gId)
            }

            tempVar.addChatMessage(chatMessage)
            discussionMap[gId] = tempVar
        }

        send(
            to = WTModOpMod.To.CommonData,
            modMsg = WTModOpMod.Msg(
                event = WTBusEvent.UpdateChatUI(chatMessage.groupId.type)
            )
        )
    }

    suspend fun createDiscussion(chatGroupId: ChatGroupId) : ChatDiscussion {
        var chatDiscussion = ChatDiscussion(chatGroupId)

        mutex.withLock {
            if (null != discussionMap[chatGroupId]) {
                chatDiscussion = discussionMap[chatGroupId] as ChatDiscussion
            } else {
                discussionMap[chatGroupId] = chatDiscussion
            }
        }
        return chatDiscussion
    }

    suspend fun createDiscussion(chatGroupId: ChatGroupId, nodeId: NodeIdInt) : ChatDiscussion {
        var chatDiscussion = ChatDiscussion(chatGroupId)

        mutex.withLock {
            groupMap.addNode(chatGroupId, nodeId)

            if (null != discussionMap[chatGroupId]) {
                chatDiscussion = discussionMap[chatGroupId] as ChatDiscussion
            } else {
                discussionMap[chatGroupId] = chatDiscussion
            }
        }
        return chatDiscussion
    }

    suspend fun removeDiscussion(chatGroupId: ChatGroupId) : DiscussionAbs? {
        return mutex.withLock {
            discussionMap.remove(chatGroupId)
        }
    }

    suspend fun replaceDiscussion(chatGroupId: ChatGroupId, chatDiscussion: ChatDiscussion) : DiscussionAbs? {
        return mutex.withLock {
            discussionMap[chatGroupId] = chatDiscussion
            discussionMap[chatGroupId]
        }
    }

    suspend fun sendMessage(chatMessage: ChatMessageAbs) {
        val tag = "sendMessage/${randomString(2U)}"
        val logF = (chatMessage.groupId.type == ChatGroupType.RemoteChat ||
                chatMessage.groupId.type == ChatGroupType.RemoteChatTesting)

        /*
        logd(tag,"group: ${chatMessage.groupId.groupId.toString()} is " +
                    (if (null == group) "" else "not") + " null" + " type: " + group?.groupId?.type,
            logF)
        group?.logD(tag, logF)
        logd(tag, "$tag 0 group?.groupId?.type == " + group?.groupId?.type, logF)
        */

        val group = mutex.withLock {
            groupMap[chatMessage.groupId]
        }

        group?.logD(tag, logF)
        chatMessage.logD(tag, logF)
        sendToComm(chatMessage)

        if (group?.groupId?.type != ChatGroupType.Local) {
            group?.logD(tag, logF)
            group?.forEach { receiverNode ->
                if (receiverNode.uid() != systemNode.uid()) {
                    logd(
                        tag,
                        "$tag: sendMessage: to group: ${chatMessage.groupId.groupId} to: " + receiverNode.uid(),
                        logF
                    )
                    receiverNode.logD(tag, logF)
                    chatMessage.logD(tag, logF)
                    sendToComm(chatMessage, receiver = Receiver(receiverNode, group.groupId))
                }
            }
        }
    }

    override suspend fun onBusMessage(
        busId: WTMessageBusId,
        msg: WTBusMessageApi
        ) {
        val event = msg.data ?: return
        when (busId) {
            WTMessageBusId.ToChat -> {
                when (event) {
                    is WTBusEvent.CommToChatPacket -> recvFromComm(event.packet)
                    else -> throw (NotImplementedError("$TAG: unexpected event ${event.type}"))
                }
            }
            else -> {
                logd(TAG, "$TAG: channelOnReceive: $busId not handled")
                throw (NotImplementedError("$TAG: channelOnReceive: $busId not handled"))
            }
        }
    }

    private fun sendToComm(chatMessage: ChatMessageAbs, receiver: Receiver? = null) {
        val tag = "sendToComm/${randomString(2U)}"
        val logF = chatMessage.groupId.type == ChatGroupType.RemoteChat || chatMessage.groupId.type == ChatGroupType.RemoteChatTesting

        val receiverId = receiver?.node?.id() ?: chatMessage.sender.node.id()
        val receiverUnique = receiver?.node?.unique() ?: chatMessage.sender.node.unique()

        val commPacket = CommPacket(
            /* commType = WTCommType.Data, */
            receiverId = receiverId,
            receiverUnique = receiverUnique,
            groupId = chatMessage.groupId.groupId,
            groupName = chatMessage.groupId.groupName!!,
            groupIdType = chatMessage.groupId.type,
            senderId = chatMessage.sender.node.id(),
            senderUnique = chatMessage.sender.node.unique(),
            payloadType = chatMessage.getPayloadLast()?.type.toString(),
            payloadTimeStampCreation = chatMessage.getPayloadLast()?.timeStampCreation!!,
            payloadValue = chatMessage.getPayloadLast()?.valueString.toString().toByteArray()
        )

        commPacket.logD(tag, logF)

        send(
            to = WTModOpMod.To.Comm,
            modMsg = WTModOpMod.Msg(
                event = if (null == receiver) {
                    WTBusEvent.ChatMessageLoopback(commPacket)
                } else {
                    WTBusEvent.ChatMessage(commPacket)
                }
            )
        )
    }

    private suspend fun processCommPacketIn(commPacket: CommPacket): ChatMessage {
        val tag = "processCommPacketIn/${randomString(2U)}"
        val logF = commPacket.groupIdType == ChatGroupType.RemoteChat || commPacket.groupIdType == ChatGroupType.RemoteChatTesting

        val gId : ChatGroupId =
            if (commPacket.receiverUId() == commPacket.groupId) { /* Check whether this is from an individual peer */
                ChatGroupId(commPacket.senderUId(), commPacket.senderId, type = commPacket.groupIdType)
            } else if (commPacket.receiverUId() == systemNode.uid()) {
                ChatGroupId(commPacket.groupId, commPacket.groupName, type = commPacket.groupIdType)
            } else {

                ChatGroupId(commPacket.groupId, commPacket.groupName, type = commPacket.groupIdType)
            }

        return mutex.withLock {
            if ((commPacket.groupIdType == ChatGroupType.RemoteChat || commPacket.groupIdType == ChatGroupType.RemoteChatTesting)) {
                groupMap.addNode(gId, NodeId.Builder().id(commPacket.senderId).unique(commPacket.senderUnique).build())
                groupMap.addNode(gId, systemNode)
                commPacket.logD(tag, logF)
                groupMap[gId]?.logD(tag, logF)
            }

            val chatItem = ChatMessageItem.Builder().
                value(commPacket.payloadValue.decodeToString()).
                type(commPacket.payloadType).
                timeStamp(commPacket.payloadTimeStampCreation).
                build()
            ChatMessage(
                receiver = Receiver(NodeId.Builder().id(commPacket.receiverId).unique(commPacket.receiverUnique).build(), gId),
                groupId = gId,
                sender = Sender(NodeId.Builder().id(commPacket.senderId).unique(commPacket.senderUnique).build()),
                chatMessageItemList = ChatMessageItemList(mutableListOf(chatItem))
            )
        }
    }

    private suspend fun recvFromComm(commPacket: CommPacket){
        val tag = "recvFromComm/${randomString(2U)}"
        val logF = (commPacket.groupIdType == ChatGroupType.RemoteChatTesting || commPacket.groupIdType == ChatGroupType.RemoteChat)

        commPacket.logD(tag, logF)

        addMessage(processCommPacketIn(commPacket))
    }
}
