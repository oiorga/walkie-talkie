package walkie.comm.ip

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import walkie.comm.WTCommDispatchEventId
import walkie.comm.ip.WTIpComm.Companion.tagKClass
import walkie.talkie.api.WTBusMessage
import walkie.talkie.api.WTBusMessageApi
import walkie.talkie.api.WTBusEvent
import walkie.talkie.api.wtmodule.WTModuleOpModApi
import walkie.talkie.runtime.WTModuleOpMod
import walkie.talkie.api.WTMessageBusId
import walkie.talkie.api.wtcomm.CommPacket
import walkie.talkie.api.wtsystem.NodeIdInt
import walkie.talkie.api.WTBusMessageType
import walkie.talkie.runtime.WTMessageBus
import walkie.talkie.api.WTMessageBusApi
import walkie.talkie.api.wtmodule.WTModOpMod
import walkie.util.TcpClient
import walkie.util.TcpServer
import walkie.util.exceptionToString
import walkie.util.BlockingQueue
import walkie.util.EventDispatcher
import walkie.util.Logging
import walkie.util.api.EventDispatcherApi
import walkie.util.api.LoggingApi
import walkie.util.getInetAddressByName
import walkie.util.logd
import walkie.util.logging
import walkie.util.randomString
import walkie.util.tryExecute
import walkie.util.tryExecuteSuspend
import java.net.InetAddress
import java.net.Socket
import java.util.Scanner
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

/* Ugly. To revisit. To prevent coroutines to restart at onCreate on screen rotation */
class WTIpCommStatic private constructor() {
    companion object {
        val INSTANCE: WTIpCommStatic by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { WTIpCommStatic() }
    }
    var wifiServerS: Boolean = false
    var wifiClientS: Boolean = false
}

class WTIpComm (
    private val nodeId: NodeIdInt,
    val scope: CoroutineScope,
    private val _busMux: WTMessageBus = WTMessageBus(),
    private val _dispatchEvent: EventDispatcherApi<Any> = EventDispatcher(),
    private val _moduleOp: WTModuleOpModApi = WTModuleOpMod(
        messageBus = _busMux,
        remoteCall = null)
) :
    LoggingApi by Logging,
    WTMessageBusApi by _busMux,
    WTModuleOpModApi by _moduleOp,
    EventDispatcherApi<Any> by _dispatchEvent
{
    val ipOutQueue: BlockingQueue<Triple<InetAddress, Int, ByteArray>> = BlockingQueue<Triple<InetAddress, Int, ByteArray>>("$TAG/ipOutQueue", 100, scope = scope)
    val ipInQueue: BlockingQueue<String> = BlockingQueue<String>("$TAG/ipInQueue", 100, scope = scope)

    var wtServer: TcpServer? = null
    var localServerIpAddress: InetAddress? = null
    private var serverPort: Int? = null

    companion object {
        const val TAG = "WTIpComm"
        const val SERVER_PORT: Int = 9900
        val tagKClass = WTIpComm::class
    }

    val tag = TAG

    init {
        logging(true)
        logd(tag, "init")

        subscribe(
            to = WTModOpMod.To.IpComm,
            onEvent = WTModOpMod.OnEvent(
                scope = scope,
                onEventCall = { busId, message ->
                    onBusMessage(busId, WTBusMessage(message.value!!))
                }
            )
        )
    }

    suspend fun stop() {
        val tag = "stop/${randomString(2u)}"
        logd(tag, "Stopping wtServer")
        wtServer?.stop()
        localServerIpAddress = null
        /* serverPort = null */
        wtServer = null
    }

    fun serverPort(port: Int? = null): Int? {
        if (null !=port) {
            serverPort = port
        }
        return serverPort
    }

    suspend fun sendIpCommPacket(destIp: String?, destPort: String, type: WTIpCommPacketType, payload: String) {
        val tag = "sendIpCommPacket/${randomString(2u)}"
        val logF = (type == WTIpCommPacketType.ControlMesh)

        logd(tag, "$destIp -> $payload", logF)
        if (null != destIp) {
            val ipAddress = (getInetAddressByName(if (destIp[0] == '/') destIp.removeRange(0..0) else destIp))
            val port = destPort.toInt()

            logd(tag, "$destIp/$ipAddress -> $payload", logF)
            if (null != ipAddress) {
                logd(tag, "$destIp/$ipAddress -> $payload", logF)
                sendByteArray(ipAddress, port, WTIpPacketComm(type, payload).toByteArray())
            }
        }
    }

    suspend fun sendIpCommPacket(destIp: String?, destPort: String, ipCommPacket: WTIpPacketComm) {
        val tag = "sendIpCommPacket/${randomString(2u)}"

        logd(tag, "$destIp -> $ipCommPacket")
        if (null != destIp) {
            val ipAddress = (getInetAddressByName(if (destIp[0] == '/') destIp.removeRange(0..0) else destIp))
            val port = destPort.toInt()

            if (null != ipAddress)
                sendByteArray(ipAddress, port, ipCommPacket.toByteArray())
        }
    }

    override suspend fun onBusMessage(
        busId: WTMessageBusId,
        msg: WTBusMessageApi
        ) {
        val tag = "channelOnReceive/${randomString(2u)}"
        val event = msg.data ?: return
        val type = event.type

        logd(tag, "channelId: $busId inputType: $type input: $event")

        when (busId) {
            WTMessageBusId.ToIpComm -> {
                when (event) {
                    /*
                    WTChannelMessageType.RCStop -> {
                        logd(tag, "Stopping IPComm")
                        /* stop() */
                    }
                    */
                    is WTBusEvent.LocalIp -> {
                        localServerIpAddress = event.address
                        logd(
                            tag,
                            "\nchannelId: $busId " +
                                    "\ninputType: $type " +
                                    "\ninput: $event " +
                                    "\nlocalServerIpAddress: $localServerIpAddress"
                        )
                        if (null == localServerIpAddress) {
                            logd(tag,
                                "localServerIpAddress became null. Closing server.")
                            wtServer?.close()
                        }
                    }
                    else -> {
                        throw (NotImplementedError(
                            "Not Implemented: " +
                                    "\nchannelId: $busId " +
                                    "\ninputType: $type " +
                                    "\ninput: $event "
                        ))
                    }
                }
            }
            else -> {
                throw (NotImplementedError("$tag: channelId: $busId: inputType: $type Not Implemented "))
            }
        }
    }
}

