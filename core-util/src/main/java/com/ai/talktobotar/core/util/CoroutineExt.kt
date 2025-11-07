package com.ai.talktobotar.core.util

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Chạy block tối đa 1 lần mỗi [periodMs].
 * Nếu gọi liên tục, các lần gọi sau sẽ được gom lại (throttling).
 */
fun CoroutineScope.launchThrottled(
    periodMs: Long,
    block: suspend () -> Unit
): Job {
    val busy = AtomicBoolean(false)
    var scheduled = false
    return this.launch {
        if (!busy.compareAndSet(false, true)) {
            scheduled = true
            return@launch
        }
        try {
            block()
            while (isActive) {
                delay(periodMs)
                if (scheduled) {
                    scheduled = false
                    block()
                } else break
            }
        } finally {
            busy.set(false)
        }
    }
}
