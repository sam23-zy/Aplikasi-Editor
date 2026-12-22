package com.frameflow.studio.feature.export

import kotlinx.coroutines.flow.MutableStateFlow

/** An [ExportController] whose state the test sets; it records what it was asked to do. */
internal class FakeExportController : ExportController {
    override val state = MutableStateFlow<ExportState>(ExportState.Idle)
    val started = mutableListOf<ExportJob>()
    var cancels = 0
        private set

    override fun start(job: ExportJob): Boolean {
        if (state.value is ExportState.Running) return false
        started += job
        state.value = ExportState.Running(job, 0)
        return true
    }

    override fun cancel() {
        cancels++
        state.value = ExportState.Idle
    }

    override fun dismiss() {
        if (state.value is ExportState.Done || state.value is ExportState.Failed) state.value = ExportState.Idle
    }
}
