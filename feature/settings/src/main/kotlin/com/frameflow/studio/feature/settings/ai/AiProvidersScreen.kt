package com.frameflow.studio.feature.settings.ai

import android.content.ActivityNotFoundException
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfConfirmDialog
import com.frameflow.studio.core.designsystem.component.FfListRow
import com.frameflow.studio.core.designsystem.component.FfSectionHeader
import com.frameflow.studio.core.designsystem.component.FfSnackbarHost
import com.frameflow.studio.core.designsystem.component.FfSpinner
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.CloudRules
import com.frameflow.studio.core.model.ai.CloudUse
import com.frameflow.studio.core.model.ai.GroqModel
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.model.ai.ProviderAccount
import com.frameflow.studio.core.model.ai.keyPageUrl
import com.frameflow.studio.core.ui.cloud.ConsentDialog
import com.frameflow.studio.core.ui.cloud.KeyEntryDialog
import com.frameflow.studio.core.ui.cloud.cloudErrorText
import com.frameflow.studio.feature.settings.ChoiceDialog
import com.frameflow.studio.feature.settings.R
import java.text.NumberFormat
import kotlinx.coroutines.launch

/** What the AI providers page can ask for. */
internal interface AiProvidersActions {
    fun enterKey(provider: AiProviderId)

    fun saveKey(text: String)

    fun cancelKey()

    fun removeKey(provider: AiProviderId)

    fun test(provider: AiProviderId)

    /** An "Allowed to send" switch for [use]: on asks for that use's consent, off takes back only it. */
    fun setAllowed(provider: AiProviderId, use: CloudUse, allowed: Boolean)

    fun allow()

    fun refuse()

    fun setLimit(provider: AiProviderId, limit: Int?)

    fun setGroqModel(model: GroqModel)

    /** "Model for Auto Edit": reads the Gemini key's list and opens the choice. */
    fun chooseAutoEditModel()

    fun setAutoEditModel(name: String)

    fun closeModelChoice()
}

/** Settings › AI providers, bound to its [AiProvidersViewModel]; [focus] as for [AiProvidersContent]. */
@Composable
internal fun AiProvidersScreen(viewModel: AiProvidersViewModel, focus: String?, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.messages.collect { message ->
                val text = when (message) {
                    is AiProvidersMessage.KeySaved -> resources.getString(R.string.ai_providers_key_saved_message, message.provider.displayName)
                    is AiProvidersMessage.KeyRemoved -> resources.getString(R.string.ai_providers_key_removed_message, message.provider.displayName)
                    is AiProvidersMessage.TestPassed -> message.credits
                        ?.let { resources.getString(R.string.ai_providers_test_passed_credits, message.provider.displayName, creditsText(it)) }
                        ?: resources.getString(R.string.ai_providers_test_passed, message.provider.displayName)
                    is AiProvidersMessage.TestFailed -> cloudErrorText(resources, message.error, message.provider)
                    AiProvidersMessage.NotSaved -> resources.getString(R.string.ai_providers_not_saved)
                }
                snackbar.showSnackbar(text)
            }
        }
    }
    val actions = remember(viewModel) {
        object : AiProvidersActions {
            override fun enterKey(provider: AiProviderId) = viewModel.enterKey(provider)

            override fun saveKey(text: String) = viewModel.saveKey(text)

            override fun cancelKey() = viewModel.cancelKey()

            override fun removeKey(provider: AiProviderId) = viewModel.removeKey(provider)

            override fun test(provider: AiProviderId) = viewModel.test(provider)

            override fun setAllowed(provider: AiProviderId, use: CloudUse, allowed: Boolean) =
                if (allowed) viewModel.askToAllow(provider, use) else viewModel.takeBack(provider, use)

            override fun allow() = viewModel.allow()

            override fun refuse() = viewModel.refuse()

            override fun setLimit(provider: AiProviderId, limit: Int?) = viewModel.setLimit(provider, limit)

            override fun setGroqModel(model: GroqModel) = viewModel.setGroqModel(model)

            override fun chooseAutoEditModel() = viewModel.chooseAutoEditModel()

            override fun setAutoEditModel(name: String) = viewModel.setAutoEditModel(name)

            override fun closeModelChoice() = viewModel.closeModelChoice()
        }
    }
    Box(Modifier.fillMaxSize()) {
        AiProvidersContent(state, actions, onBack, snackbar = snackbar, focus = focus)
        FfSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars))
    }
}

