package walkie.util

import walkie.util.api.LoggingApi
import kotlin.reflect.KClass

inline fun <reified T: LoggingApi> T.tryExecute(
    enclosingClass: KClass<*>? = T::class,
    tag: String? = null,
    rethrowException: Boolean = true,
    crashOnException: Boolean = true,
    noinline onException: ((Exception) -> Unit) = { },
    noinline tryBlock: (() -> Unit)
): Exception? {
    val inTag = "wtTry/${tag ?: ""}/${randomString(2U)}"
    val name = getDeclaredSimpleName(enclosingClass)
    var exception: Exception? = null

    logd(enclosingClass, inTag, "$name trying code.")
    try {
        tryBlock()
    } catch (e: Exception) {
        logd(enclosingClass, inTag, "$name Caught exception: \n${exceptionToString(e)}")

        onException(e)

        when {
            crashOnException -> {
                throw IllegalStateException("$name failed: ${exceptionToString(e)}", e)
            }
            rethrowException -> throw e
        }
        exception = e
    }

    logd(enclosingClass, inTag, "$name Done." + (exception?.let { " Exception: \n${exceptionToString(it)}" } ?: ""))
    return exception
}


suspend inline fun <reified T: LoggingApi> T.tryExecuteSuspend(
    enclosingClass: KClass<*>? = T::class,
    tag: String? = null,
    rethrowException: Boolean = true,
    crashOnException: Boolean = true,
    noinline onException: (suspend (Exception) -> Unit) = { },
    noinline tryBlock: (suspend () -> Unit)
): Exception? {
    val inTag = "wtTry/${tag ?: ""}/${randomString(2U)}"
    val name = getDeclaredSimpleName(enclosingClass)
    var exception: Exception? = null

    logd(enclosingClass, inTag, "$name trying code.")
    try {
        tryBlock()
    } catch (e: Exception) {
        logd(enclosingClass, inTag, "$name Caught exception: \n${exceptionToString(e)}")

        onException(e)

        when {
            crashOnException -> throw IllegalStateException("$name failed: ${exceptionToString(e)}", e)
            rethrowException -> throw e
        }
        exception = e
    }

    logd(enclosingClass, inTag, "$name Done." + (exception?.let { " Exception: \n${exceptionToString(it)}" } ?: ""))
    return exception
}


fun exceptionToString(e: Exception?): String {
    if (e == null) return "null"
    return " Exception: $e" +
            "\n Exception Type: ${e::class.qualifiedName ?: e.javaClass.name}" +
            "\n Message: ${e.message}" +
            "\n Localized Message: ${e.localizedMessage}" +
            "\n Cause: ${e.cause}" +
            "\n Cause Message: ${e.cause?.message}" +
            "\n Stack Trace: ${e.stackTraceToString()}"
}
