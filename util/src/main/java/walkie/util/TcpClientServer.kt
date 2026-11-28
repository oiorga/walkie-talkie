package walkie.util

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import walkie.util.api.LoggingApi
import java.net.BindException
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketAddress
import java.net.SocketException
import java.net.SocketTimeoutException
import java.util.Scanner
import kotlin.time.Duration.Companion.milliseconds

class TCPServer (
    private val ipAddress: InetAddress? = null,
    private var port: Int? = null,
    private val soTimeout: Int = 0,
    private val scope: CoroutineScope,
    private val callBackLoop: (suspend (client: Socket, input : Scanner) -> Boolean)
) : LoggingApi by Logging {

    companion object {
        const val TAG = "TCPServer"
        val TAGKClass = TCPServer::class
        private const val RECOVERY_DELAY = 1000L
    }

    private lateinit var socketAddress: SocketAddress
    private lateinit var server: ServerSocket
    private lateinit var serverJob: Job
    private val dispatcher = Dispatchers.IO

    val isClosed: Boolean
        get() = server.isClosed


    init {
        val tag = "$TAG[init/${randomString(2u)}]"

        logging(true)

        logd(
            TAGKClass,
            tag,
            "init")
        init()
    }

    fun stop() {
        val tag = "stop/${randomString(2u)}"
        logd(tag, "Stop Server")
        server.close()
    }

    fun close() {
        val tag = "close/${randomString(2u)}"
        logd(tag, "Close Server")
        server.close()
    }

    suspend fun wait() {
        val tag = "wait/${randomString(2u)}"

        logd(
            TAGKClass,
            tag,
            "wait")
        serverJob.join()
    }

    private fun init() {
        val tag = "init/${randomString(2u)}"

        serverJob = scope.launch(dispatcher) {
            tryExecuteSuspend (
                rethrowException = false,
                crashOnException = false,
                onException = { e: Exception ->
                    val (rethrow, exceptionName) = when (e) {
                            /*
                             * Group may get reset and the IP address become NULL.
                             * Wait for the message to come up from WifiDirect, as the
                             * Android IP stack may react faster and give here an exception
                             * Don't throw anything.
                             */
                        is BindException -> { Pair(false, "BindException") }
                        is SocketException -> { Pair(false, "SocketException") }

                        else -> { Pair(true, "Exception") }
                    }

                    logd(
                        enclosingClass = TAGKClass,
                        tag = tag,
                        message = "$exceptionName creating server socket: isClosed: $isClosed" +
                                "\n${exceptionToString(e)}"
                    )

                    if (rethrow) throw (e)

                    delay(RECOVERY_DELAY.milliseconds)
                },
                tryBlock = {
                    socketAddress = InetSocketAddress(ipAddress!!, port!!)
                    server = ServerSocket()
                    server.soTimeout = soTimeout
                    logd(
                        TAGKClass,
                        tag,
                        "Binding socket: isClosed: $isClosed to $ipAddress"
                    )
                    server.bind(socketAddress)
                }
            )

            while (scope.isActive && !isClosed) {
                var scanner: Scanner? = null
                var client: Socket? = null
                val exc = tryExecuteSuspend (
                    rethrowException = false,
                    crashOnException = false,
                    tryBlock = {
                        logd(
                            TAGKClass,
                            tag,
                            "Server Main Loop($ipAddress): Waiting for input"
                        )
                        client = server.accept()
                        logd(
                            TAGKClass,
                            tag,
                            "Server Main Loop($ipAddress): GOT input"
                        )
                        scanner = Scanner(client.inputStream)
                    },
                    onException = { e: Exception ->
                        val (rethrow, exceptionName) = when (e) {
                            is SocketTimeoutException -> {
                                Pair(false, "SocketTimeoutException")
                            }

                            is SocketException -> {
                                Pair(false, "SocketException")
                            }

                            else -> {
                                Pair(true, "Exception")
                            }
                        }
                        logd(
                            enclosingClass = TAGKClass,
                            tag = tag,
                            message = "Server Main Loop:\n $exceptionName" +
                                    "\n${exceptionToString(e)}"
                        )
                        close()
                        if (rethrow) throw (e)
                        delay(RECOVERY_DELAY.milliseconds)
                        return@tryExecuteSuspend
                    }
                )

                if (exc != null) continue
                val acceptedClient = client ?: continue
                val inputScanner = scanner ?: continue
                if (!callBackLoop.invoke(acceptedClient, inputScanner))
                    break

            }
        }
    }
}

