package com.frameflow.studio.core.media.art

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.graphics.createBitmap
import com.frameflow.studio.core.model.ArtSize

/** The numbered picture a template shows in a slot before the person's media fills it. */
internal object PlaceholderArt {
    fun draw(slot: Int, size: ArtSize): Bitmap {
        val bitmap = createBitmap(size.width, size.height)
        PlaceholderDrawing.draw(Canvas(bitmap), slot, size.width, size.height)
        return bitmap
    }
}
