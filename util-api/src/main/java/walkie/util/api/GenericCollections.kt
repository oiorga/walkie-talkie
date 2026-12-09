package walkie.util.api

import android.os.Build
import android.util.Log
import kotlinx.serialization.Serializable

abstract class GenericListAbs<T>(
    private val itemList: MutableList<T> = mutableListOf()
) : MutableList<T> by itemList {
    private val tag = "GenericListAbs"

    init {
        if (itemList.isEmpty()) {
            Log.d(tag, "GenericListAbs called empty on init")
        }
    }

    override fun removeLast(): T {
        return if (Build.VERSION.SDK_INT >= 35) {
            this.removeLast()
        } else {
            this.removeAt(this.lastIndex)
        }
    }

    override fun removeFirst(): T {
        return if (Build.VERSION.SDK_INT >= 35) {
            this.removeLast()
        } else {
            this.removeAt(0)
        }
    }

    fun toMutableList(): MutableList<T> = itemList.toMutableList()
}

@Serializable
abstract class GenericMapAbs<K, V>(
    private val map: MutableMap<K, V> = mutableMapOf()
) : MutableMap<K, V> by map {
    private val tag = "GenericListAbs"

    init {
        if (map.isEmpty()) {
            Log.d(tag, "GenericListAbs called empty on init")
        }
    }
}