/** The choice dialog that is open, for one provider. */
private sealed interface ProviderChoice {
    data class Limit(val provider: AiProviderId) : ProviderChoice

    data object GroqModelChoice : ProviderChoice

    data class Remove(val provider: AiProviderId) : ProviderChoice
}

/**
 * The providers, each with its key, limits and uses. With [focus], the name of an [AiProviderId],
 * the list opens at that provider's section, once, as it is first drawn (Auto Edit's Connect
 * Gemini opens it at Gemini's key); a name that is no provider's opens it at the top.
 */
@Composable
internal fun AiProvidersContent(
    state: AiProvidersUiState,
    actions: AiProvidersActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbar: SnackbarHostState? = null,
    focus: String? = null,
) {
    val spacing = FrameflowTheme.spacing
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val noBrowser = stringResource(R.string.settings_no_browser)
    var choice by remember { mutableStateOf<ProviderChoice?>(null) }
    Column(
        modifier
            .fillMaxSize()
            .background(FrameflowTheme.colors.canvas)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
    ) {
        FfTopBar(title = stringResource(R.string.ai_providers_title), onBack = onBack)
        if (state.rows.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { FfSpinner(size = 28.dp) }
            return@Column
        }
        val list = rememberLazyListState()
        var focused by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (focused) return@LaunchedEffect
            focused = true
            val row = state.rows.indexOfFirst { it.provider.name == focus }
            // The providers follow the note, the list's first item.
            if (row >= 0) list.scrollToItem(row + 1)
        }
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = spacing.xxl)) {
            item(key = "note") {
                Text(
                    text = stringResource(R.string.ai_providers_note),
                    modifier = Modifier.padding(horizontal = spacing.screen, vertical = spacing.sm),
                    style = FrameflowTheme.typography.body,
                    color = FrameflowTheme.colors.textSecondary,
                )
            }
            items(state.rows, key = { it.provider.name }) { row ->
                ProviderSection(
                    row = row,
                    groqModel = state.groqModel,
                    autoEdit = AutoEditModelRow(state.autoEditModel, state.loadingModels, state.modelsError),
                    testing = state.testing == row.provider,
                    actions = actions,
                    onChoose = { choice = it },
                    onGetKey = {
                        try {
                            uriHandler.openUri(row.provider.keyPageUrl)
                        } catch (_: IllegalArgumentException) {
                            scope.launch { snackbar?.showSnackbar(noBrowser) }
                        } catch (_: ActivityNotFoundException) {
                            scope.launch { snackbar?.showSnackbar(noBrowser) }
                        }
                    },
                )
            }
        }
    }
    state.entering?.let { provider ->
        KeyEntryDialog(provider, refused = state.keyRefused, onSave = actions::saveKey, onCancel = actions::cancelKey)
    }
    state.asking?.let { provider ->
        ConsentDialog(provider, use = state.askingUse, onAllow = actions::allow, onCancel = actions::refuse)
    }
    state.modelChoice?.let { models ->
        ChoiceDialog(
            title = stringResource(R.string.ai_providers_model_auto_edit),
            options = models,
            selected = models.firstOrNull { it.displayName == state.autoEditModel },
            label = { it.displayName },
            onSelect = { actions.setAutoEditModel(it.name) },
            onDismiss = actions::closeModelChoice,
        )
    }
    when (val open = choice) {
        is ProviderChoice.Limit -> ChoiceDialog(
            title = stringResource(R.string.ai_providers_limit),
            options = CloudRules.MONTHLY_LIMITS,
            selected = state.rows.firstOrNull { it.provider == open.provider }?.account?.limit,
            label = { limitText(it) },
            onSelect = {
                choice = null
                actions.setLimit(open.provider, it)
            },
            onDismiss = { choice = null },
        )
        ProviderChoice.GroqModelChoice -> ChoiceDialog(
            title = stringResource(R.string.ai_providers_model),
            options = GroqModel.entries,
            selected = state.groqModel,
            label = { modelText(it) },
            onSelect = {
                choice = null
                actions.setGroqModel(it)
            },
            onDismiss = { choice = null },
        )
        is ProviderChoice.Remove -> FfConfirmDialog(
            title = stringResource(R.string.ai_providers_remove_title, open.provider.displayName),
            message = stringResource(R.string.ai_providers_remove_message, open.provider.displayName),
            confirmLabel = stringResource(R.string.ai_providers_remove_confirm),
            dismissLabel = stringResource(R.string.settings_cancel),
            onConfirm = {
                choice = null
                actions.removeKey(open.provider)
            },
            onDismiss = { choice = null },
            destructive = true,
        )
        null -> Unit
    }
}