suspend fun WTIpComm.wifiServerCallback(client: Socket, input: Scanner) {
    val tag = "wifiServerCallback/${randomString(2u)}"

    logd(tagKClass, tag, "From ${client.inetAddress.hostAddress}")

    var jsonStr = ""
    while (input.hasNextLine()) {
        val nextLine = input.nextLine()
        delay(1L.milliseconds)
        jsonStr += nextLine.toString()
    }
    ipInQueue.enqueue(jsonStr)
}

fun WTIpComm.wifiServerProcessInput(jsonStr: String) {
    val tag = "wifiServerProcessInput/${randomString(2u)}"
    var decodedJson: WTIpPacketComm? = null

    logd(tagKClass, tag,"Received(0): $jsonStr ")

    var exc  =  tryExecute(tagKClass, tag, rethrowException = false) { decodedJson = Json.decodeFromString<WTIpPacketComm>(jsonStr) }
    if (null != exc) {
        logd (tag, "Exception while decoding input json")
        throw (exc)
    }

    val decodedPacket = decodedJson ?: error("$tag: decoded packet is null")

    logd(tagKClass,tag,"Received(1): ${decodedPacket.ipCommType} -> ${decodedPacket.toJson()} ")

    when (decodedPacket.ipCommType) {
        WTIpCommPacketType.Data -> {
            var commPacket: CommPacket? = null
            logd(tagKClass, tag,"Decoding input json CommPacket")
            exc = tryExecute(tagKClass, tag, rethrowException = false) { commPacket = Json.decodeFromString<CommPacket>(decodedPacket.jsonString) }
            if (null != exc) {
                logd (tag, "Exception while decoding encoded input json")
                /* Hiding a bug/crash */
                /* throw (exc) */
                return
            }

            send(
                to = WTModOpMod.To.Comm,
                modMsg = WTModOpMod.Msg(
                    WTBusEvent.WifiMessage(commPacket!!)
                )
            )
        }
        WTIpCommPacketType.ControlMesh -> {
            send(
                to = WTModOpMod.To.PRMComm,
                modMsg = WTModOpMod.Msg(
                    WTBusEvent.ControlMesh(decodedJson.jsonString)
                )
            )
        }
        else -> {
            logd(tagKClass,
                tag,
                "Received(2): Unknown JSon type: ${decodedJson.ipCommType}")
        }
    }
}

