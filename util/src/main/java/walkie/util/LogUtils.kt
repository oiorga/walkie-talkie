package walkie.util

import walkie.util.api.LoggingApi
import kotlin.jvm.java
import kotlin.reflect.KClass

/**
*
*/

object Logging: LoggingApi {
    const val TAG = "Logging"

    fun enable (enclosingClass: KClass<*>,
                enable: Boolean = true,
                extraCall: ((String, String) -> Unit)? = null)
            = LoggingApi.State.enable(enclosingClass, enable, extraCall)
}

@PublishedApi
internal inline fun <reified T: LoggingApi> T.getDeclaredSimpleNameLog(
    enclosingClass: KClass<*>? = null
): String = LoggingApi.getResolvedClassLogName<T>(enclosingClass)

inline fun <reified T: LoggingApi> T.logging(enable: Boolean = true,
                                             noinline extraCall: ((String, String) -> Unit)? = null) {
    val classTag = getDeclaredSimpleNameLog()
    if (Logging.iLog()) LoggingApi.d(Logging.TAG, "$classTag calling logging $enable")
    Logging.registerLog(classTag, enable, extraCall)
}

/*
inline fun <reified T: LoggingApi> T.logd(enclosingClass: KClass<*>? = null, message: String? = null, logF: Boolean = true) {
    if (logF && Logging.isEnabled()) {
        if (Logging.iLog()) {
            val iTag = "${Logging.TAG}/logd1"
            LoggingApi.d(iTag , "logd calling log: enclosingClass: $enclosingClass")
        }
        log(enclosingClass) { classTag -> logdEmit(classTag, null, message) }
    }
}
*/

@PublishedApi
internal inline fun <reified T: LoggingApi> T.log(
    enclosingClass: KClass<*>? = null,
    logger: (String) -> Unit
) {
    val classTag = this.getDeclaredSimpleNameLog(enclosingClass)
    if (!Logging.isEnabled(classTag)) return
    if (Logging.iLog()) {
        val iTag = "${Logging.TAG}/log1"
        LoggingApi.d(iTag,
            "log calling logger: " +
                    "\nenclosingClass: $enclosingClass " +
                    "\nclassTag: [$classTag] - [${T::class.java.simpleName}/${T::class.simpleName}]")
    }
    logger(classTag)
}

inline fun <reified T: LoggingApi> T.logd(enclosingClass: KClass<*>? = null, tag: String, message: String? = null, logF: Boolean = true) {
    if (logF && Logging.isEnabled()) {
        if (Logging.iLog()) {
            val iTag = "${Logging.TAG}/logd2"
            LoggingApi.d(iTag, "logd calling log: enclosingClass: $enclosingClass tag: $tag")
        }
        log(enclosingClass) { classTag -> logdEmit(classTag, tag, message) }
    }
}

inline fun <reified T: LoggingApi> T.logd(tag: String, message: String? = null, logF: Boolean = true) {
    if (logF && Logging.isEnabled()) {
        if (Logging.iLog()) {
            val iTag = "${Logging.TAG}/log3"
            LoggingApi.d(iTag, "logd calling log: tag: $tag")
        }
        log(null) { classTag -> logdEmit(classTag, tag, message) }
    }
}

inline fun <reified T: LoggingApi> T.logdAppend(enclosingClass: KClass<*>? = null, tag: String, message: String = "", logF: Boolean = true) {
    if (logF && Logging.isEnabled()) {
        if (Logging.iLog()) {
            val iTag = "${Logging.TAG}/logAppend1"
            LoggingApi.d(iTag, "logdAppend calling log: tag: $tag")
        }
        log(enclosingClass) { classTag -> logdAppendEmit(classTag, tag, message) }
    }
}

inline fun <reified T: LoggingApi> T.logdAppend(tag: String, message: String = "", logF: Boolean = true) {
    if (logF && Logging.isEnabled()) {
        if (Logging.iLog()) {
            val iTag = "${Logging.TAG}/logAppend2"
            LoggingApi.d(iTag, "logdAppend calling log: tag: $tag")
        }
        log(null) { classTag -> logdAppendEmit(classTag, tag, message) }
    }
}
