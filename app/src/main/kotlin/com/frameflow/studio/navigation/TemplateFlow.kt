package com.frameflow.studio.navigation

import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import com.frameflow.studio.feature.autoedit.navigation.SlotPick
import com.frameflow.studio.feature.autoedit.navigation.TEMPLATE_SLOT_RESULT
import com.frameflow.studio.feature.autoedit.navigation.TemplateResultRoute
import com.frameflow.studio.feature.autoedit.navigation.TemplateRoute
import com.frameflow.studio.feature.autoedit.navigation.navigateToAutoEdit
import com.frameflow.studio.feature.autoedit.navigation.navigateToTemplate
import com.frameflow.studio.feature.autoedit.navigation.navigateToTemplateResult
import com.frameflow.studio.feature.editor.navigation.navigateToEditor
import com.frameflow.studio.feature.export.navigation.navigateToCompress
import com.frameflow.studio.feature.export.navigation.navigateToExport
import com.frameflow.studio.feature.gallery.GalleryMode
import com.frameflow.studio.feature.gallery.navigation.GalleryRoute
import com.frameflow.studio.feature.gallery.navigation.navigateToGallery
import com.frameflow.studio.feature.templates.navigation.TemplatesRoute

/*
 * The template flow (design §9): a poster opens its template; Use template opens the gallery for
 * its slots; the picks open the result over the gallery; a slot's replacement comes back from a
 * gallery of one; a saved edit opens over the template. Each step happens once, however often it
 * is asked for while the screen that asks is leaving.
 */

/** Opens template [templateId] from the Templates tab. */
internal fun NavController.openTemplate(templateId: String) {
    if (currentDestination?.hasRoute<TemplatesRoute>() == true) navigateToTemplate(templateId)
}

/** Opens the gallery to fill template [templateId], picking up to its number of [slots]. */
internal fun NavController.openTemplateGallery(templateId: String, slots: Int) {
    if (currentDestination?.hasRoute<TemplateRoute>() == true) {
        navigateToGallery(GalleryMode.TEMPLATE, templateId = templateId, limit = slots)
    }
}

/** Opens a gallery of one item for [slot] of the template result, to answer with [TEMPLATE_SLOT_RESULT]. */
internal fun NavController.openSlotGallery(slot: Int) {
    if (currentDestination?.hasRoute<TemplateResultRoute>() == true) navigateToGallery(GalleryMode.TEMPLATE_SLOT, slot = slot)
}

/**
 * Takes what a gallery in [route] hands over unread where it goes, once: a second tap on the
 * gallery's button, before it has gone, hands over nothing more.
 * - Auto Edit's and a template's media open over the gallery, so Back returns to the picks.
 * - Compress's video opens in place of the gallery, so Back goes where the gallery was opened from.
 * - A template slot's one item goes back to the result below as a [SlotPick], and the gallery closes.
 */
internal fun NavController.deliverGalleryPick(route: GalleryRoute, uris: List<String>, dates: List<Long>) {
    if (currentDestination?.hasRoute<GalleryRoute>() != true) return
    when (route.mode) {
        GalleryMode.AUTO_EDIT -> navigateToAutoEdit(uris, dates)
        GalleryMode.TEMPLATE -> route.templateId?.let { navigateToTemplateResult(it, uris, dates) }
        GalleryMode.TEMPLATE_SLOT -> {
            val slot = route.slot ?: return
            val uri = uris.firstOrNull() ?: return
            previousBackStackEntry?.savedStateHandle?.set(TEMPLATE_SLOT_RESULT, SlotPick(slot, uri, dates.firstOrNull() ?: 0L).toJson())
            popBackStack()
        }
        GalleryMode.COMPRESS -> uris.firstOrNull()?.let { video -> navigateToCompress(video) { popUpTo<GalleryRoute> { inclusive = true } } }
        else -> Unit
    }
}

/**
 * Opens a project Auto Edit or a template result just saved in the editor, with its export over
 * it when [export]. The screen that saved it leaves with the gallery under it, so Back from the
 * editor goes where Auto Edit began, or to the template.
 */
internal fun NavController.openGeneratedProject(projectId: String, export: Boolean) {
    navigateToEditor(projectId) { popUpTo<GalleryRoute> { inclusive = true } }
    if (export) navigateToExport(projectId)
}
