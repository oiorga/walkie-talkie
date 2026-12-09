package walkie.chat

import android.util.Log
import walkie.util.api.GenericListAbs
import walkie.talkie.api.wtchat.ChatGroupIdInt
import walkie.talkie.api.wtchat.ChatMessageAbs
import walkie.talkie.api.wtchat.ChatMessageItemInt
import walkie.talkie.api.wtchat.ReceiverInt
import walkie.talkie.api.wtchat.SenderInt
import walkie.talkie.api.wtcomm.CommPacket
import walkie.talkie.api.wtcomm.CommPacketInt
import walkie.util.Logging
import walkie.util.api.LoggingApi
import walkie.util.logd
import walkie.util.logging
import walkie.util.randomString
import walkie.util.timeNow

class ChatMessage(
    override val receiver: ReceiverInt,
    override val sender: SenderInt,
    override val groupId: ChatGroupIdInt,
    val chatMessageItemList: GenericListAbs<ChatMessageItemInt> = ChatMessageItemList()
    ) : ChatMessageAbs(receiver, sender, groupId, chatMessageItemList) {
    override val timeStampCreation: Long

    companion object {
        const val TAG = "ChatMessage"
        val TAGKClass = ChatMessage::class
    }

    init {
        if (chatMessageItemList.isEmpty()) {
            logd(TAG, "ChatMessage called empty on init")
        }
        timeStampCreation = timeNow()
    }

    override fun toCommPacket(): CommPacketInt {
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
            payloadTimeStampCreation = payload.timeStampCreation,
            payloadValue = payloadValue
        )
        return commPacket
    }
}

class ChatMessageItem(
    private var _byteArrayValue : ByteArray? = null,
    private var _type: String? = null,
    private var _timeStampCreation: Long = 0,
    private var _timeStampReceived: Long = 0
) : ChatMessageItemInt {

    init {
        _timeStampReceived = timeStampCreation()
    }

    private fun timeStampCreation(timeStamp: Long = 0L): Long {
        var temp: Long = (if (0L == timeStamp) _timeStampCreation else timeStamp)
        if (0L == temp) {
            temp = timeNow()
            _timeStampCreation = temp
        }
        return temp
    }

    class Builder(
        var value: Any? = null,
        var type: String? = null,
        var timeStampCreation: Long = 0
    ) {
        fun value(value: Any) = apply {
            this.type = (value::class.simpleName!!)
            this.value = value
        }
        fun type(type: String) = apply {
            if (null == this.type) this.type = type
        }
        fun timeStamp(timeStamp: Long = 0) = apply {
            this.timeStampCreation = (if (0L == timeStamp) timeNow() else timeStamp)
        }
        fun build() = ChatMessageItem(
            _byteArrayValue = value.toString().encodeToByteArray(),
            _type = this.type,
            _timeStampCreation = this.timeStampCreation)
    }

    override var timeStampReceived: Long
        get() = _timeStampReceived
        set(value) { _timeStampReceived = value }

    override val timeStampCreation: Long
        get() = _timeStampCreation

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
        if (_timeStampCreation != other._timeStampCreation) return false
        /* if (valueString != other.valueString) return false */

        return true
    }

    override fun hashCode(): Int {
        var result = _byteArrayValue?.contentHashCode() ?: 0
        result = 31 * result + type.hashCode()
        result = 31 * result + _timeStampCreation.hashCode()
        /* result = 31 * result + (valueString?.hashCode() ?: 0) */
        return result
    }
    */
}

class ChatMessageItemList(
    private val itList: MutableList<ChatMessageItemInt> = mutableListOf()
) : GenericListAbs<ChatMessageItemInt>(itList),
    LoggingApi by Logging {

    companion object {
        const val TAG = "ChatMessageItemList"
        val TAGKClass = ChatMessageItemList::class
    }

    init {
       logging()
    }

    override fun add(element: ChatMessageItemInt): Boolean {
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
