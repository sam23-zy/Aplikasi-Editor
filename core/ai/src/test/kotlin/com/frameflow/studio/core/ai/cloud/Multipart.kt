package com.frameflow.studio.core.ai.cloud

/** The text values of every part named [name] in a recorded multipart body, in order. */
internal fun formFields(body: String, name: String): List<String> {
    val part = Regex(
        "Content-Disposition: form-data; name=\"" + Regex.escape(name) + "\"(?:; filename=\"[^\"]*\")?\\r\\n" +
            "(?:[^\\r\\n]+\\r\\n)*\\r\\n(.*?)\\r\\n--",
        RegexOption.DOT_MATCHES_ALL,
    )
    return part.findAll(body).map { it.groupValues[1] }.toList()
}

/** The text value of the one part named [name], or null when there is none (or more than one). */
internal fun formField(body: String, name: String): String? = formFields(body, name).singleOrNull()

/** The headers of the part named [name], as written before its value. */
internal fun formPartHeaders(body: String, name: String): String? = Regex(
    "Content-Disposition: form-data; name=\"" + Regex.escape(name) + "\"[^\\r\\n]*\\r\\n((?:[^\\r\\n]+\\r\\n)*)\\r\\n",
).find(body)?.groupValues?.get(1)
