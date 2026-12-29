import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UploadSigningTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val noEnv: (String) -> String? = { null }

    private fun envOf(vararg pairs: Pair<String, String>): (String) -> String? = pairs.toMap()::get

    private fun store(name: String = "upload.jks"): File = File(temp.root, name).apply { writeText("key") }

    @Test
    fun noValuesMeansNone() {
        assertEquals(UploadSigning.None, uploadSigning(noEnv, properties = null, baseDir = temp.root))
    }

    @Test
    fun allFourEnvironmentValuesMakeAComplete() {
        val file = store()
        val env = envOf(
            UPLOAD_ENV_STORE_FILE to file.path,
            UPLOAD_ENV_STORE_PASSWORD to "store-secret",
            UPLOAD_ENV_KEY_ALIAS to "upload",
            UPLOAD_ENV_KEY_PASSWORD to "key-secret",
        )

        assertEquals(
            UploadSigning.Complete(file, "store-secret", "upload", "key-secret"),
            uploadSigning(env, properties = null, baseDir = temp.root),
        )
    }

    @Test
    fun someEnvironmentValuesNameTheMissingOnes() {
        val env = envOf(UPLOAD_ENV_STORE_FILE to store().path, UPLOAD_ENV_KEY_ALIAS to "upload")

        assertEquals(
            UploadSigning.Incomplete(listOf(UPLOAD_ENV_STORE_PASSWORD, UPLOAD_ENV_KEY_PASSWORD)),
            uploadSigning(env, properties = null, baseDir = temp.root),
        )
    }

    @Test
    fun environmentWinsOverTheFile() {
        val env = envOf(UPLOAD_ENV_KEY_ALIAS to "upload")
        val properties = completeProperties()

        assertEquals(
            UploadSigning.Incomplete(listOf(UPLOAD_ENV_STORE_FILE, UPLOAD_ENV_STORE_PASSWORD, UPLOAD_ENV_KEY_PASSWORD)),
            uploadSigning(env, properties, baseDir = temp.root),
        )
    }

    @Test
    fun propertiesFileMakesAComplete() {
        val file = store()

        assertEquals(
            UploadSigning.Complete(file, "store-secret", "upload", "key-secret"),
            uploadSigning(noEnv, completeProperties(storeFile = file.path), baseDir = temp.root),
        )
    }

    @Test
    fun relativeStoreFileResolvesAgainstTheFilesFolder() {
        store("upload.jks")

        val result = uploadSigning(noEnv, completeProperties(storeFile = "upload.jks"), baseDir = temp.root)

        assertEquals(UploadSigning.Complete(File(temp.root, "upload.jks"), "store-secret", "upload", "key-secret"), result)
    }

    @Test
    fun blankValueCountsAsMissing() {
        val properties = completeProperties(storeFile = store().path) + ("keyPassword" to " ")

        assertEquals(
            UploadSigning.Incomplete(listOf("keystore.properties: keyPassword")),
            uploadSigning(noEnv, properties, baseDir = temp.root),
        )
    }

    @Test
    fun missingStoreFileIsNamed() {
        val result = uploadSigning(noEnv, completeProperties(storeFile = "nowhere.jks"), baseDir = temp.root)

        val missing = (result as UploadSigning.Incomplete).missing
        assertEquals(1, missing.size)
        assertTrue(missing.single(), missing.single().startsWith("storeFile (no file at "))
    }

    private fun completeProperties(storeFile: String = "upload.jks") = mapOf(
        "storeFile" to storeFile,
        "storePassword" to "store-secret",
        "keyAlias" to "upload",
        "keyPassword" to "key-secret",
    )
}
