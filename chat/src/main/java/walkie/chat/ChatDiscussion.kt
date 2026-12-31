package walkie.chat

import walkie.util.api.GenericListApi
import walkie.talkie.api.chat.ChatGroupIdApi
import walkie.talkie.api.chat.ChatMessageApi
import walkie.talkie.api.chat.DiscussionApi
import walkie.talkie.api.chat.DiscussionMapApi
import walkie.talkie.api.chat.ReceiverApi
import walkie.talkie.api.chat.SenderApi
import walkie.util.Logging
import walkie.util.api.LoggingApi
import walkie.util.logd
import walkie.util.randomString

class ChatDiscussion(
    override val discussionId: ChatGroupIdApi,
    private val discussionMessageList: DiscussionItemList = DiscussionItemList(),
) : DiscussionApi(discussionId, discussionMessageList),
    LoggingApi by Logging {

    companion object {
        const val TAG = "ChatDiscussion"
        val tagKClass = ChatDiscussion::class
    }

    private val _creationTimestamp = System.currentTimeMillis()
    private var _timeStampLastUpdated = _creationTimestamp
    override val creationTimestamp: Long
        get() = _creationTimestamp
    override val timeStampLastUpdated: Long
        get() = _timeStampLastUpdated

    init {
        logd(TAG, "init: ${discussionId.groupId}")
    }

    private fun appendOrCreateGroup(chatMessage: ChatMessageApi) {
        val lastMessage = discussionMessageList.lastOrNull()

        if (lastMessage != null &&
            lastMessage.sender.node.uid() == chatMessage.sender.node.uid()
        ) {
            lastMessage.add(chatMessage.last())
        } else {
            discussionMessageList.add(chatMessage)
        }
    }

    private fun addDummyMessage(chatMessage: ChatMessageApi) {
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

    override fun addChatMessage(chatMessage: ChatMessageApi) {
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
    itemList: MutableList<ChatMessageApi> = mutableListOf()
) : GenericListApi<ChatMessageApi>(itemList),
    LoggingApi by Logging {

    companion object {
        const val TAG = "DiscussionItemList"
        val tagKClass = DiscussionItemList::class
    }

    init {
        if (itemList.isEmpty()) {
            logd(TAG, "ChatMessageItemList called empty on init")
        }
    }
}

class ChatDiscussionMap(
    discussionMessageMap: MutableMap<ChatGroupIdApi, DiscussionApi> = mutableMapOf<ChatGroupIdApi, DiscussionApi>()
) : DiscussionMapApi(discussionMessageMap),
    LoggingApi by Logging {
    companion object {
        const val TAG = "ChatDiscussionMap"
        val tagKClass = ChatDiscussionMap::class
    }

    init {
        logd(TAG, "Init")
    }
}
