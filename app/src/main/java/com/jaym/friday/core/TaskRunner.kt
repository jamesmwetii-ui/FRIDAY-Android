package com.jaym.friday.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class TaskRunner(
    private val scope: CoroutineScope,
    private val onAck: (String) -> Unit,
    private val onLongNotice: (String) -> Unit,
    private val onDone: (String) -> Unit
) {
    private var currentJob: Job? = null

    fun runTask(label: String, work: suspend () -> String) {
        currentJob?.cancel()
        currentJob = scope.launch {
            delay(1500)
            onAck(PhraseEngine.pick("ack", PhraseEngine.taskAcks))

            val noticeJob = launch {
                delay(5000)
                onLongNotice(PhraseEngine.pick("long", PhraseEngine.longTaskNotices))
            }

            val result = try {
                work()
            } finally {
                noticeJob.cancel()
            }

            onDone("$label: $result")
        }
    }
}
