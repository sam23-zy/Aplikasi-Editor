package com.frameflow.studio.core.data.templates

import com.frameflow.studio.core.autoedit.template.TemplateLibrary
import com.frameflow.studio.core.model.Template
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/** Every template there is: the thirty that come with the app and those the person saved. */
class TemplateCatalog @Inject constructor(private val store: TemplateStore) {
    val builtIn: List<Template> get() = TemplateLibrary.all

    val saved: Flow<List<SavedTemplate>> get() = store.saved

    /** The template with [id], looked for among the app's own first. */
    suspend fun find(id: String): Template? =
        TemplateLibrary.byId(id) ?: store.saved.first().firstOrNull { it.template.id == id }?.template
}
