package walkie.talkie.common

/**
 * Temporary composition-root shell for the incremental WTDataHub refactor.
 *
 * Ownership and construction remain delegated to the existing singleton until
 * later migration steps transfer them here.
 */
class WTRoot {
    val legacyHub: WTDataHub = WTDataHub.ONE
}
