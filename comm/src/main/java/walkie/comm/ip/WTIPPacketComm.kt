package walkie.comm.ip

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json
import walkie.util.Logging
import walkie.util.api.LoggingApi
import walkie.util.logd
import walkie.util.logging
import walkie.util.randomString
import walkie.util.tryExecute

@Serializable
enum class WTIPCommPacketType {
    Control,
    ControlMesh,
    ControlBroadcast,
    ControlUnicast,
    Data

}

@Serializable
class WTIPPacketComm (
    val ipCommType: WTIPCommPacketType,
    val jsonString: String,
    @Transient
    val logging: LoggingApi = Logging // direct interface delegation does not work properly with Serializable in the init { } block
) : LoggingApi by logging
  {

    companion object {
        const val TAG = "WTIPPacketComm"
        val TAGKClass = WTIPPacketComm::class
    }

    init {
        logging()
    }

    fun toByteArray(): ByteArray {
        val tag = "toByteArray/${randomString(2U)}"
        logd(tag, "toByteArray input Json WTIPPacketComm")
        return toJson().toByteArray()
    }

    fun toJson() : String {
        val tag = "toJson/${randomString(2U)}"
        var str: String? = null
        val json = Json { encodeDefaults = true }

        logd(tag, "encodeToString input Json WTIPPacketComm")
        tryExecute(TAGKClass, tag) {
            str = json.encodeToString(this)
        }
        return str!!
    }
}
