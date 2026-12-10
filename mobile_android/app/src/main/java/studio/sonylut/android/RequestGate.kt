package studio.sonylut.android

import java.util.concurrent.atomic.AtomicLong

class RequestGate {
    private val current = AtomicLong()
    fun next(): Long = current.incrementAndGet()
    fun isCurrent(token: Long): Boolean = token == current.get()
    fun cancel() { current.incrementAndGet() }
}
