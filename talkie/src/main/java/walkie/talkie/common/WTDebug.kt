package walkie.talkie.common

import walkie.talkie.BuildConfig
import walkie.talkie.api.wtdebug.WTDebugInt

/**
 * Application-scoped owner for the mutable debug setting.
 *
 * Logging configuration and experimental stage-2 data remain outside this
 * class for now; this component owns only the debug state contract.
 */
class WTDebug : WTDebugInt {
    private var enabled: Boolean? = BuildConfig.DEBUG

    override fun wtDebug(onOff: Boolean?): Boolean {
        if (onOff != null) {
            enabled = onOff
        }
        return enabled == true
    }
}
