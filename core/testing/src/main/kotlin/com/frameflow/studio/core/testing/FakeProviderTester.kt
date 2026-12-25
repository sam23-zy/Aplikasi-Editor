package com.frameflow.studio.core.testing

import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.ProviderTester
import com.frameflow.studio.core.model.ai.AiProviderId

/** Answers every test with [outcome] and lists the providers tested. */
class FakeProviderTester(var outcome: CloudOutcome<Double?> = CloudOutcome.Ok(null)) : ProviderTester {
    private val tested = mutableListOf<AiProviderId>()
    val calls: List<AiProviderId> get() = tested

    override suspend fun test(provider: AiProviderId): CloudOutcome<Double?> {
        tested += provider
        return outcome
    }
}
