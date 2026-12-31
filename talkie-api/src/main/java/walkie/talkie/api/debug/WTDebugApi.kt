package walkie.talkie.api.debug

interface WTDebugApi {
    fun debug(onOff: Boolean? = null): Boolean
}

/* To implement fully later */
fun wtError(tag: String? = null, errStr: String? = null) {
    error("$tag $errStr")
}