package com.frameflow.studio.feature.aistudio.generate

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameflow.studio.core.ai.cloud.CloudJobState
import com.frameflow.studio.core.ai.cloud.VeoModel
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.component.FfSnackbarHost
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudRules
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.model.ai.VideoAspect
import com.frameflow.studio.core.ui.MediaThumbnail
import com.frameflow.studio.core.ui.cloud.AddKeyLine
import com.frameflow.studio.core.ui.cloud.ConsentDialog
import com.frameflow.studio.core.ui.cloud.cloudErrorText
import com.frameflow.studio.core.ui.report.ReportButton
import com.frameflow.studio.core.ui.report.ReportSubject
import com.frameflow.studio.feature.aistudio.R
import java.io.File
import kotlinx.coroutines.launch
import com.frameflow.studio.core.ui.R as CoreUiR

/** What the Photo to video and Video generation screen asks for. */
internal interface VideoActions {
    fun setPrompt(text: String)

    /** Opens the system photo picker; the photo chosen comes back to the view model. */
    fun pickPhoto()

    fun setAspect(aspect: VideoAspect)

    fun setSeconds(seconds: Int)

    fun openModels()

    fun closeModels()

    fun chooseModel(model: VeoModel?)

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
 * Photo to video or Video generation, bound to its [VideoViewModel]: a clip made by Veo, saved into
 * Movies/FRAMEFLOW or opened as a video project with [onOpenProject]. [onOpenAiProviders] opens
 * Settings › AI providers, for a Gemini API key.
 */
@Composable
internal fun VideoScreen(viewModel: VideoViewModel, onBack: () -> Unit, onOpenProject: (String) -> Unit, onOpenAiProviders: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val openProject by rememberUpdatedState(onOpenProject)
    val openProviders by rememberUpdatedState(onOpenAiProviders)

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            val text = when (message) {
                GenerateMessage.Saved -> resources.getString(R.string.video_saved)
                GenerateMessage.SaveFailed -> resources.getString(R.string.video_save_failed)
                is GenerateMessage.Stopped -> resources.getString(CoreUiR.string.cloud_stopped, message.provider.displayName)
                is GenerateMessage.Failed -> cloudErrorText(resources, message.error, message.provider)
                GenerateMessage.NoModel -> resources.getString(R.string.video_no_model)
                is GenerateMessage.OpenProject -> {
                    openProject(message.projectId)
                    null
                }
            }
            if (text != null) snackbar.showSnackbar(text)
        }
    }

    val photoPicker = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> viewModel.choosePhoto(uri?.toString()) }
    val withStorage = rememberStorageAccess(
        onRefused = { scope.launch { snackbar.showSnackbar(resources.getString(R.string.video_storage_needed)) } },
    )
    val actions = remember(viewModel, withStorage, photoPicker) {
        object : VideoActions {
            override fun setPrompt(text: String) = viewModel.setPrompt(text)

            override fun pickPhoto() = photoPicker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))

            override fun setAspect(aspect: VideoAspect) = viewModel.setAspect(aspect)

            override fun setSeconds(seconds: Int) = viewModel.setSeconds(seconds)

            override fun openModels() = viewModel.openModels()

            override fun closeModels() = viewModel.closeModels()

            override fun chooseModel(model: VeoModel?) = viewModel.chooseModel(model)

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
    VideoContent(state, actions, onBack = onBack, snackbar = snackbar)
}

/**
 * For Photo to video, the photo first; then the words, the shape (16:9 or 9:16), the length (4, 6
 * or 8 seconds) and the model, then Make video; while the video is made, how long it has taken and
 * Cancel; once it is made, its first frame with Save to Movies, Open as project and Discard.
 */
