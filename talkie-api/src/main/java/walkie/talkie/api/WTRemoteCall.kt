package walkie.talkie.api;

import walkie.util.api.RemoteCallApi
import walkie.util.api.RemoteCallId

interface WTRemoteCallApi: RemoteCallApi<WTRemoteCallId>

enum class WTRemoteCallId: RemoteCallId {
    RCDummy0, RCDummy1, RCDummy2, RCDummy3, RCDummy4, RCDummy5, RCDummy6, RCDummy7, RCDummy8, RCDummy9,
    RCNA,
    RcCheckWifiDirectPermissions,
    RcRequestWifiDirectPermissions,
    RCChatMessageToComm,
    RCChatMessageFromComm,
    RCSendChatMessage,
    RcUpdateUi
}
