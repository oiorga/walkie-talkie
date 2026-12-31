package walkie.chat

import android.util.Log
import walkie.util.api.GenericListAbs
import walkie.talkie.api.chat.ChatGroupIdApi
import walkie.talkie.api.chat.ChatMessageAbs
import walkie.talkie.api.chat.ChatMessageItemApi
import walkie.talkie.api.chat.ReceiverApi
import walkie.talkie.api.chat.SenderApi
import walkie.talkie.api.comm.CommPacket
import walkie.talkie.api.comm.CommPacketApi
import walkie.util.Logging
import walkie.util.api.LoggingApi
import walkie.util.logd
import walkie.util.logging
import walkie.util.randomString
import walkie.util.timeNow

class ChatMessage(
    override val receiver: ReceiverApi,
    override val sender: SenderApi,
    override val groupId: ChatGroupIdApi,
    val chatMessageItemList: GenericListAbs<ChatMessageItemApi> = ChatMessageItemList()
    ) : ChatMessageAbs(receiver, sender, groupId, chatMessageItemList) {
    override val creationTimestamp: Long

    companion object {
        const val TAG = "ChatMessage"
        val tagKClass = ChatMessage::class
    }

    init {
        if (chatMessageItemList.isEmpty()) {
            logd(TAG, "ChatMessage called empty on init")
        }
        creationTimestamp = timeNow()
    }

    override fun toCommPacket(): CommPacketApi {
        val payload = requireNotNull(getPayloadLast()) {
            "$TAG. Cannot create CommPacket: ChatMessage has no payload"
        }

        val payloadValue = requireNotNull(payload.byteArrayValue) {
            "$TAG. Cannot create CommPacket: payload has no byte array"
        }

        val commPacket = CommPacket(
            receiverId = receiver.node.id(),
            receiverUnique = receiver.node.unique(),
            groupId = groupId.groupId,
            groupName = groupId.groupName!!,
            groupIdType = groupId.type,
            senderId = sender.node.id(),
            senderUnique = sender.node.unique(),
            payloadType = payload.type.toString(),
            payloadTimeStampCreation = payload.creationTimestamp,
            payloadValue = payloadValue
        )
        return commPacket
    }
}

class ChatMessageItem(
    private var _byteArrayValue : ByteArray? = null,
    private var _type: String? = null,
    private var _creationTimestamp: Long = 0,
    private var _timeStampReceived: Long = 0
) : ChatMessageItemApi {

    init {
        _timeStampReceived = creationTimestamp()
    }

    private fun creationTimestamp(timestamp: Long = 0L): Long {
        var temp: Long = (if (0L == timestamp) _creationTimestamp else timestamp)
        if (0L == temp) {
            temp = timeNow()
            _creationTimestamp = temp
        }
        return temp
    }

    class Builder(
        var value: Any? = null,
        var type: String? = null,
        var creationTimestamp: Long = 0
    ) {
        fun value(value: Any) = apply {
            this.type = (value::class.simpleName!!)
            this.value = value
        }
        fun type(type: String) = apply {
            if (null == this.type) this.type = type
        }
        fun timestamp(timestamp: Long = 0) = apply {
            this.creationTimestamp = (if (0L == timestamp) timeNow() else timestamp)
        }
        fun build() = ChatMessageItem(
            _byteArrayValue = value.toString().encodeToByteArray(),
            _type = this.type,
            _creationTimestamp = this.creationTimestamp)
    }

    override var timeStampReceived: Long
        get() = _timeStampReceived
        set(value) { _timeStampReceived = value }

    override val creationTimestamp: Long
        get() = _creationTimestamp

    override val type: String?
        get() = _type

    override val valueString: String? =
        if (null == type) {
            null
        } else {
            when (type) {
                "String" -> _byteArrayValue?.decodeToString()
                else -> {
                    null
                }
            }
        }

    override val byteArrayValue: ByteArray?
        get() = _byteArrayValue?.copyOf()

    /*
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as ChatMessageItem

        if (_byteArrayValue != null) {
            if (other._byteArrayValue == null) return false
            if (!_byteArrayValue.contentEquals(other._byteArrayValue)) return false
        } else if (other._byteArrayValue != null) return false
        if (type != other.type) return false
        if (_creationTimestamp != other._creationTimestamp) return false
        /* if (valueString != other.valueString) return false */

        return true
    }

    override fun hashCode(): Int {
        var result = _byteArrayValue?.contentHashCode() ?: 0
        result = 31 * result + type.hashCode()
        result = 31 * result + _creationTimestamp.hashCode()
        /* result = 31 * result + (valueString?.hashCode() ?: 0) */
        return result
    }
    */
}

class ChatMessageItemList(
    private val itList: MutableList<ChatMessageItemApi> = mutableListOf()
) : GenericListAbs<ChatMessageItemApi>(itList),
    LoggingApi by Logging {

    companion object {
        const val TAG = "ChatMessageItemList"
        val tagKClass = ChatMessageItemList::class
    }

    init {
       logging()
    }

    override fun add(element: ChatMessageItemApi): Boolean {
        val tag = "add/${randomString(2U)}"

        element.timeStampReceived = timeNow()

        logd(tag, "Adding chatMessage with timeStampReceived: ${element.timeStampReceived}")

        return super.add(element)
    }

    init {
        if (itList.isEmpty()) {
            logd(TAG, "ChatMessageItemList called empty on init")
        } else {
            val now = timeNow()
            itList.forEach {item ->
                item.timeStampReceived = now
            }
        }
    }
}
