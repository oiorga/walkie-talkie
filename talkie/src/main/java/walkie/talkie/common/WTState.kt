package walkie.talkie.common

import walkie.talkie.api.wtsystem.NodeIdInt
import walkie.talkie.api.wtchat.ChatGroupIdInt

/**
 * Root-owned application state introduced incrementally by the WTDataHub
 * refactor.
 */
class WTState {
    lateinit var systemNodeId: NodeIdInt
    lateinit var deviceName: String
    lateinit var currentDiscussionId: ChatGroupIdInt
    val initStage = arrayOf(false, false, false, false)
}
