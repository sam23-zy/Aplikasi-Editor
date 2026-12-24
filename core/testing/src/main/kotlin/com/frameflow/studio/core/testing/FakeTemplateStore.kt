package com.frameflow.studio.core.testing

import com.frameflow.studio.core.data.templates.SavedTemplate
import com.frameflow.studio.core.data.templates.TemplateSave
import com.frameflow.studio.core.data.templates.TemplateStore
import com.frameflow.studio.core.model.Template
import com.frameflow.studio.core.model.isValid
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow

/** Saved templates in memory, newest first. Saves answer [nextSave] when it is set; [posters] records each poster given. */
class FakeTemplateStore : TemplateStore {
    override val saved = MutableStateFlow(emptyList<SavedTemplate>())

    var nextSave: TemplateSave? = null
    val posters = mutableListOf<File?>()
    private var now = 0L

    override suspend fun save(template: Template, poster: File?): TemplateSave {
        posters += poster
        nextSave?.let { return it }
        if (!template.isValid) return TemplateSave.Failed
        val others = saved.value.filterNot { it.template.id == template.id }
        if (others.size >= TemplateStore.MAX_TEMPLATES) return TemplateSave.Full
        saved.value = listOf(SavedTemplate(template, ++now, poster)) + others
        return TemplateSave.Saved(template.id)
    }

    override suspend fun rename(id: String, name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.length > Template.MAX_NAME || saved.value.none { it.template.id == id }) return false
        saved.value = saved.value.map { if (it.template.id == id) it.copy(template = it.template.copy(name = trimmed)) else it }
        return true
    }

    override suspend fun delete(id: String) {
        saved.value = saved.value.filterNot { it.template.id == id }
    }
}
