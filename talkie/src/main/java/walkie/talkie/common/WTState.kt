package walkie.talkie.common

import walkie.talkie.api.wtsystem.NodeIdInt
import walkie.talkie.api.wtchat.ChatGroupIdInt

enum class InitializationStage {
    Core,
    Services,
    Debug,
}

sealed interface InitializationState {
    data object NotStarted : InitializationState
    data class Running(val stage: InitializationStage) : InitializationState
    data class Completed(val stage: InitializationStage) : InitializationState
    data object Ready : InitializationState
    data class Failed(
        val stage: InitializationStage,
        val error: Throwable,
    ) : InitializationState
}

/**
 * Root-owned application state introduced incrementally by the WTDataHub
 * refactor.
 */
class WTState {
    lateinit var systemNodeId: NodeIdInt
    lateinit var deviceName: String
    lateinit var currentDiscussionId: ChatGroupIdInt

    private var _initializationState: InitializationState = InitializationState.NotStarted
    private var completedThrough: InitializationStage? = null

    val initializationState: InitializationState
        get() = synchronized(this) { _initializationState }

    internal fun beginInitialization(stage: InitializationStage): Boolean = synchronized(this) {
        if (_initializationState is InitializationState.Running) {
            throw IllegalStateException("Initialization is already running")
        }

        val expectedStage = when (completedThrough) {
            null -> InitializationStage.Core
            InitializationStage.Core -> InitializationStage.Services
            InitializationStage.Services -> InitializationStage.Debug
            InitializationStage.Debug -> return@synchronized false
        }

        if (stage != expectedStage) {
            return@synchronized false
        }

        _initializationState = InitializationState.Running(stage)
        true
    }

    internal fun completeInitialization(stage: InitializationStage) = synchronized(this) {
        check(_initializationState == InitializationState.Running(stage)) {
            "Initialization stage is not running: $stage"
        }

        completedThrough = stage
        _initializationState = if (stage == InitializationStage.Debug) {
            InitializationState.Ready
        } else {
            InitializationState.Completed(stage)
        }
    }

    internal fun failInitialization(stage: InitializationStage, error: Throwable) = synchronized(this) {
        _initializationState = InitializationState.Failed(stage, error)
    }
}
