import java.io.File

/** The environment variables that carry the Play upload key in CI. */
const val UPLOAD_ENV_STORE_FILE = "FRAMEFLOW_UPLOAD_STORE_FILE"
const val UPLOAD_ENV_STORE_PASSWORD = "FRAMEFLOW_UPLOAD_STORE_PASSWORD"
const val UPLOAD_ENV_KEY_ALIAS = "FRAMEFLOW_UPLOAD_KEY_ALIAS"
const val UPLOAD_ENV_KEY_PASSWORD = "FRAMEFLOW_UPLOAD_KEY_PASSWORD"

/** Where the upload key for a release build comes from, and whether it is all there. */
sealed interface UploadSigning {
    /** No key is set anywhere: release builds are unsigned. */
    data object None : UploadSigning

    /** A key was started but not finished; [missing] names what to add, never a value. */
    data class Incomplete(val missing: List<String>) : UploadSigning

    data class Complete(
        val storeFile: File,
        val storePassword: String,
        val keyAlias: String,
        val keyPassword: String,
    ) : UploadSigning {
        // Never print the passwords, even in a build log.
        override fun toString(): String = "Complete(storeFile=$storeFile, keyAlias=$keyAlias)"
    }
}

/**
 * Reads the upload key from the environment, or else from `keystore.properties`.
 *
 * Any non-blank environment variable makes the environment the source, and then all four are
 * needed, so a half-set CI secret is never quietly topped up from a file on the machine.
 */
fun uploadSigning(env: (String) -> String?, properties: Map<String, String>?, baseDir: File): UploadSigning {
    val envNames = listOf(UPLOAD_ENV_STORE_FILE, UPLOAD_ENV_STORE_PASSWORD, UPLOAD_ENV_KEY_ALIAS, UPLOAD_ENV_KEY_PASSWORD)
    val envValues = envNames.map { env(it)?.takeIf(String::isNotBlank) }
    if (envValues.any { it != null }) {
        return complete(envNames, envValues, baseDir)
    }
    if (properties == null) return UploadSigning.None
    val keys = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
    return complete(keys.map { "keystore.properties: $it" }, keys.map { properties[it]?.takeIf(String::isNotBlank) }, baseDir)
}

private fun complete(names: List<String>, values: List<String?>, baseDir: File): UploadSigning {
    val missing = names.filterIndexed { index, _ -> values[index] == null }.toMutableList()
    val storeFile = values[0]?.let { path -> File(path).let { if (it.isAbsolute) it else File(baseDir, path) } }
    if (storeFile != null && !storeFile.isFile) {
        missing.add(0, "storeFile (no file at ${storeFile.path})")
    }
    if (missing.isNotEmpty()) return UploadSigning.Incomplete(missing)
    return UploadSigning.Complete(storeFile!!, values[1]!!, values[2]!!, values[3]!!)
}
