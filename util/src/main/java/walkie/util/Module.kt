package walkie.util

import walkie.util.api.BusMessageType
import walkie.util.api.BusMessageApi
import walkie.util.api.MessageBusApi
import walkie.util.api.MessageBusId
import walkie.util.api.ModOpMod
import walkie.util.api.ModuleOpModApi
import walkie.util.api.RemoteCallApi
import walkie.util.api.RemoteCallId

abstract class BaseModuleOpMod<
        Prop: Cmd,
        Dest: MessageBusId,
        Cmd: RemoteCallId,
        MessageType: BusMessageType,
        DataType,
        Msg: BusMessageApi<MessageType, DataType>,                /* Some will say that these transport APIs don't make sense here. */
        MsgBusApi: MessageBusApi<Dest, Msg, MessageType, DataType>,  /* We agree and we don't care. */
        CallApi: RemoteCallApi<Cmd>                         /* Let this be the only flaw of this app. */
        >(
    override val messageBus: MsgBusApi?,
    override val remoteCall: CallApi?,
    override val busMessageFactory: ((MessageType, DataType?) -> Msg),
): ModuleOpModApi<Prop, Dest, Cmd, MessageType, DataType, Msg, MsgBusApi, CallApi> {

    companion object {
        const val TAG = "ModOpMod"
        val tagKClass = BaseModuleOpMod::class
    }

    override fun set(
        prop: ModOpMod.Property<Prop, Cmd, DataType>,
        value: ModOpMod.Data.In<DataType>
    ): ModOpMod.Result<Nothing> {
        TODO("Not yet implemented")
    }

    override fun get(prop: ModOpMod.Property<Prop, Cmd, DataType>): ModOpMod.Result<*> {
        return (remoteCall?.remoteCall(remoteCallId = prop.id))?.let {
            ModOpMod.Result.Value(it)
        } ?: run {
            ModOpMod.Null
        }
    }

    fun modOpMessage(msg: BusMessageApi<MessageType, DataType>): ModOpMod.Message<Msg, MessageType, DataType> {
        return ModOpMod.Message.build(
            type = msg.type,
            value = msg.data,
            build = { type, value ->
                busMessageFactory.invoke(type, value)
            }
        )
    }

    override fun subscribe(
        to: ModOpMod.Destination<Dest>,
        onEvent: ModOpMod.OnEvent<Dest, Msg, MessageType, DataType>
    ): ModOpMod.Result<Nothing> {
        messageBus?.busSubscribe(
            busId = to.id,
            scope = onEvent.scope,
            autoCreate = true,
            onReceive = { dest, busMessage ->
                onEvent.onEventCall(dest, modOpMessage(busMessage))
            }
        ) ?: run {
            return ModOpMod.Null
        }

        return ModOpMod.Success
    }

    fun busMessage(msg: ModOpMod.Message<Msg, MessageType, DataType>): Msg {
        return busMessageFactory.invoke(msg.type, msg.value)
    }

    override fun send(
        to: ModOpMod.Destination<Dest>,
        modMsg: ModOpMod.Message<Msg, MessageType, DataType>
    ): ModOpMod.Result<Nothing> {

        messageBus?.busSendAsync(
            busId = to.id,
            msg = busMessage(modMsg)
        ) ?: return ModOpMod.Null

        return ModOpMod.Success
    }

    override fun execute(cmd: ModOpMod.Command<Cmd>): ModOpMod.Result<Nothing> {
        remoteCall?.remoteCall(cmd.id) ?: run {return ModOpMod.Null }
        return ModOpMod.Success
    }
}