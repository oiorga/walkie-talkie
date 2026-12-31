package walkie.talkie.api.chat

import android.util.Log
import kotlinx.serialization.Serializable
import walkie.util.api.GenericListApi
import walkie.util.api.GenericMapApi
import walkie.talkie.api.system.NodeIdApi
import walkie.util.api.LoggingApi

@Serializable
sealed interface CGType {
    val tag: String
}

@Serializable
sealed class ChatGroupType (override val tag: String) : CGType {
    @Serializable
    data object Local : ChatGroupType("Local")
    @Serializable
    data object LocalDebug : ChatGroupType("LocalDebug")
    @Serializable
    data object LocalChatTesting : ChatGroupType("LocalChatTesting")
    @Serializable
    data object RemoteChat : ChatGroupType("RemoteChat")
    @Serializable
    data object RemoteChatTesting : ChatGroupType("RemoteChatTesting")
    /*
    @Serializable
    data object WalkieTalkie : ChatGroupType("WalkieTalkie")
    */
    @Serializable
    data object Etc : ChatGroupType("Etc")
}

interface ChatGroupIdApi {
    val groupId: String
    var groupName: String?
    val type: ChatGroupType
    val debug: Boolean
        get() = (ChatGroupType.LocalDebug == type ||
                ChatGroupType.LocalChatTesting == type ||
                ChatGroupType.RemoteChatTesting == type)
}

abstract class ChatGroupMapApi (
    groupIdMap: MutableMap<ChatGroupIdApi, ChatGroupListApi>
) : GenericMapApi<ChatGroupIdApi, ChatGroupListApi>(groupIdMap)

abstract class ChatGroupListApi (
    open val groupId: ChatGroupIdApi,
    private val groupIdList: MutableList<NodeIdApi>
) : LoggingApi,
    GenericListApi<NodeIdApi>(groupIdList)