package com.frameflow.studio.core.testing

import com.frameflow.studio.core.ai.cloud.CloudGate
import com.frameflow.studio.core.ai.cloud.CloudJobRecord
import com.frameflow.studio.core.ai.cloud.CloudJobStore
import com.frameflow.studio.core.ai.cloud.CloudJobs
import com.frameflow.studio.core.ai.cloud.CloudResults
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import java.io.File
import kotlinx.coroutines.CoroutineScope

/** Keeps job records in memory. */
class FakeCloudJobStore(var records: List<CloudJobRecord> = emptyList()) : CloudJobStore {
    override suspend fun load(): List<CloudJobRecord> = records

    override suspend fun save(records: List<CloudJobRecord>) {
        this.records = records
    }
}

/** Real cloud jobs running in [scope], with results in [dir], ids "job1", "job2", … */
fun testCloudJobs(
    scope: CoroutineScope,
    dir: File,
    gate: CloudGate = FakeCloudGate(),
    store: CloudJobStore = FakeCloudJobStore(),
    clock: Clock = Clock { 1_800_000_000_000L },
): CloudJobs {
    var next = 0
    return CloudJobs(scope, CloudResults(dir), store, gate, IdGenerator { "job${++next}" }, clock)
}
