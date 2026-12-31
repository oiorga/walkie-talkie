package walkie.chat

import android.util.Log
import walkie.talkie.api.chat.ChatGroupIdApi
import walkie.talkie.api.chat.ChatGroupListAbs
import walkie.talkie.api.chat.ChatGroupMapAbs
import walkie.talkie.api.chat.ChatGroupType
import walkie.talkie.api.chat.ReceiverApi
import walkie.talkie.api.chat.SenderApi
import walkie.talkie.api.system.NodeIdApi
import walkie.util.logd
import walkie.util.logging

class ChatGroupMap(
    private val groupMap: MutableMap<ChatGroupIdApi, ChatGroupListAbs> = mutableMapOf()
) : ChatGroupMapAbs(groupMap) {
    private val tag = "ChatGroupMap"

    init {
        if (groupMap.isEmpty()) {
            Log.d(tag, "ChatMessageItemList called empty on init")
        }
    }

    private fun createGroup (chatGroupId: ChatGroupIdApi) : ChatGroupListAbs {
        return groupMap.getOrPut(chatGroupId) {
            ChatGroupList(chatGroupId)
        }
    }

    fun addNode (chatGroupId: ChatGroupId, nodeId: NodeIdApi) {
        val chatGroupL = createGroup(chatGroupId)

        if (nodeId !in chatGroupL) {
            chatGroupL.add(nodeId)
        }
    }

    fun removeGroup (chatGroupId: ChatGroupIdApi) : ChatGroupListAbs? {
        val ret = groupMap.remove(chatGroupId)
        return ret
    }

    fun groupExists(chatGroupId: ChatGroupIdApi) : Boolean {
        return groupMap.containsKey(chatGroupId)
    }
}

class ChatGroupList(
    override val groupId: ChatGroupIdApi,
    private var groupIdList: MutableList<NodeIdApi> = mutableListOf()
) : ChatGroupListAbs(groupId, groupIdList) {
    private val tag = "ChatMessageItemList"

    init {
        logging(true)
        if (groupIdList.isEmpty()) {
            logd(tag, "ChatMessageItemList called empty on init")
        }
    }
}

data class ChatGroupId(
    override val groupId: String,
    override var groupName: String? = null,
    override val type: ChatGroupType
) : ChatGroupIdApi {
    private val tag = "ChatGroupId"

    init {
        Log.d(tag, "$tag: $groupId")
        if (debug && (null == groupName)) groupName = groupId
        require(groupName != null) {
            "ChatGroupId.groupName for $groupId must not be null"
        }
    }
}

data class Sender (
    override val node: NodeIdApi
) : SenderApi

data class Receiver (
    override val node: NodeIdApi,
    override val discussionId: ChatGroupIdApi
) : ReceiverApi {

}

