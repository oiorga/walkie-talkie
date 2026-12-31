package walkie.talkie.api.chat

import walkie.util.api.GenericListAbs
import walkie.util.api.GenericMapAbs

abstract class DiscussionAbs (
    open val discussionId: ChatGroupIdApi,
    private val discussionMessageList: GenericListAbs<ChatMessageAbs>
) : GenericListAbs<ChatMessageAbs>(discussionMessageList) {
    abstract val creationTimestamp: Long
    abstract val timeStampLastUpdated: Long
    var read: Boolean = false
    abstract fun addChatMessage(chatMessage: ChatMessageAbs)
}

abstract class DiscussionMapAbs (
    private val discussionMessageMap: MutableMap<ChatGroupIdApi, DiscussionAbs>
) : GenericMapAbs<ChatGroupIdApi, DiscussionAbs>(discussionMessageMap)