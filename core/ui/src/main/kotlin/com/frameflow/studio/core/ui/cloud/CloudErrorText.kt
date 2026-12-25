package com.frameflow.studio.core.ui.cloud

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.ui.R

/** What went wrong with a request to [provider], in the person's words. */
@Composable
fun cloudErrorText(error: CloudError, provider: AiProviderId): String = cloudErrorText(LocalResources.current, error, provider)

/** The same words outside composition, e.g. for a snackbar. */
fun cloudErrorText(resources: Resources, error: CloudError, provider: AiProviderId): String {
    val name = provider.displayName
    return when (error) {
        CloudError.NoInternet -> resources.getString(R.string.cloud_error_no_internet)
        CloudError.TimedOut -> resources.getString(R.string.cloud_error_timed_out, name)
        CloudError.KeyRejected -> resources.getString(R.string.cloud_error_key_rejected, name)
        CloudError.NoCredits -> resources.getString(R.string.cloud_error_no_credits, name)
        is CloudError.TooManyRequests -> error.retryAfterSeconds
            ?.let { resources.getString(R.string.cloud_error_too_many_requests_in, it) }
            ?: resources.getString(R.string.cloud_error_too_many_requests)
        CloudError.ContentFiltered -> resources.getString(R.string.cloud_error_content_filtered, name)
        CloudError.TooLarge -> resources.getString(R.string.cloud_error_too_large, name)
        is CloudError.ProviderMessage -> resources.getString(R.string.cloud_error_provider_message, name, error.text)
        CloudError.ProviderTrouble -> resources.getString(R.string.cloud_error_provider_trouble, name)
        CloudError.UnexpectedAnswer -> resources.getString(R.string.cloud_error_unexpected_answer, name)
        CloudError.NoKey -> resources.getString(R.string.cloud_error_no_key, name)
        CloudError.EnterKeyAgain -> resources.getString(R.string.cloud_error_enter_key_again, name)
        CloudError.NeedsConsent -> resources.getString(R.string.cloud_error_needs_consent, name)
        is CloudError.LimitReached -> resources.getQuantityString(R.plurals.cloud_error_limit_reached, error.limit, name, error.limit)
        CloudError.Unreadable -> resources.getString(R.string.cloud_error_unreadable)
        CloudError.NotEnoughMemory -> resources.getString(R.string.cloud_error_not_enough_memory)
        CloudError.NoSpace -> resources.getString(R.string.cloud_error_no_space)
    }
}
