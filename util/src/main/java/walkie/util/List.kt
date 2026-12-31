package walkie.util

import walkie.util.api.GenericListApi

class GenericList<T>: GenericListApi<T>()

public fun <T> genericListOf(
    vararg elements: T
): GenericList<T> {
    val genericList = GenericList<T>()

    elements.forEach {
        genericList.add(it)
    }

    return genericList
}
