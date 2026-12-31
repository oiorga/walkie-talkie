package walkie.talkie.api.chat

import walkie.util.api.GenericListApi
import walkie.util.api.GenericMapApi

abstract class DiscussionApi (
    open val discussionId: ChatGroupIdApi,
    private val discussionMessageList: GenericListApi<ChatMessageApi>
) : GenericListApi<ChatMessageApi>(discussionMessageList) {
    abstract val creationTimestamp: Long
    abstract val timeStampLastUpdated: Long
    var read: Boolean = false
    abstract fun addChatMessage(chatMessage: ChatMessageApi)
}

abstract class DiscussionMapApi (
    private val discussionMessageMap: MutableMap<ChatGroupIdApi, DiscussionApi>
) : GenericMapApi<ChatGroupIdApi, DiscussionApi>(discussionMessageMap)