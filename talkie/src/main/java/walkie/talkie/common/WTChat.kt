package walkie.talkie.common

import walkie.chat.ChatDiscussion
import walkie.chat.ChatGroupId
import walkie.chat.ChatGroupMap
import walkie.talkie.api.wtchat.ChatMessageAbs
import walkie.talkie.api.wtchat.DiscussionAbs
import walkie.talkie.api.wtsystem.NodeIdInt
import walkie.talkie.globalmap.DiscussionMap

/**
 * Owns the existing chat maps and operations while WTDataHub remains a
 * compatibility facade.
 */
class WTChat(
    private val state: WTState,
    val groupMap: ChatGroupMap,
    val discussionMap: DiscussionMap,
) {
    suspend fun sendMessage(chatMessage: ChatMessageAbs) {
        discussionMap.sendMessage(chatMessage)
    }

    suspend fun createDiscussion(chatGroupId: ChatGroupId): ChatDiscussion {
        return discussionMap.createDiscussion(chatGroupId)
    }

    suspend fun createDiscussion(
        chatGroupId: ChatGroupId,
        nodeId: NodeIdInt,
    ): ChatDiscussion {
        return discussionMap.createDiscussion(chatGroupId, nodeId)
    }

    suspend fun removeDiscussion(chatGroupId: ChatGroupId): DiscussionAbs? {
        val removed = discussionMap.removeDiscussion(chatGroupId)
        if (removed != null && state.currentDiscussionId == chatGroupId) {
            state.currentDiscussionId = null
        }
        return removed
    }
}