/** What the "Model for Auto Edit" row shows: the model's name, the list being read, or why it failed. */
private data class AutoEditModelRow(val name: String?, val loading: Boolean, val error: CloudError?)

@Composable
private fun ProviderSection(
    row: ProviderRow,
    groqModel: GroqModel,
    autoEdit: AutoEditModelRow,
    testing: Boolean,
    actions: AiProvidersActions,
    onChoose: (ProviderChoice) -> Unit,
    onGetKey: () -> Unit,
) {
    val provider = row.provider
    val account = row.account
    val spacing = FrameflowTheme.spacing
    Column {
        FfSectionHeader(provider.displayName)
        Text(
            text = stringResource(powersOf(provider)),
            modifier = Modifier.padding(horizontal = spacing.screen),
            style = FrameflowTheme.typography.body,
            color = FrameflowTheme.colors.textSecondary,
        )
        FfListRow(
            title = stringResource(R.string.ai_providers_key),
            subtitle = stringResource(keyStateText(account.key)),
        )
        FfListRow(
            title = stringResource(R.string.ai_providers_limit),
            modifier = Modifier.testTag("limit_${provider.name}"),
            subtitle = usageText(account),
            trailing = { TrailingValue(limitText(account.limit)) },
            onClick = { onChoose(ProviderChoice.Limit(provider)) },
        )
        if (provider == AiProviderId.GROQ) {
            FfListRow(
                title = stringResource(R.string.ai_providers_model),
                modifier = Modifier.testTag("model_${provider.name}"),
                subtitle = modelText(groqModel),
                onClick = { onChoose(ProviderChoice.GroqModelChoice) },
            )
        }
        if (provider == AiProviderId.GEMINI) {
            AllowedRow(
                tag = "allowed_${provider.name}",
                allowed = account.allowed,
                use = stringResource(R.string.ai_providers_allowed_key_test),
                onChange = { actions.setAllowed(provider, CloudUse.GENERAL, it) },
            )
            AllowedRow(
                tag = "allowed_${provider.name}_AUTO_EDIT",
                allowed = account.autoEditAllowed,
                use = stringResource(R.string.ai_providers_allowed_auto_edit),
                onChange = { actions.setAllowed(provider, CloudUse.AUTO_EDIT, it) },
            )
            if (account.key == KeyState.SAVED) {
                FfListRow(
                    title = stringResource(R.string.ai_providers_model_auto_edit),
                    modifier = Modifier.testTag("model_auto_edit_${provider.name}"),
                    subtitle = when {
                        autoEdit.error != null -> cloudErrorText(autoEdit.error, provider)
                        else -> autoEdit.name ?: stringResource(R.string.ai_providers_model_auto_edit_later)
                    },
                    trailing = if (autoEdit.loading) {
                        { FfSpinner(size = 20.dp) }
                    } else {
                        null
                    },
                    titleMaxLines = 2,
                    onClick = if (autoEdit.loading) null else actions::chooseAutoEditModel,
                )
            }
        } else {
            AllowedRow(
                tag = "allowed_${provider.name}",
                allowed = account.allowed,
                use = null,
                onChange = { actions.setAllowed(provider, CloudUse.GENERAL, it) },
            )
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = spacing.screen, vertical = spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            FfButton(
                text = stringResource(if (account.key == KeyState.SAVED) R.string.ai_providers_change_key else R.string.ai_providers_enter_key),
                onClick = { actions.enterKey(provider) },
                modifier = Modifier.testTag("enter_key_${provider.name}"),
                style = FfButtonStyle.Secondary,
                compact = true,
            )
            if (account.key == KeyState.SAVED) {
                FfButton(
                    text = stringResource(if (testing) R.string.ai_providers_testing else R.string.ai_providers_test),
                    onClick = { actions.test(provider) },
                    modifier = Modifier.testTag("test_${provider.name}"),
                    style = FfButtonStyle.Secondary,
                    enabled = !testing,
                    compact = true,
                )
            }
            if (account.key != KeyState.NOT_SET) {
                FfButton(
                    text = stringResource(R.string.ai_providers_remove_key),
                    onClick = { onChoose(ProviderChoice.Remove(provider)) },
                    modifier = Modifier.testTag("remove_${provider.name}"),
                    style = FfButtonStyle.Ghost,
                    compact = true,
                )
            }
            FfButton(
                text = stringResource(R.string.ai_providers_get_key),
                onClick = onGetKey,
                modifier = Modifier.testTag("get_key_${provider.name}"),
                style = FfButtonStyle.Ghost,
                compact = true,
            )
        }
    }
}