suspend fun WTIpComm.wifiServer(localIp: InetAddress? = null,
                                delay: Long = 1000L) = coroutineScope {
    val tag = "wifiServer/${randomString(2u)}"
    val s = WTIpCommStatic.INSTANCE
    var serverIp: InetAddress? = null
    val ipZero = getInetAddressByName("0.0.0.0")

    if (s.wifiServerS) return@coroutineScope
    s.wifiServerS = true

    serverPort(WTIpComm.SERVER_PORT + Random.nextInt(99))
    dispatchEvent(WTCommDispatchEventId.ServerPort, serverPort())

    scope.launch(Dispatchers.Default) {
        var count: Long = 0
        while (isActive) {
            count++
            logd(
                tagKClass,
                tag,
                "ipInMessageQueue: mainLoop $count"
            )
            val packet = ipInQueue.dequeue()
            wifiServerProcessInput(packet)
        }
    }

    logd(
        tagKClass,
        tag,
        "Main Loop Enter: localIp: $localIp"
    )

    while (isActive) {
        var count: Long = 0
        /* if (null == serverIp) serverIp = localIp ?: this.localServerIpAddress */
        /* serverIp = (serverIp ?: (localIp ?: this.localServerIpAddress)) */
        serverIp = ((this@wifiServer.localServerIpAddress) ?: localIp)
        logd(
            tagKClass,
            tag,
            "$count: mainLoop serverIp(zero): $serverIp / ${this@wifiServer.localServerIpAddress}"
        ).also { count++ }

        if (null == serverIp) {
            wtServer = TcpServer(
                ipAddress = ipZero,
                port = serverPort(),
                soTimeout = 1000,
                this
            ) { _, _ ->
                logd(
                    tagKClass,
                    tag,
                    "$count: mainLoop serverIp(null): $serverIp / ${this@wifiServer.localServerIpAddress}"
                ).also { count++ }
                val cont = (null == this@wifiServer.localServerIpAddress)
                if (cont) delay(1010.milliseconds)
                return@TcpServer (cont)
            }
            logd(
                tagKClass,
                tag,
                "$count: mainLoop serverIp(null Out): $serverIp / ${this@wifiServer.localServerIpAddress}"
            ).also { count++ }
            wtServer?.wait()
            wtServer?.close()
            wtServer = null
        } else {
            wtServer = TcpServer(
                ipAddress = serverIp,
                port = serverPort(),
                soTimeout = 0,
                this
            ) { client, input ->
                logd(
                    tagKClass,
                    tag,
                    "$count: mainLoop serverIp(normal): $serverIp / ${this@wifiServer.localServerIpAddress}"
                ).also { count++ }
                wifiServerCallback(client, input)
                count++
                return@TcpServer (null != this@wifiServer.localServerIpAddress)
            }
            wtServer?.wait()
            wtServer?.close()
            wtServer = null
        }
    }
}

suspend fun WTIpComm.sendByteArray(ipAddress: InetAddress, port: Int, byteArray: ByteArray) {
    val tag = "sendByteArray/${randomString(2U)}"
    logd(tag, "ipAddress: $ipAddress port: $port")
    ipOutQueue.enqueue(Triple(ipAddress, port, byteArray))
}

suspend fun WTIpComm.sendJsonString(ipAddress: InetAddress, port: Int, jsonString: String) {
    sendByteArray(ipAddress, port, jsonString.toByteArray())
}

suspend fun WTIpComm.wifiClient(
    inOutQueue: BlockingQueue<Triple<InetAddress, Int, ByteArray>>? = null
    ) = coroutineScope {
     val tag = "wifiClient/${randomString(2u)}"
    val s = WTIpCommStatic.INSTANCE

    if (s.wifiClientS) return@coroutineScope
    s.wifiClientS = true

    val ioQueue = inOutQueue ?: ipOutQueue
    var count = 0

    while (isActive) {
        var currentItem: Triple<InetAddress, Int, ByteArray>? = null
        tryExecuteSuspend (
            tryBlock = {
                logd(
                    tagKClass,
                    tag,
                    "$count: main loop ipOutQueue before deQueue"
                )
                currentItem = ioQueue.dequeue()
                val ipAddress = currentItem.first
                val serverPort = currentItem.second
                val byteArray = currentItem.third
                val logF: Boolean = true

                logd(
                    tagKClass,
                    tag,
                    "$count: main loop ipOutQueue after deQueue"
                )

                logd(
                    tagKClass,
                    tag,
                    "$count: Creating Client Socket to: $ipAddress:$serverPort ${byteArray.decodeToString()}"
                )
                val client = TcpClient(ipAddress, serverPort, this)
                if (client.init(timeOut = 10000)) {
                    logd(
                        tagKClass,
                        tag,
                        "$count: Sending Remote to: $ipAddress:$serverPort ${byteArray.decodeToString()}"
                    )
                    client.send(byteArray, timeOut = 10000)
                    client.close()
                    logd(
                        tagKClass,
                        tag,
                        "$count: DONE Sending Remote to: $ipAddress:$serverPort. TimedOut: ${client.timedOut}"
                    )
                } else {
                    logd(
                        tagKClass,
                        tag,
                        "$count: Creating Client Socket Failed to: $ipAddress:$serverPort ${byteArray.decodeToString()}"
                    )
                    delay(1000L.milliseconds)
                }
                count++
            },
            onException = { e ->
                val ipAddress = currentItem?.first
                val serverPort = currentItem?.second
                val byteArray = currentItem?.third

                logd(
                    tagKClass, tag,
                    "$count: Main loop: Got Exception when sending to: " +
                            "$ipAddress:$serverPort ${byteArray?.decodeToString()}" +
                            "\n" + exceptionToString(e)
                )
                /* throw (e) */
            }
        )
    }
}

fun WTIpComm.wtIpCommMain(scope: CoroutineScope): Job {
    return scope.launch(Dispatchers.IO) {
        launch { wifiServer() }
        launch { wifiClient() }
    }
}

internal fun CommPacket.toIpComm() : WTIpPacketComm {
    return WTIpPacketComm(WTIpCommPacketType.Data, this.toJson())
}
