package walkie.talkie.runtime

import walkie.talkie.api.WTBusEvent
import walkie.talkie.api.WTBusMessage
import walkie.talkie.api.WTBusMessageApi
import walkie.talkie.api.WTBusMessageType
import walkie.talkie.api.WTMessageBusApi
import walkie.talkie.api.WTMessageBusId
import walkie.talkie.api.WTRemoteCallApi
import walkie.talkie.api.WTRemoteCallId
import walkie.talkie.api.module.WTModuleOpModApi
import walkie.util.BaseModuleOpMod

class WTModuleOpMod(
    override val messageBus: WTMessageBusApi?,
    override val remoteCall: WTRemoteCallApi?,
    override val busMessageFactory: (WTBusMessageType, WTBusEvent?) -> WTBusMessageApi = { _, event ->
        WTBusMessage(event ?: error("A bus message requires an event"))
    }
) : BaseModuleOpMod<
        WTRemoteCallId,
        WTMessageBusId,
        WTRemoteCallId,
        WTBusMessageType,
        WTBusEvent,
        WTBusMessageApi,
        WTMessageBusApi,
        WTRemoteCallApi>(messageBus, remoteCall, busMessageFactory = busMessageFactory),
    WTModuleOpModApi
