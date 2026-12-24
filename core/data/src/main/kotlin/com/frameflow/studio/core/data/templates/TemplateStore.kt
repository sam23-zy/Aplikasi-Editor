package com.frameflow.studio.core.data.templates

import com.frameflow.studio.core.model.Template
import java.io.File
import kotlinx.coroutines.flow.Flow

/** A template the person saved, when, and its poster (a copy of the project's thumbnail), if it has one. */
data class SavedTemplate(val template: Template, val savedAtMillis: Long, val poster: File?)

/** How saving a template went. */
sealed interface TemplateSave {
    data class Saved(val id: String) : TemplateSave

    /** There are [TemplateStore.MAX_TEMPLATES] already. */
    data object Full : TemplateSave

    data object Failed : TemplateSave
}

/** The templates the person saved, kept on the phone. */
interface TemplateStore {
    /** Newest first: read from the phone on first collection, then following every change. */
    val saved: Flow<List<SavedTemplate>>

    /** Saves [template], or replaces the one saved with its id, with a copy of [poster]. */
    suspend fun save(template: Template, poster: File?): TemplateSave

    /** Gives template [id] a new name of 1 to 60 characters; false for any other name, or an id that is not saved. */
    suspend fun rename(id: String, name: String): Boolean

    suspend fun delete(id: String)

    companion object {
        const val MAX_TEMPLATES = 100
    }
}
