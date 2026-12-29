package com.frameflow.studio.feature.editor.photo

import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.photo.PhotoGeometry
import com.frameflow.studio.core.media.photo.PhotoPreview
import com.frameflow.studio.core.media.photo.PhotoSpec
import com.frameflow.studio.core.ui.TestTags
import com.frameflow.studio.feature.editor.R

/**
 * [spec] as edited, drawn by [preview] on a see-through `TextureView`, so the canvas colour
 * shows around the photo. Pinch, drag and double tap zoom it, up to five times. [before] draws
 * the photo as it was taken. [overlay] draws over it, given where the whole frame lies.
 */
@Composable
internal fun PhotoCanvas(
    spec: PhotoSpec,
    preview: PhotoPreview?,
    before: Boolean,
    modifier: Modifier = Modifier,
    overlay: @Composable BoxScope.(frame: Rect) -> Unit = {},
) {
    val inset = with(LocalDensity.current) { FrameflowTheme.spacing.md.toPx() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    // Kept when the screen turns; a new crop or turn starts again from the whole photo.
    var zoom by rememberSaveable(spec.base.uri, spec.transform, stateSaver = ZoomSaver) { mutableStateOf(PhotoZoom()) }
    val frameSize = remember(spec.base, spec.transform) { PhotoGeometry.croppedSize(spec.base, spec.transform) }
    val fitted = fittedFrame(frameSize.width.toFloat() / frameSize.height, size.width.toFloat(), size.height.toFloat(), inset)
    val displayed = zoom.displayed(fitted)

    if (preview != null && !fitted.isEmpty) {
        val view = viewOf(displayed, size.width.toFloat(), size.height.toFloat())
        LaunchedEffect(preview, spec, view, before) {
            preview.render(spec, RectF(view.left, view.top, view.right, view.bottom), before)
        }
    }

    val description = stringResource(R.string.editor_photo_description)
    Box(
        modifier
            .testTag(TestTags.PHOTO_CANVAS)
            .clipToBounds()
            .onSizeChanged { size = it }
            .pointerInput(fitted) {
                detectTransformGestures { centroid, pan, gestureZoom, _ ->
                    zoom = zoom.zoomedBy(gestureZoom, centroid, fitted).pannedBy(pan, fitted)
                }
            }
            .pointerInput(fitted) { detectTapGestures(onDoubleTap = { zoom = zoom.toggled(it, fitted) }) }
            .semantics { contentDescription = description },
    ) {
        if (preview != null) {
            // A new preview needs a new surface: the old one's listener speaks to the old preview.
            key(preview) {
                AndroidView(
                    factory = { context ->
                        TextureView(context).apply {
                            isOpaque = false
                            surfaceTextureListener = PreviewSurfaceListener(preview)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (!fitted.isEmpty) overlay(displayed)
    }
}

/** Hands the `TextureView`'s surface to [preview], which releases it when done with it. */
private class PreviewSurfaceListener(private val preview: PhotoPreview) : TextureView.SurfaceTextureListener {
    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) = preview.attach(surface, width, height)

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = preview.resize(width, height)

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        preview.detach()
        // The preview's GL thread may still be drawing into it: the preview releases it after.
        return false
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
}

private val ZoomSaver = listSaver<PhotoZoom, Float>(
    save = { listOf(it.scale, it.centerX, it.centerY) },
    restore = { PhotoZoom(it[0], it[1], it[2]) },
)
