package com.frameflow.studio.feature.aistudio.generate

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.frameflow.studio.core.ai.cloud.CloudJobState
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.component.FfSnackbarHost
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.ImageAspect
import com.frameflow.studio.core.model.ai.ImageStyle
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.ui.cloud.AddKeyLine
import com.frameflow.studio.core.ui.cloud.ConsentDialog
import com.frameflow.studio.core.ui.cloud.cloudErrorText
import com.frameflow.studio.core.ui.report.ReportButton
import com.frameflow.studio.core.ui.report.ReportSubject
import com.frameflow.studio.feature.aistudio.R
import java.io.File
import kotlinx.coroutines.launch
import com.frameflow.studio.core.ui.R as CoreUiR

/** What the Image generation screen asks for. */
internal interface ImageActions {
    fun setPrompt(text: String)

    fun setAspect(aspect: ImageAspect)

    fun setNegative(text: String)

    fun setStyle(style: ImageStyle?)

    fun make()

    fun allow()

    fun refuse()

    fun cancel()

    fun save()

    fun openAsProject()

    fun discard()

    fun openAiProviders()
}

/**
 * Image generation, bound to its [ImageViewModel]: a picture from words, saved into
 * Pictures/FRAMEFLOW or opened as a photo project with [onOpenProject]. [onOpenAiProviders] opens
 * Settings › AI providers, for a Stability AI key.
 */
@Composable
internal fun ImageScreen(viewModel: ImageViewModel, onBack: () -> Unit, onOpenProject: (String) -> Unit, onOpenAiProviders: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val openProject by rememberUpdatedState(onOpenProject)
    val openProviders by rememberUpdatedState(onOpenAiProviders)

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            val text = when (message) {
                GenerateMessage.Saved -> resources.getString(R.string.image_saved)
                GenerateMessage.SaveFailed -> resources.getString(R.string.image_save_failed)
                is GenerateMessage.Stopped -> resources.getString(CoreUiR.string.cloud_stopped, message.provider.displayName)
                is GenerateMessage.Failed -> cloudErrorText(resources, message.error, message.provider)
                is GenerateMessage.OpenProject -> {
                    openProject(message.projectId)
                    null
                }
                // Pictures are not made by a model chosen from a list.
                GenerateMessage.NoModel -> null
            }
            if (text != null) snackbar.showSnackbar(text)
        }
    }

    val withStorage = rememberStorageAccess(
        onRefused = { scope.launch { snackbar.showSnackbar(resources.getString(R.string.image_storage_needed)) } },
    )
    val actions = remember(viewModel, withStorage) {
        object : ImageActions {
            override fun setPrompt(text: String) = viewModel.setPrompt(text)

            override fun setAspect(aspect: ImageAspect) = viewModel.setAspect(aspect)

            override fun setNegative(text: String) = viewModel.setNegative(text)

            override fun setStyle(style: ImageStyle?) = viewModel.setStyle(style)

            override fun make() = viewModel.make()

            override fun allow() = viewModel.allow()

            override fun refuse() = viewModel.refuse()

            override fun cancel() = viewModel.cancel()

            override fun save() = withStorage { viewModel.save() }

            override fun openAsProject() = withStorage { viewModel.openAsProject() }

            override fun discard() = viewModel.discard()

            override fun openAiProviders() = openProviders()
        }
    }
    ImageContent(state, actions, onBack = onBack, snackbar = snackbar)
}

/**
 * The words, the shape (1:1, 16:9, 9:16, 4:5, 3:2 or 2:3), the style and what to leave out, then
 * Make image; while the picture is made, how long it has taken and Cancel; once it is made, the
 * picture with Save to Pictures, Open as project and Discard.
 */
