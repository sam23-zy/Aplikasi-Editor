package com.frameflow.studio.core.testing

import com.frameflow.studio.core.ai.cloud.CloudGate
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.CloudUse

/**
 * Refuses with [refusals]' entry for a request's use when it has one, otherwise with [refusal]
 * (null lets everything through). [allow] records the provider and use in [uses] (and the provider
 * in [allowed] when the use is general) and clears a consent refusal for that use.
 */
class FakeCloudGate(var refusal: CloudError? = null) : CloudGate {
    val allowed = mutableListOf<AiProviderId>()
    val refusals: MutableMap<CloudUse, CloudError?> = mutableMapOf()
    val uses = mutableListOf<Pair<AiProviderId, CloudUse>>()

    override suspend fun refusal(provider: AiProviderId, counts: Boolean, use: CloudUse): CloudError? =
        if (use in refusals) refusals[use] else refusal

    override suspend fun allow(provider: AiProviderId, use: CloudUse) {
        uses += provider to use
        if (use == CloudUse.GENERAL) allowed += provider
        when {
            use in refusals -> if (refusals[use] == CloudError.NeedsConsent) refusals[use] = null
            refusal == CloudError.NeedsConsent -> refusal = null
        }
    }
}
