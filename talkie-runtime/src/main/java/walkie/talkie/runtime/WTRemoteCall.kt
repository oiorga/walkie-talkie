package walkie.talkie.runtime

import walkie.talkie.api.WTRemoteCallApi
import walkie.talkie.api.WTRemoteCallId
import walkie.util.RemoteCall

class WTRemoteCall : WTRemoteCallApi, RemoteCall<WTRemoteCallId>()