@Composable
internal fun ImageContent(
    state: ImageUiState,
    actions: ImageActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    val spacing = FrameflowTheme.spacing
    val colors = FrameflowTheme.colors
    var choosingStyle by rememberSaveable { mutableStateOf(false) }
    Box(
        modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        Column(Modifier.fillMaxSize()) {
            FfTopBar(title = stringResource(R.string.ai_feature_image_generation), onBack = onBack)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = spacing.screen, vertical = spacing.lg),
                verticalArrangement = Arrangement.spacedBy(spacing.lg),
            ) {
                PromptField(
                    value = state.prompt,
                    onValueChange = actions::setPrompt,
                    label = stringResource(R.string.image_prompt),
                    tag = "image_prompt",
                )
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    Text(stringResource(R.string.image_shape), style = FrameflowTheme.typography.sectionLabel, color = colors.textSecondary)
                    Row(
                        Modifier
                            .selectableGroup()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        for (aspect in ImageAspect.entries) {
                            FfChip(text = aspect.ratio, selected = state.aspect == aspect, onClick = { actions.setAspect(aspect) })
                        }
                    }
                }
                ChoiceRow(
                    title = stringResource(R.string.image_style),
                    value = styleName(state.style),
                    onClick = { choosingStyle = true },
                )
                PromptField(
                    value = state.negative,
                    onValueChange = actions::setNegative,
                    label = stringResource(R.string.image_leave_out),
                    tag = "image_negative",
                    minLines = 1,
                    maxLines = 3,
                    counted = false,
                )
                Text(
                    text = stringResource(CoreUiR.string.cloud_uses, AiProviderId.STABILITY.displayName),
                    style = FrameflowTheme.typography.caption,
                    color = colors.textSecondary,
                )
                if (state.key != KeyState.SAVED) {
                    AddKeyLine(AiProviderId.STABILITY, onOpenAiProviders = actions::openAiProviders, state = state.key, inset = false)
                }
                val job = state.job
                val result = job?.result
                when {
                    job != null && job.state is CloudJobState.Running -> RunningRow(job, onCancel = actions::cancel)
                    job != null && result != null -> ImageResult(job.title, result.file, state.saving, actions, state.report)
                    else -> FfButton(
                        text = stringResource(R.string.image_make),
                        onClick = actions::make,
                        modifier = Modifier.fillMaxWidth(),
                        icon = FfIcons.ImageGeneration,
                        enabled = state.canMake,
                    )
                }
                Text(
                    text = stringResource(R.string.image_where),
                    style = FrameflowTheme.typography.caption,
                    color = colors.textTertiary,
                )
            }
        }
        FfSnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding(),
        )
    }
    if (state.consent) ConsentDialog(AiProviderId.STABILITY, onAllow = actions::allow, onCancel = actions::refuse)
    if (choosingStyle) {
        GenerateChoiceDialog(
            title = stringResource(R.string.image_style),
            options = STYLES,
            selected = state.style,
            label = { styleName(it) },
            onSelect = { style ->
                choosingStyle = false
                actions.setStyle(style)
            },
            onDismiss = { choosingStyle = false },
        )
    }
}

/** The picture made, the words it was made from, what can be done with it, which waits while a save runs, and Report. */
@Composable
private fun ImageResult(title: String, file: File, saving: Boolean, actions: ImageActions, report: ReportSubject?) {
    val spacing = FrameflowTheme.spacing
    val colors = FrameflowTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
        AsyncImage(
            model = file,
            contentDescription = stringResource(R.string.image_result),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 480.dp)
                .clip(FrameflowTheme.shapes.medium)
                .background(colors.surface1),
            contentScale = ContentScale.Fit,
        )
        if (title.isNotBlank()) {
            Text(title, style = FrameflowTheme.typography.caption, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        FfButton(
            text = stringResource(if (saving) R.string.generate_saving else R.string.image_save),
            onClick = actions::save,
            modifier = Modifier.fillMaxWidth(),
            icon = FfIcons.Download,
            enabled = !saving,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            FfButton(
                text = stringResource(R.string.generate_open_project),
                onClick = actions::openAsProject,
                modifier = Modifier.weight(1f),
                style = FfButtonStyle.Secondary,
                enabled = !saving,
            )
            FfButton(
                text = stringResource(R.string.generate_discard),
                onClick = actions::discard,
                modifier = Modifier.weight(1f),
                style = FfButtonStyle.Ghost,
                enabled = !saving,
            )
        }
        if (report != null) ReportButton(report)
    }
}

/** None, then Stability's eleven style presets. */
private val STYLES: List<ImageStyle?> = listOf(null) + ImageStyle.entries

@Composable
private fun styleName(style: ImageStyle?): String = stringResource(
    when (style) {
        null -> R.string.image_style_none
        ImageStyle.PHOTOGRAPHIC -> R.string.image_style_photographic
        ImageStyle.CINEMATIC -> R.string.image_style_cinematic
        ImageStyle.DIGITAL_ART -> R.string.image_style_digital_art
        ImageStyle.ANIME -> R.string.image_style_anime
        ImageStyle.COMIC_BOOK -> R.string.image_style_comic_book
        ImageStyle.FANTASY_ART -> R.string.image_style_fantasy_art
        ImageStyle.ANALOG_FILM -> R.string.image_style_analog_film
        ImageStyle.NEON_PUNK -> R.string.image_style_neon_punk
        ImageStyle.THREE_D_MODEL -> R.string.image_style_three_d_model
        ImageStyle.PIXEL_ART -> R.string.image_style_pixel_art
        ImageStyle.LINE_ART -> R.string.image_style_line_art
    },
)
