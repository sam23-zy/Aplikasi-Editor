package com.frameflow.studio.core.ai.cloud

import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.CloudUse

/** What every cloud request asks before anything is sent. */
interface CloudGate {
    /**
     * Why a request to [provider] for [use] must not be sent now, or null when it may: no key, a
     * key that cannot be read, no consent for that use, or (when the request [counts]) the
     * provider's one monthly limit reached. A [CloudUse.MODEL_LIST] request needs only the key.
     */
    suspend fun refusal(provider: AiProviderId, counts: Boolean, use: CloudUse = CloudUse.GENERAL): CloudError?

    /** The person allowed requests to [provider] for [use] in the consent dialog. */
    suspend fun allow(provider: AiProviderId, use: CloudUse = CloudUse.GENERAL)
}
