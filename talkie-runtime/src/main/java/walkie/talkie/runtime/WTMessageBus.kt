package walkie.talkie.runtime

import walkie.talkie.api.WTBusEvent
import walkie.talkie.api.WTBusMessageApi
import walkie.talkie.api.WTBusMessageType
import walkie.talkie.api.WTMessageBusApi
import walkie.talkie.api.WTMessageBusId
import walkie.util.MessageBus

class WTMessageBus :
    MessageBus<WTMessageBusId, WTBusMessageApi, WTBusMessageType, WTBusEvent>(),
    WTMessageBusApi

//Map<WTMessageBusId, MutableSharedFlow<WTBusMessageApi>>