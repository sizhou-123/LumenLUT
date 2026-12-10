package studio.sonylut.android

import java.util.concurrent.CancellationException

fun <T> publishPendingImage(create: () -> T, write: (T) -> Unit, publish: (T) -> Unit, rollback: (T) -> Unit, cancelled: () -> Boolean): T {
    if(cancelled()) throw CancellationException("已取消保存")
    val item=create()
    try {
        write(item)
        if(cancelled()) throw CancellationException("已取消保存")
        publish(item)
        return item
    } catch(error: Throwable) {
        try {rollback(item)} catch(cleanup: Throwable) {error.addSuppressed(cleanup)}
        throw error
    }
}
