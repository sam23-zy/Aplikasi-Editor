package com.frameflow.studio.core.testing

import android.graphics.RectF
import android.graphics.SurfaceTexture
import com.frameflow.studio.core.media.photo.PhotoPreview
import com.frameflow.studio.core.media.photo.PhotoSpec

/** A photo preview that draws nothing and records what it was asked to draw. */
class FakePhotoPreview : PhotoPreview {
    data class Render(val spec: PhotoSpec?, val view: RectF, val before: Boolean)

    val renders = mutableListOf<Render>()
    var attached = false
        private set
    var released = false
        private set

    override fun attach(surface: SurfaceTexture, width: Int, height: Int) {
        attached = true
    }

    override fun resize(width: Int, height: Int) = Unit

    override fun detach() {
        attached = false
    }

    override fun render(spec: PhotoSpec?, view: RectF, before: Boolean) {
        renders += Render(spec, RectF(view), before)
    }

    override fun release() {
        released = true
    }
}
