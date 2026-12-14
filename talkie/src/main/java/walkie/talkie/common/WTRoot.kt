package walkie.talkie.common

import walkie.talkie.api.WTRemoteCallApi
import walkie.talkie.api.wtModule.WTModuleOpModApi
import walkie.chat.ChatDiscussionMap
import walkie.chat.ChatGroupMap
import walkie.comm.WTComm
import walkie.talkie.globalmap.DiscussionMap
import walkie.talkie.runtime.WTMessageBus
import walkie.talkie.runtime.WTModuleOpMod
import walkie.talkie.runtime.WTRemoteCall
import walkie.util.CoroutineRuntime

/**
 * Composition root for the incremental WTDataHub refactor.
 *
 * The legacy hub remains the compatibility facade, while construction of the
 * shared runtime objects is owned here until later migration steps remove the
 * facade.
 */
class WTRoot {
    val wtState: WTState = WTState()
    val wtDebug: WTDebug = WTDebug()

    private val callMap: WTRemoteCallApi by lazy { WTRemoteCall() }
    private val busMux: WTMessageBus by lazy { WTMessageBus() }
    private val moduleOp: WTModuleOpModApi by lazy {
        WTModuleOpMod(
            messageBus = busMux,
            remoteCall = callMap
        )
    }

    val legacyHub: WTDataHub by lazy {
        WTDataHub.install(
            callMap = callMap,
            busMux = busMux,
            moduleOp = moduleOp,
            state = wtState,
            debug = wtDebug,
            commProvider = { requireCommunication() }
        )
    }

    private var wtRuntime: CoroutineRuntime? = null

    internal fun initializeRuntimeIfNeeded(): CoroutineRuntime = synchronized(this) {
        wtRuntime ?: CoroutineRuntime.Custom(
            CoroutineRuntime.RunJob.Supervisor,
            CoroutineRuntime.RunDispatcher.Main
        ).also { wtRuntime = it }
    }

    private var wtComm: WTComm? = null

    internal fun initializeCommunication(): WTComm = synchronized(this) {
        check(wtComm == null) { "WTComm has already been initialized" }
        val runtime = wtRuntime
            ?: error("Coroutine runtime must be initialized before WTComm")
        WTComm(
            nodeId = wtState.systemNodeId,
            scope = runtime.scope
        ).also { wtComm = it }
    }

    private fun requireCommunication(): WTComm =
        wtComm ?: error("WTComm has not been initialized")

    internal fun beginInitialization(stage: InitializationStage): Boolean =
        wtState.beginInitialization(stage)

    internal fun completeInitialization(stage: InitializationStage) {
        wtState.completeInitialization(stage)
    }

    internal fun failInitialization(stage: InitializationStage, error: Throwable) {
        wtState.failInitialization(stage, error)
    }

    private var wtChat: WTChat? = null

    internal fun requireChat(): WTChat =
        wtChat ?: error("WTChat has not been initialized")

    internal fun initializeChat(): WTChat = synchronized(this) {
        check(wtChat == null) { "WTChat has already been initialized" }
        val runtime = wtRuntime
            ?: error("Coroutine runtime must be initialized before WTChat")
        val groupMap = ChatGroupMap()
        val discussionMap = DiscussionMap(
            discussionMap = ChatDiscussionMap(),
            groupMap = groupMap,
            systemNode = wtState.systemNodeId,
            scope = runtime.scope
        )
        WTChat(
            state = wtState,
            groupMap = groupMap,
            discussionMap = discussionMap
        ).also { wtChat = it }
    }
}