/** An "Allowed to send" switch, for [use] when the provider has more than one. */
@Composable
private fun AllowedRow(tag: String, allowed: Boolean, use: String?, onChange: (Boolean) -> Unit) {
    val colors = FrameflowTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = allowed, role = Role.Switch, onValueChange = onChange)
            .testTag(tag)
            .heightIn(min = 56.dp)
            .padding(horizontal = FrameflowTheme.spacing.screen, vertical = FrameflowTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.ai_providers_allowed),
                style = FrameflowTheme.typography.body,
                color = colors.textPrimary,
            )
            if (use != null) {
                Text(text = use, style = FrameflowTheme.typography.bodySmall, color = colors.textSecondary)
            }
        }
        Switch(
            checked = allowed,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.textSecondary,
                uncheckedTrackColor = colors.surface3,
                uncheckedBorderColor = colors.hairline,
            ),
        )
    }
}

@Composable
private fun TrailingValue(text: String) {
    Text(text, style = FrameflowTheme.typography.body, color = FrameflowTheme.colors.textSecondary)
}

private fun powersOf(provider: AiProviderId): Int = when (provider) {
    AiProviderId.GROQ -> R.string.ai_providers_groq_powers
    AiProviderId.STABILITY -> R.string.ai_providers_stability_powers
    AiProviderId.GEMINI -> R.string.ai_providers_gemini_powers
}

private fun keyStateText(state: KeyState): Int = when (state) {
    KeyState.NOT_SET -> R.string.ai_providers_key_not_set
    KeyState.SAVED -> R.string.ai_providers_key_saved
    KeyState.ENTER_AGAIN -> R.string.ai_providers_key_enter_again
}

@Composable
private fun usageText(account: ProviderAccount): String = account.limit
    ?.let { pluralStringResource(R.plurals.ai_providers_usage_of, it, account.usedThisMonth, it) }
    ?: pluralStringResource(R.plurals.ai_providers_usage, account.usedThisMonth, account.usedThisMonth)

@Composable
private fun limitText(limit: Int?): String = limit?.toString() ?: stringResource(R.string.ai_providers_limit_off)

@Composable
private fun modelText(model: GroqModel): String = stringResource(
    when (model) {
        GroqModel.TURBO -> R.string.ai_providers_model_turbo
        GroqModel.LARGE -> R.string.ai_providers_model_large
    },
)

/** Credits as the account shows them: up to two decimals, in the phone's own number format. */
private fun creditsText(credits: Double): String = NumberFormat.getNumberInstance().apply { maximumFractionDigits = 2 }.format(credits)
