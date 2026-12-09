package walkie.chat

import walkie.util.api.GenericListAbs
import walkie.talkie.api.wtchat.ChatGroupIdInt
import walkie.talkie.api.wtchat.ChatMessageAbs
import walkie.talkie.api.wtchat.DiscussionAbs
import walkie.talkie.api.wtchat.DiscussionMapAbs
import walkie.talkie.api.wtchat.ReceiverInt
import walkie.talkie.api.wtchat.SenderInt
import walkie.util.Logging
import walkie.util.api.LoggingApi
import walkie.util.logd
import walkie.util.randomString

class ChatDiscussion(
    override val discussionId: ChatGroupIdInt,
    private val discussionMessageList: DiscussionItemList = DiscussionItemList(),
) : DiscussionAbs(discussionId, discussionMessageList),
    LoggingApi by Logging {

    companion object {
        const val TAG = "ChatDiscussion"
        val TAGKClass = ChatDiscussion::class
    }

    private val _timeStampCreation = System.currentTimeMillis()
    private var _timeStampLastUpdated = _timeStampCreation
    override val timeStampCreation: Long
        get() = _timeStampCreation
    override val timeStampLastUpdated: Long
        get() = _timeStampLastUpdated

    init {
        logd(TAG, "init: ${discussionId.groupId}")
    }

    private fun appendOrCreateGroup(chatMessage: ChatMessageAbs) {
        val lastMessage = discussionMessageList.lastOrNull()

        if (lastMessage != null &&
            lastMessage.sender.node.uid() == chatMessage.sender.node.uid()
        ) {
            lastMessage.add(chatMessage.last())
        } else {
            discussionMessageList.add(chatMessage)
        }
    }

    private fun addDummyMessage(chatMessage: ChatMessageAbs) {
        discussionMessageList.add(
            ChatMessage(
                chatMessage.receiver,
                chatMessage.sender,
                chatMessage.groupId
            )
        )
    }

    private fun removeDummyMessage() {
        if (discussionMessageList.isNotEmpty()) {
            discussionMessageList.removeLast()
        }
    }

    override fun addChatMessage(chatMessage: ChatMessageAbs) {
        val tag = "addChatMessage/${discussionId.groupId}"

        logd(tag, "Entry")

        removeDummyMessage()

        appendOrCreateGroup(chatMessage)

        addDummyMessage(chatMessage)

        _timeStampLastUpdated =
            System.currentTimeMillis()

        read = false
    }
}

class DiscussionItemList(
    itemList: MutableList<ChatMessageAbs> = mutableListOf()
) : GenericListAbs<ChatMessageAbs>(itemList),
    LoggingApi by Logging {

    companion object {
        const val TAG = "DiscussionItemList"
        val TAGKClass = DiscussionItemList::class
    }

    init {
        if (itemList.isEmpty()) {
            logd(TAG, "ChatMessageItemList called empty on init")
        }
    }
}

class ChatDiscussionMap(
    discussionMessageMap: MutableMap<ChatGroupIdInt, DiscussionAbs> = mutableMapOf<ChatGroupIdInt, DiscussionAbs>()
) : DiscussionMapAbs(discussionMessageMap),
    LoggingApi by Logging {
    companion object {
        const val TAG = "ChatDiscussionMap"
        val TAGKClass = ChatDiscussionMap::class
    }

    init {
        logd(TAG, "Init")
    }
}
