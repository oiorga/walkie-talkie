package walkie.talkie.api.chat

import android.util.Log
import walkie.util.api.GenericListAbs
import walkie.talkie.api.comm.CommPacketApi
import walkie.talkie.api.system.NodeIdApi
import walkie.util.api.LoggingApi

abstract class ChatMessageAbs (
    open val receiver: ReceiverApi,
    open val sender: SenderApi,
    open val groupId: ChatGroupIdApi,
    private val chatMessageItemList: GenericListAbs<ChatMessageItemApi>,
) : GenericListAbs<ChatMessageItemApi>(chatMessageItemList),
    LoggingApi {
    abstract val creationTimestamp: Long
    abstract fun toCommPacket(): CommPacketApi

    override fun logD(tag: String, logF: Boolean) {
        if (logF) Log.d(tag, tag +
                "\n receiver: " + this.receiver.toString() +
                "\n sender: " + this.sender.toString() +
                "\n groupId: " + this.groupId.toString() + " type: " + this.groupId.type +
                "\n chatMessage: " +
                "\n  value: ${this.chatMessageItemList.last().valueString}" +
                "\n  type: ${this.chatMessageItemList.last().type}" +
                "\n  timeStamp: ${this.chatMessageItemList.last().creationTimestamp}")
    }

    open fun getPayload(): GenericListAbs<ChatMessageItemApi> {
        return chatMessageItemList
    }

    open fun getPayloadLast(): ChatMessageItemApi? {
        return (chatMessageItemList.last())
    }
}

interface SenderApi {
    val node: NodeIdApi
}

interface ReceiverApi {
    val node: NodeIdApi
    val discussionId: ChatGroupIdApi?
}

interface ChatMessageItemApi {
    val valueString: String?
    val byteArrayValue: ByteArray?
    val type: String?
    val creationTimestamp: Long
    var timeStampReceived: Long
}