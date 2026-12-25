package com.frameflow.studio.core.testing

import com.frameflow.studio.core.ai.cloud.CloudGate
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError

/** Refuses with [refusal] (null lets everything through); [allow] records the provider and clears a consent refusal. */
class FakeCloudGate(var refusal: CloudError? = null) : CloudGate {
    val allowed = mutableListOf<AiProviderId>()

    override suspend fun refusal(provider: AiProviderId, counts: Boolean): CloudError? = refusal

    override suspend fun allow(provider: AiProviderId) {
        allowed += provider
        if (refusal == CloudError.NeedsConsent) refusal = null
    }
}
