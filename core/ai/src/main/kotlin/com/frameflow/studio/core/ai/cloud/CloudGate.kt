package com.frameflow.studio.core.ai.cloud

import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError

/** What every cloud request asks before anything is sent. */
interface CloudGate {
    /**
     * Why a request to [provider] must not be sent now, or null when it may: no key, a key that
     * cannot be read, no consent, or (when the request [counts]) the monthly limit reached.
     */
    suspend fun refusal(provider: AiProviderId, counts: Boolean): CloudError?

    /** The person allowed requests to [provider] in the consent dialog. */
    suspend fun allow(provider: AiProviderId)
}
