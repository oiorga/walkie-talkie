package walkie.talkie.common

import walkie.talkie.api.wtsystem.NodeIdInt

/**
 * Root-owned application state introduced incrementally by the WTDataHub
 * refactor.
 */
class WTState {
    lateinit var systemNodeId: NodeIdInt
    lateinit var deviceName: String
}
