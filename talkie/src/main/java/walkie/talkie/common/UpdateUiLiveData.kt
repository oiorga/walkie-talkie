package walkie.talkie.common

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import walkie.talkie.api.WTBusEvent

/** Application-owned UI update source; presentation filtering belongs to the ViewModel. */
class UpdateUiLiveData {
    private val eventState = MutableLiveData<WTBusEvent>()
    private val counterState = MutableLiveData<Long>().apply { value = 0L }

    val event: LiveData<WTBusEvent>
        get() = eventState

    val counter: LiveData<Long>
        get() = counterState

    fun update(event: WTBusEvent) {
        eventState.value = event
        counterState.value = counterState.value?.plus(1L)
    }
}