@Composable
internal fun VideoContent(
    state: VideoUiState,
    actions: VideoActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    val spacing = FrameflowTheme.spacing
    val colors = FrameflowTheme.colors
    Box(
        modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        Column(Modifier.fillMaxSize()) {
            FfTopBar(
                title = stringResource(if (state.fromPhoto) R.string.ai_feature_photo_to_video else R.string.ai_feature_video_generation),
                onBack = onBack,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = spacing.screen, vertical = spacing.lg),
                verticalArrangement = Arrangement.spacedBy(spacing.lg),
            ) {
                if (state.fromPhoto) PhotoPart(state.photoUri, actions)
                PromptField(
                    value = state.prompt,
                    onValueChange = actions::setPrompt,
                    label = stringResource(if (state.fromPhoto) R.string.video_prompt_photo else R.string.video_prompt),
                    tag = "video_prompt",
                )
                Choices(stringResource(R.string.video_shape)) {
                    for (aspect in VideoAspect.entries) {
                        FfChip(text = aspect.ratio, selected = state.aspect == aspect, onClick = { actions.setAspect(aspect) })
                    }
                }
                Choices(stringResource(R.string.video_length)) {
                    for (seconds in CloudRules.VIDEO_SECONDS) {
                        FfChip(
                            text = stringResource(R.string.video_seconds, seconds),
                            selected = state.seconds == seconds,
                            onClick = { actions.setSeconds(seconds) },
                        )
                    }
                }
                ChoiceRow(
                    title = stringResource(R.string.video_model),
                    value = modelText(state),
                    onClick = actions::openModels,
                    enabled = state.key == KeyState.SAVED && !state.loadingModels,
                )
                Text(
                    text = stringResource(CoreUiR.string.cloud_uses, AiProviderId.GEMINI.displayName),
                    style = FrameflowTheme.typography.caption,
                    color = colors.textSecondary,
                )
                if (state.key != KeyState.SAVED) {
                    AddKeyLine(AiProviderId.GEMINI, onOpenAiProviders = actions::openAiProviders, state = state.key, inset = false)
                }
                val job = state.job
                val result = job?.result
                when {
                    job != null && job.state is CloudJobState.Running -> RunningRow(job, onCancel = actions::cancel)
                    job != null && result != null -> VideoResult(job.title, result.file, state.saving, actions, state.report)
                    else -> FfButton(
                        text = stringResource(if (state.starting) R.string.video_starting else R.string.video_make),
                        onClick = actions::make,
                        modifier = Modifier.fillMaxWidth(),
                        icon = if (state.fromPhoto) FfIcons.PhotoToVideo else FfIcons.VideoGeneration,
                        enabled = state.canMake,
                    )
                }
                Text(
                    text = stringResource(R.string.video_time),
                    style = FrameflowTheme.typography.caption,
                    color = colors.textTertiary,
                )
                Text(
                    text = stringResource(R.string.video_where),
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
    if (state.consent) ConsentDialog(AiProviderId.GEMINI, onAllow = actions::allow, onCancel = actions::refuse)
    if (state.pickingModel) {
        val newest = state.newest
        val newestName = newest?.let { stringResource(R.string.video_newest_named, it.displayName) } ?: stringResource(R.string.video_newest)
        GenerateChoiceDialog(
            title = stringResource(R.string.video_model),
            options = listOf<VeoModel?>(null) + state.models,
            selected = state.models.firstOrNull { it.name == state.choice },
            label = { model -> model?.displayName ?: newestName },
            onSelect = actions::chooseModel,
            onDismiss = actions::closeModels,
        )
    }
}

/** The photo the video starts from, or a button to choose one. */
@Composable
private fun PhotoPart(photoUri: String?, actions: VideoActions) {
    val spacing = FrameflowTheme.spacing
    val colors = FrameflowTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        Text(stringResource(R.string.video_photo), style = FrameflowTheme.typography.sectionLabel, color = colors.textSecondary)
        if (photoUri == null) {
            FfButton(
                text = stringResource(R.string.video_photo_choose),
                onClick = actions::pickPhoto,
                modifier = Modifier.fillMaxWidth(),
                style = FfButtonStyle.Secondary,
                icon = FfIcons.NewPhoto,
            )
        } else {
            val description = stringResource(R.string.video_photo_chosen)
            MediaThumbnail(
                uri = photoUri,
                kind = MediaKind.IMAGE,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(PHOTO_HEIGHT)
                    .clip(FrameflowTheme.shapes.medium)
                    .semantics { contentDescription = description },
                sizePx = PREVIEW_SIZE_PX,
                contentScale = ContentScale.Fit,
            )
            FfButton(
                text = stringResource(R.string.video_photo_change),
                onClick = actions::pickPhoto,
                modifier = Modifier.fillMaxWidth(),
                style = FfButtonStyle.Ghost,
            )
        }
    }
}

/** A titled row of chips, one of which is chosen. */
@Composable
private fun Choices(title: String, chips: @Composable () -> Unit) {
    val spacing = FrameflowTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        Text(title, style = FrameflowTheme.typography.sectionLabel, color = FrameflowTheme.colors.textSecondary)
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(spacing.sm)) { chips() }
    }
}

/** The model row's value: the list being read, the model picked, or the newest (named once the list is read). */
@Composable
private fun modelText(state: VideoUiState): String {
    if (state.loadingModels) return stringResource(R.string.video_models_loading)
    val choice = state.choice
    if (choice != null) return state.modelName(choice)
    val newest = state.newest ?: return stringResource(R.string.video_newest)
    return stringResource(R.string.video_newest_named, newest.displayName)
}

/**
 * The video made, by its first frame, the words it was made from, what can be done with it, which
 * waits while a save runs, and Report.
 */
@Composable
private fun VideoResult(title: String, file: File, saving: Boolean, actions: VideoActions, report: ReportSubject?) {
    val spacing = FrameflowTheme.spacing
    val colors = FrameflowTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
        val description = stringResource(R.string.video_result)
        MediaThumbnail(
            uri = file.toURI().toString(),
            kind = MediaKind.VIDEO,
            modifier = Modifier
                .fillMaxWidth()
                .height(RESULT_HEIGHT)
                .clip(FrameflowTheme.shapes.medium)
                .semantics { contentDescription = description },
            sizePx = PREVIEW_SIZE_PX,
            contentScale = ContentScale.Fit,
        )
        if (title.isNotBlank()) {
            Text(title, style = FrameflowTheme.typography.caption, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        FfButton(
            text = stringResource(if (saving) R.string.generate_saving else R.string.video_save),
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

private const val PREVIEW_SIZE_PX = 720
private val PHOTO_HEIGHT = 200.dp
private val RESULT_HEIGHT = 240.dp
