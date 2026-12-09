package walkie.talkie.api

import android.content.Intent
import java.net.InetAddress
import walkie.util.MessageBus
import walkie.util.api.BusMessageApi
import walkie.util.api.MessageBusId
import walkie.util.api.BusMessageType
import walkie.util.api.MessageBusApi
import walkie.talkie.api.wtchat.ChatGroupType
import walkie.talkie.api.wtcomm.CommPacket

interface WTMessageBusApi: MessageBusApi<WTMessageBusId, WTBusMessageApi, WTBusMessageType, WTBusEvent>
class WTMessageBus: MessageBus<WTMessageBusId, WTBusMessageApi, WTBusMessageType, WTBusEvent>(), WTMessageBusApi
class WTBusMessage(
    override val data: WTBusEvent
): WTBusMessageApi {
    override val type: WTBusMessageType
        get() = data.type
}
interface WTBusMessageApi: BusMessageApi<WTBusMessageType, WTBusEvent>

sealed interface WTBusEvent {
    val type: WTBusMessageType

    data class ControlMesh(val json: String): WTBusEvent {
        override val type = WTBusMessageType.ControlMesh
    }

    data class ChatMessage(val packet: CommPacket): WTBusEvent {
        override val type = WTBusMessageType.ChatMessage
    }

    data class ChatMessageLoopback(val packet: CommPacket): WTBusEvent {
        override val type = WTBusMessageType.ChatMessageLoopback
    }

    data class WifiMessage(val packet: CommPacket): WTBusEvent {
        override val type = WTBusMessageType.WifiMessage
    }

    data class WifiDebugInfoMessage(val message: String): WTBusEvent {
        override val type = WTBusMessageType.WifiDebugInfoMessage
    }

    data object WifiRestartChannel: WTBusEvent {
        override val type = WTBusMessageType.WifiRestartChannel
    }

    data class MeshDebugInfoMessage(val message: String): WTBusEvent {
        override val type = WTBusMessageType.MeshDebugInfoMessage
    }

    data class WifiBroadcastReceiver(val intent: Intent): WTBusEvent {
        override val type = WTBusMessageType.WifiBroadcastReceiver
    }

    data class LocalIp(val address: InetAddress?): WTBusEvent {
        override val type = WTBusMessageType.LocalIp
    }

    data class LocalServerPort(val port: Int): WTBusEvent {
        override val type = WTBusMessageType.LocalServerPort
    }

    data class GroupInfo(
        val ownerName: String?,
        val address: InetAddress?,
        val serverPort: Int?
    ): WTBusEvent {
        override val type = WTBusMessageType.GroupInfo
    }

    data class UpdateChatUI(val groupType: ChatGroupType): WTBusEvent {
        override val type = WTBusMessageType.UpdateChatUI
    }

    data object UpdatePeersUI: WTBusEvent {
        override val type = WTBusMessageType.UpdatePeersUI
    }

    data class CommToChatPacket(val packet: CommPacket): WTBusEvent {
        override val type = WTBusMessageType.CommToChatPacket
    }
}

enum class WTBusMessageType: BusMessageType {
    PipeMessageNA,
    ControlMesh,
    ChatMessage,
    ChatMessageLoopback,
    WifiMessage,
    WifiDebugInfoMessage,
    WifiRestartChannel,
    MeshDebugInfoMessage,
    WifiBroadcastReceiver,
    LocalIp,
    LocalServerPort,
    GroupInfo,
    GroupServerPort,
    UpdateChatUI,
    UpdatePeersUI,
    CommToChatPacket
}

enum class WTMessageBusId : MessageBusId {
    PipeNA,
    ToComm,
    ToWifi,
    ToChat,
    ToPRMComm,
    ToIpComm,
    ToActivity,
    TOCommonData
}
