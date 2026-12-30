package walkie.util.api

import kotlinx.coroutines.CoroutineScope

/* Module Operation Model */
interface ModOpMod<Prop: Cmd, Dest, Cmd, Message, MessageType, DataType> {
    companion object {
        val None: Result.None
            get() = Result.None
        val Null: Result.Null
            get() = Result.Null
        val Success = Result.Success
        val Fail = Result.Fail
    }
    interface Destination<Dest> : ModOpMod<Nothing, Dest, Nothing, Nothing, Nothing, Nothing> {
        val id: Dest

        companion object {
            fun <Dest>id(id: Dest): Destination<Dest> = object: Destination<Dest> {
                override val id = id
            }
        }
    }

    interface Property<Prop: Cmd, Cmd, DataType>: ModOpMod<Prop, Nothing, Cmd, Nothing, Nothing, DataType> {
        val id: Prop
        val value: DataType?
            get() = null

        companion object {
            fun <Prop: Cmd, Cmd, DataType>build(id: Prop, value: DataType): Property<Prop, Cmd, DataType> {
                return object: Property<Prop, Cmd, DataType> {
                    override val id = id
                    override val value = value
                }
            }
        }
    }
    interface Command<Cmd>: ModOpMod<Nothing, Nothing, Cmd, Nothing, Nothing, Nothing> {
        val id: Cmd

        companion object {
            fun <Cmd>id(id: Cmd): Command<Cmd> = object: Command<Cmd> {
                override val id = id
            }
        }
    }
    interface Message<Message, MessageType, DataType>: ModOpMod<Nothing, Nothing, Nothing, Message, MessageType, DataType> {
        val type: MessageType
        val value: DataType?

        companion object {
            fun <Msg, MessageType, DataType>build(
                type: MessageType,
                value: DataType?,
                build: (MessageType, DataType?) -> Msg): Message<Msg, MessageType, DataType> {
                return object: Message<Msg, MessageType, DataType> {
                    override val type = type
                    override val value = value
                }
            }
        }
    }

    sealed interface Data<DataType>: ModOpMod<Nothing, Nothing, Nothing, Nothing, Nothing, DataType> {
        val value: DataType

        data class In<DataType>(override val value: DataType) : Data<DataType>
    }

    sealed interface Result<DataType>: ModOpMod <Nothing, Nothing, Nothing, Nothing, Nothing, DataType>{
        data object None: Result<Nothing>
        data object Null: Result<Nothing>
        data object Success: Result<Nothing>
        data object Fail: Result<Nothing>
        data class Value<DataType>(val value: DataType): Result<DataType>
    }

    interface OnEvent<Dest, Message, MessageType, DataType>: ModOpMod<Nothing, Dest, Nothing, Message, MessageType, DataType> {
        val scope: CoroutineScope
        val onEventCall: (suspend (Dest, ModOpMod.Message<Message, MessageType, DataType>) -> Unit)
    }
}

interface ModuleOpModApi<Prop: Cmd, Dest: MessageBusId, Cmd: RemoteCallId, MessageType: BusMessageType, DataType,
        Msg: BusMessageApi<MessageType, DataType>,
        MsgBusApi: MessageBusApi<Dest, Msg, MessageType, DataType>,
        CallApi: RemoteCallApi<Cmd>> {
        val messageBus: MsgBusApi?
        val remoteCall: CallApi?
        val busMessageFactory: ((MessageType, DataType?) -> Msg)
        fun set(prop: ModOpMod.Property<Prop, Cmd, DataType>, value: ModOpMod.Data.In<DataType>): ModOpMod.Result<Nothing>
        fun get(prop: ModOpMod.Property<Prop, Cmd, DataType>): ModOpMod.Result<*>
        fun subscribe(to: ModOpMod.Destination<Dest>, onEvent: ModOpMod.OnEvent<Dest, Msg, MessageType, DataType>): ModOpMod.Result<Nothing>
        fun send(to: ModOpMod.Destination<Dest>, modMsg: ModOpMod.Message<Msg, MessageType, DataType>): ModOpMod.Result<Nothing>
        fun execute(cmd: ModOpMod.Command<Cmd>): ModOpMod.Result<Nothing>
}