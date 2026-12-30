package com.frameflow.studio.core.model.ai

import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/**
 * Every way a cloud request can fail, each shown with one message. The first ten come from the
 * provider or the network; [NoKey], [EnterKeyAgain], [NeedsConsent] and [LimitReached] are refused
 * before anything is sent; [Unreadable] and [NotEnoughMemory] happen on the phone. None of them
 * carries a key.
 */
sealed interface CloudError {
    data object NoInternet : CloudError
    data object TimedOut : CloudError
    data object KeyRejected : CloudError
    data object NoCredits : CloudError
    data class TooManyRequests(val retryAfterSeconds: Int?) : CloudError
    data object ContentFiltered : CloudError
    data object TooLarge : CloudError
    data class ProviderMessage(val text: String) : CloudError
    data object ProviderTrouble : CloudError
    data object UnexpectedAnswer : CloudError
    data object NoKey : CloudError
    data object EnterKeyAgain : CloudError
    data object NeedsConsent : CloudError
    data class LimitReached(val limit: Int) : CloudError

    /** The photo or sound could not be read on the phone. */
    data object Unreadable : CloudError

    /** The photo is too large to work on with the memory free now. */
    data object NotEnoughMemory : CloudError

    /** The phone has no room left to keep the result. */
    data object NoSpace : CloudError
}

/** Whether a provider has a key saved, and whether it can still be read. */
enum class KeyState { NOT_SET, SAVED, ENTER_AGAIN }

/** Where speech is heard: on this phone, or by Groq with the person's key. */
enum class HearWith { PHONE, GROQ }

/**
 * What a cloud request is for. Consent is asked per use: [GENERAL] covers the provider's other
 * features, [AUTO_EDIT] sends a whole edit's pictures and sound and is asked for on its own, and
 * [MODEL_LIST] only reads which models the key may use, which needs the key alone.
 */
enum class CloudUse { GENERAL, AUTO_EDIT, MODEL_LIST }

/**
 * What Settings shows for a provider: its key, consent for its features ([allowed]) and for Auto
 * Edit ([autoEditAllowed]), the one monthly limit (null is Off) and the use counted against it.
 */
data class ProviderAccount(
    val key: KeyState = KeyState.NOT_SET,
    val allowed: Boolean = false,
    val limit: Int? = null,
    val usedThisMonth: Int = 0,
    val autoEditAllowed: Boolean = false,
)

/** The Groq transcription model the person chose. */
enum class GroqModel(val id: String) {
    TURBO("whisper-large-v3-turbo"),
    LARGE("whisper-large-v3"),
}

/** The shapes Stable Image Core makes. */
enum class ImageAspect(val ratio: String) {
    SQUARE("1:1"),
    WIDE("16:9"),
    TALL("9:16"),
    PORTRAIT("4:5"),
    LANDSCAPE("3:2"),
    UPRIGHT("2:3"),
}

/** Stability's style presets, named as the provider names them. */
enum class ImageStyle(val preset: String) {
    PHOTOGRAPHIC("photographic"),
    CINEMATIC("cinematic"),
    DIGITAL_ART("digital-art"),
    ANIME("anime"),
    COMIC_BOOK("comic-book"),
    FANTASY_ART("fantasy-art"),
    ANALOG_FILM("analog-film"),
    NEON_PUNK("neon-punk"),
    THREE_D_MODEL("3d-model"),
    PIXEL_ART("pixel-art"),
    LINE_ART("line-art"),
}

/** The shapes Veo makes. */
enum class VideoAspect(val ratio: String) {
    WIDE("16:9"),
    TALL("9:16"),
}

object CloudRules {
    const val KEY_MIN_LENGTH = 8
    const val KEY_MAX_LENGTH = 256

    /** 8–256 printable ASCII characters (0x21–0x7E), so no spaces. Trim a paste before asking. */
    fun isValidKey(key: String): Boolean =
        key.length in KEY_MIN_LENGTH..KEY_MAX_LENGTH && key.all { it in '\u0021'..'\u007e' }

    /** The monthly limits Settings offers; null is Off. */
    val MONTHLY_LIMITS: List<Int?> = listOf(null, 10, 25, 50, 100, 250)

    const val PROMPT_MAX_LENGTH = 1000
    val MUSIC_SECONDS: IntRange = 5..180
    val VIDEO_SECONDS: List<Int> = listOf(4, 6, 8)

    /** Days a result waits in the results folder before start-up removes it. */
    const val RESULT_DAYS = 7

    /** The calendar month [millis] falls in, in [zone], as "yyyy-MM". */
    fun usageMonth(millis: Long, zone: ZoneId): String =
        YearMonth.from(Instant.ofEpochMilli(millis).atZone(zone)).toString()
}

/** The one host each provider is called on. */
val AiProviderId.host: String
    get() = when (this) {
        AiProviderId.GROQ -> "api.groq.com"
        AiProviderId.STABILITY -> "api.stability.ai"
        AiProviderId.GEMINI -> "generativelanguage.googleapis.com"
    }

/** Where the person makes a key, opened in the browser. */
val AiProviderId.keyPageUrl: String
    get() = when (this) {
        AiProviderId.GROQ -> "https://console.groq.com/keys"
        AiProviderId.STABILITY -> "https://platform.stability.ai/account/keys"
        AiProviderId.GEMINI -> "https://aistudio.google.com/apikey"
    }

/** What the provider's key powers. */
val AiProviderId.capabilities: List<AiCapability>
    get() = AiCapability.entries.filter { it.provider == this }