class TCPClient (
    private val serverIpAddress: InetAddress,
    private val serverPort: Int,
    private val scope: CoroutineScope,
) : LoggingApi by Logging {

    companion object {
        const val TAG = "TCPClient"
        val TAGKClass = TCPClient::class
    }

    private val dispatcher = Dispatchers.IO
    private var client: Socket? = null

    val init get() = (client != null)

    var timedOut: Boolean = false
        private set

    init {
        logging(true)
    }

    private suspend fun createSocket(timeOut: Int): Socket? = withContext(dispatcher) {
        val tag = "createSocket/${randomString(2u)}"
        var socket: Socket? = null

        tryExecuteSuspend (
            rethrowException = false,
            crashOnException = false,
            tryBlock = {
                logdAppend(
                    enclosingClass = TAGKClass,
                    tag = tag,
                    message = "Creating Socket ")
                val newSocket = Socket()
                socket = newSocket
                newSocket.connect(
                    InetSocketAddress(serverIpAddress, serverPort),
                    timeOut
                )
                logd(enclosingClass = TAGKClass,
                    tag,
                    message = "... DONE")
            },
            onException = { e: Exception ->
                socket?.close()
                socket = null
                val exception = when(e) {
                    is ConnectException -> "ConnectException"
                    is NoRouteToHostException -> "NoRouteToHostException"
                    is SocketException -> "SocketException"
                    else -> "Exception"
                }
                logd(
                    enclosingClass = TAGKClass,
                    tag,
                    message = "Client $exception while creating client socket: " +
                            "\n${exceptionToString(e)}"
                )
            }
        )

        socket
    }

    suspend fun init(timeOut: Int = 0): Boolean {
        val tag = "init/${randomString(2u)}"

        logd(TAGKClass, tag, "Entry: init: $init timeOut: $timeOut")

        if (init) return true

        client = if (timeOut > 0) {
            val res = withTimeoutOrNull(timeOut.toLong().milliseconds) {
                createSocket(timeOut)
            } ?: run {
                null
            }
            timedOut = (null == res)
            res
        } else {
            timedOut = false
            createSocket(timeOut)
        }

        logd(TAGKClass, tag, "Exit: init: $init ${client != null}")

        return init
    }

    private suspend fun sendData(toSend: ByteArray): Boolean = withContext(dispatcher) {
        val tag = "sendData/${randomString(2u)}"
        val socket = client ?: return@withContext false

        val exc = tryExecuteSuspend (
            rethrowException = false,
            crashOnException = false,
            onException = { e: Exception ->
                val exceptionMsg = when (e) {
                    is SocketException -> "SocketException"
                    else -> "Exception"
                }
                logd(
                    enclosingClass = TAGKClass,
                    tag,
                    message = "Client $exceptionMsg while sending: ${toSend.contentToString()}" +
                            "\n${exceptionToString(e)}"
                )
            }
        ) {
            val output = socket.outputStream
            output.write(toSend)
            output.flush()
        }

        exc == null
    }

    suspend fun send(toSend: ByteArray, timeOut: Int = 0, autoClose: Boolean = true): Boolean {
        val tag = "send/${randomString(2u)}"

        logd(TAGKClass, tag, "(-2)Client Send Entry: init: $init timeOut: $timeOut")

        if (!init) {
            init(timeOut)
        }

        logd(TAGKClass, tag, "(-1)Client Send Entry: init: $init")

        timedOut = false
        val res = if (!init) {
            false
        } else if (timeOut > 0) {
            withTimeoutOrNull(timeOut.toLong().milliseconds) {
                sendData(toSend)
            } ?: run {
                timedOut = true
                false
            }
        } else {
            sendData(toSend)
        }

        if (autoClose) {
            client?.close()
            client = null
        }

        logd(TAGKClass, tag, "(7)Client Send Exit: timeOut: $timedOut res: $res")

        return res
    }

    fun close() {
        if (false == client?.isClosed) {
            client?.outputStream?.flush()
            client?.close()
        }
        client = null
    }
}
