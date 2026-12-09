package walkie.util

import walkie.util.api.GenericListAbs

class GenericList<T>: GenericListAbs<T>()

public fun <T> genericListOf(
    vararg elements: T
): GenericList<T> {
    val genericList = GenericList<T>()

    elements.forEach {
        genericList.add(it)
    }

    return genericList
}
