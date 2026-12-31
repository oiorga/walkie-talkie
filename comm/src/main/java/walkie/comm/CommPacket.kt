package  walkie.comm

import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json
import walkie.talkie.api.comm.WTMedium
import walkie.talkie.api.comm.WTPeerApi
import walkie.talkie.api.system.nodeUniqueId
import walkie.talkie.api.system.uidToId
import walkie.talkie.api.system.uidToUnique
import walkie.util.Logging
import walkie.util.api.LoggingApi
import walkie.util.api.MeshKey
import walkie.util.tryExecute
import walkie.util.logd
import walkie.util.logging
import walkie.util.mesh.Mesh
import walkie.util.randomString

@Serializable
data class CommPeerInfo (
    override var id: String,
    override var unique: String? = null,
    override val underlyingMedium: WTMedium = WTMedium.WifiIp,
    override val umCI: List<String> = listOf(),
    @Transient
    /* direct interface delegation does not work properly with Serializable in the init { } block */
    private val logging: LoggingApi = Logging
) : WTPeerApi,
    LoggingApi by logging {
    companion object {
        private const val TAG = "CommPeerInfo"
        val tagKClass = CommPeerInfo::class
    }

    init {
        logging(true)
        logd(TAG, "(0) id: $id unique: $unique")
        if (null == unique) {
            unique = uidToUnique(id)
            id = uidToId(id)!!
        }
        unique!!
        logd(TAG, "(1) id: $id unique: $unique")
    }

    val name: String
        get() = id

    val uid: String
        get() = nodeUniqueId(id, unique!!)

    override fun iLog(): Boolean {
        return super.iLog()
    }
}

class IPMesh(
    uniqueId: String,
    scope: CoroutineScope
) : Mesh<String, CommPeerInfo>(uniqueId, scope) {
    companion object {
        const val TAG = "IPMesh"
        val tagKClass = IPMesh::class
    }

    val json = Json {
        encodeDefaults = true
        allowStructuredMapKeys = true
    }

    init {
        logging(true)
    }
    override fun encodeToString(kToVTable: Pair<MeshKey<String>, Map<MeshKey<String>, CommPeerInfo>>): String {

        val tag = "encodeToString/${randomString(2U)}"
        var jsonStr: String? = null

        tryExecute(tagKClass, tag) {
            logd(tagKClass, tag, "Encoding kToVTable to json")
            jsonStr = json.encodeToString(kToVTable)
        }

        return checkNotNull(jsonStr) {
            logd(tagKClass, tag, "Encoding completed without producing JSON")
            "$tagKClass/$tag Encoding completed without producing JSON"
        }
    }

    override fun decodeFromString(input: String): Pair<MeshKey<String>, MutableMap<MeshKey<String>, CommPeerInfo>>? {
        val tag = "decodeFromString/${randomString(2U)}"
        var kToVTable: Pair<MeshKey<String>, MutableMap<MeshKey<String>, CommPeerInfo>>? = null

        val exc = tryExecute(tagKClass, tag, rethrowException = false) {
            logd(tagKClass, tag, "Decoding input json to kToVTable")
            kToVTable = json.decodeFromString<Pair<MeshKey<String>, MutableMap<MeshKey<String>, CommPeerInfo>>>(input)
        }

        return if (exc == null) {
            checkNotNull(kToVTable) {
                "$tagKClass/$tag: Decoding completed without producing a result"
            }
        } else {
            null
        }
    }
}
