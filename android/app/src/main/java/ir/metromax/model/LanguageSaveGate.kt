package ir.metromax.model

import java.util.concurrent.atomic.AtomicBoolean

/** Lets only one language save run at a time, including the first confirmation of Persian. */
class LanguageSaveGate {
    private val busy = AtomicBoolean(false)

    fun tryBegin(): Boolean = busy.compareAndSet(false, true)

    fun end() {
        busy.set(false)
    }

    val saving: Boolean get() = busy.get()
}
