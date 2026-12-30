package walkie.chat

import android.util.Log
import walkie.talkie.api.wtchat.ChatGroupIdInt
import walkie.talkie.api.wtchat.ChatGroupListAbs
import walkie.talkie.api.wtchat.ChatGroupMapAbs
import walkie.talkie.api.wtchat.ChatGroupType
import walkie.talkie.api.wtchat.ReceiverInt
import walkie.talkie.api.wtchat.SenderInt
import walkie.talkie.api.wtsystem.NodeIdInt
import walkie.util.logd
import walkie.util.logging

class ChatGroupMap(
    private val groupMap: MutableMap<ChatGroupIdInt, ChatGroupListAbs> = mutableMapOf()
) : ChatGroupMapAbs(groupMap) {
    private val tag = "ChatGroupMap"

    init {
        if (groupMap.isEmpty()) {
            Log.d(tag, "ChatMessageItemList called empty on init")
        }
    }

    private fun createGroup (chatGroupId: ChatGroupIdInt) : ChatGroupListAbs {
        return groupMap.getOrPut(chatGroupId) {
            ChatGroupList(chatGroupId)
        }
    }

    fun addNode (chatGroupId: ChatGroupId, nodeId: NodeIdInt) {
        val chatGroupL = createGroup(chatGroupId)

        if (nodeId !in chatGroupL) {
            chatGroupL.add(nodeId)
        }
    }

    fun removeGroup (chatGroupId: ChatGroupIdInt) : ChatGroupListAbs? {
        val ret = groupMap.remove(chatGroupId)
        return ret
    }

    fun groupExists(chatGroupId: ChatGroupIdInt) : Boolean {
        return groupMap.containsKey(chatGroupId)
    }
}

class ChatGroupList(
    override val groupId: ChatGroupIdInt,
    private var groupIdList: MutableList<NodeIdInt> = mutableListOf()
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
) : ChatGroupIdInt {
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
    override val node: NodeIdInt
) : SenderInt

data class Receiver (
    override val node: NodeIdInt,
    override val discussionId: ChatGroupIdInt
) : ReceiverInt {

}

