package com.example.core.locale

/**
 * Voice gender preference for TTS responses.
 */
enum class VoiceGender(val code: String) {
    DEFAULT("default"),
    FEMALE("female"),
    MALE("male")
}

/**
 * Single verified speaker voice entry for a language.
 */
data class VoiceOption(
    val id: String,
    val displayName: String,
    val gender: VoiceGender,
    val provider: String, // "sarvam_bulbul" or "android_tts"
    val isVerified: Boolean
)

/**
 * Extensible descriptor for every supported Indian language in ApniDukan.
 * Adding a new Indian language requires only adding an entry here and its res/values-<tag>/strings.xml.
 */
data class LanguageSpec(
    val code: String,               // Internal stable key, e.g. "hi-Latn", "hi", "ta"
    val bcp47Tag: String,           // Standard locale tag for Android resources & STT/TTS
    val englishName: String,
    val nativeName: String,
    val sampleGreeting: String,
    val isRtl: Boolean = false,
    val sarvamSttCode: String?,     // Verified Saaras v4 code (null if unsupported)
    val sarvamSttSupported: Boolean,
    val sarvamTtsCode: String?,     // Verified Bulbul v3/v4 code (null if unsupported)
    val sarvamTtsSupported: Boolean,
    val codeMixHint: String,
    val ttsFallbackNote: String? = null,
    val voices: List<VoiceOption> = emptyList()
)

object LanguageRegistry {
    const val AUTO_DETECT_CODE = "auto"

    /**
     * Source of truth mirrored with backend/app/core/language_registry.py.
     * Verified against Sarvam AI documentation:
     * - Saaras STT (saaras:v4): Supports all 13 standard Indian languages + Hinglish auto-detection.
     * - Bulbul TTS (bulbul:v3 / bulbul:v4-flash): Supports 11 languages; Assamese (as-IN) and Urdu (ur-IN)
     *   are NOT supported by Bulbul TTS and gracefully fall back to on-device Android TTS / text.
     */
    val supportedLanguages: List<LanguageSpec> = listOf(
        LanguageSpec(
            code = "hi-Latn",
            bcp47Tag = "hi-Latn",
            englishName = "Hinglish",
            nativeName = "Hinglish",
            sampleGreeting = "Aapki Dukaan, Aapka AI Assistant.",
            sarvamSttCode = "hi-IN",
            sarvamSttSupported = true,
            sarvamTtsCode = "hi-IN",
            sarvamTtsSupported = true,
            codeMixHint = "Hindi + English natural mix (Roman script)",
            voices = listOf(
                VoiceOption("shubh_enhi_conv", "Shubh (Warm)", VoiceGender.MALE, "sarvam_bulbul", true),
                VoiceOption("ishita_hi_conv", "Ishita (Friendly)", VoiceGender.FEMALE, "sarvam_bulbul", true),
                VoiceOption("android_default", "Device Voice", VoiceGender.DEFAULT, "android_tts", true)
            )
        ),
        LanguageSpec(
            code = "hi",
            bcp47Tag = "hi-IN",
            englishName = "Hindi",
            nativeName = "हिन्दी",
            sampleGreeting = "आपकी दुकान, आपका एआई सहायक।",
            sarvamSttCode = "hi-IN",
            sarvamSttSupported = true,
            sarvamTtsCode = "hi-IN",
            sarvamTtsSupported = true,
            codeMixHint = "Supports Hindi and Hindi-English code-switching",
            voices = listOf(
                VoiceOption("shubh_hi_conv", "Shubh", VoiceGender.MALE, "sarvam_bulbul", true),
                VoiceOption("shreya_hi_conv", "Shreya", VoiceGender.FEMALE, "sarvam_bulbul", true),
                VoiceOption("manan_hi_conv", "Manan", VoiceGender.MALE, "sarvam_bulbul", true)
            )
        ),
        LanguageSpec(
            code = "en",
            bcp47Tag = "en-IN",
            englishName = "English (India)",
            nativeName = "English",
            sampleGreeting = "Your Shop, Your AI Assistant.",
            sarvamSttCode = "en-IN",
            sarvamSttSupported = true,
            sarvamTtsCode = "en-IN",
            sarvamTtsSupported = true,
            codeMixHint = "Indian English with local kirana terms",
            voices = listOf(
                VoiceOption("simran_en_customer", "Simran", VoiceGender.FEMALE, "sarvam_bulbul", true),
                VoiceOption("shubh_en_conv", "Shubh", VoiceGender.MALE, "sarvam_bulbul", true)
            )
        ),
        LanguageSpec(
            code = "bn",
            bcp47Tag = "bn-IN",
            englishName = "Bengali",
            nativeName = "বাংলা",
            sampleGreeting = "আপনার দোকান, আপনার AI সহকারী।",
            sarvamSttCode = "bn-IN",
            sarvamSttSupported = true,
            sarvamTtsCode = "bn-IN",
            sarvamTtsSupported = true,
            codeMixHint = "Supports Bengali and Benglish code-mixing",
            voices = listOf(
                VoiceOption("bn_male_default", "Male (Sarvam)", VoiceGender.MALE, "sarvam_bulbul", true),
                VoiceOption("bn_female_default", "Female (Sarvam)", VoiceGender.FEMALE, "sarvam_bulbul", true)
            )
        ),
        LanguageSpec(
            code = "mr",
            bcp47Tag = "mr-IN",
            englishName = "Marathi",
            nativeName = "मराठी",
            sampleGreeting = "तुमचे दुकान, तुमचा AI सहाय्यक.",
            sarvamSttCode = "mr-IN",
            sarvamSttSupported = true,
            sarvamTtsCode = "mr-IN",
            sarvamTtsSupported = true,
            codeMixHint = "Supports Marathi and Marathi-English code-mixing",
            voices = listOf(
                VoiceOption("mr_male_default", "Male (Sarvam)", VoiceGender.MALE, "sarvam_bulbul", true),
                VoiceOption("mr_female_default", "Female (Sarvam)", VoiceGender.FEMALE, "sarvam_bulbul", true)
            )
        ),
        LanguageSpec(
            code = "gu",
            bcp47Tag = "gu-IN",
            englishName = "Gujarati",
            nativeName = "ગુજરાતી",
            sampleGreeting = "તમારી દુકાન, તમારો AI સહાયક.",
            sarvamSttCode = "gu-IN",
            sarvamSttSupported = true,
            sarvamTtsCode = "gu-IN",
            sarvamTtsSupported = true,
            codeMixHint = "Supports Gujarati and Gujarati-English mix",
            voices = listOf(
                VoiceOption("gu_male_default", "Male (Sarvam)", VoiceGender.MALE, "sarvam_bulbul", true),
                VoiceOption("gu_female_default", "Female (Sarvam)", VoiceGender.FEMALE, "sarvam_bulbul", true)
            )
        ),
        LanguageSpec(
            code = "ta",
            bcp47Tag = "ta-IN",
            englishName = "Tamil",
            nativeName = "தமிழ்",
            sampleGreeting = "உங்கள் கடை, உங்கள் AI உதவியாளர்.",
            sarvamSttCode = "ta-IN",
            sarvamSttSupported = true,
            sarvamTtsCode = "ta-IN",
            sarvamTtsSupported = true,
            codeMixHint = "Supports Tamil and Tanglish code-mixing",
            voices = listOf(
                VoiceOption("ta_male_default", "Male (Sarvam)", VoiceGender.MALE, "sarvam_bulbul", true),
                VoiceOption("ta_female_default", "Female (Sarvam)", VoiceGender.FEMALE, "sarvam_bulbul", true)
            )
        ),
        LanguageSpec(
            code = "te",
            bcp47Tag = "te-IN",
            englishName = "Telugu",
            nativeName = "తెలుగు",
            sampleGreeting = "మీ దుకాణం, మీ AI సహాయకుడు.",
            sarvamSttCode = "te-IN",
            sarvamSttSupported = true,
            sarvamTtsCode = "te-IN",
            sarvamTtsSupported = true,
            codeMixHint = "Supports Telugu and Telugu-English mix",
            voices = listOf(
                VoiceOption("te_male_default", "Male (Sarvam)", VoiceGender.MALE, "sarvam_bulbul", true),
                VoiceOption("te_female_default", "Female (Sarvam)", VoiceGender.FEMALE, "sarvam_bulbul", true)
            )
        ),
        LanguageSpec(
            code = "kn",
            bcp47Tag = "kn-IN",
            englishName = "Kannada",
            nativeName = "ಕನ್ನಡ",
            sampleGreeting = "ನಿಮ್ಮ ಅಂಗಡಿ, ನಿಮ್ಮ AI ಸಹಾಯಕ.",
            sarvamSttCode = "kn-IN",
            sarvamSttSupported = true,
            sarvamTtsCode = "kn-IN",
            sarvamTtsSupported = true,
            codeMixHint = "Supports Kannada and Kannada-English mix",
            voices = listOf(
                VoiceOption("kn_male_default", "Male (Sarvam)", VoiceGender.MALE, "sarvam_bulbul", true),
                VoiceOption("kn_female_default", "Female (Sarvam)", VoiceGender.FEMALE, "sarvam_bulbul", true)
            )
        ),
        LanguageSpec(
            code = "ml",
            bcp47Tag = "ml-IN",
            englishName = "Malayalam",
            nativeName = "മലയാളം",
            sampleGreeting = "നിങ്ങളുടെ കട, നിങ്ങളുടെ AI സഹായി.",
            sarvamSttCode = "ml-IN",
            sarvamSttSupported = true,
            sarvamTtsCode = "ml-IN",
            sarvamTtsSupported = true,
            codeMixHint = "Supports Malayalam and Manglish mix",
            voices = listOf(
                VoiceOption("ml_male_default", "Male (Sarvam)", VoiceGender.MALE, "sarvam_bulbul", true),
                VoiceOption("ml_female_default", "Female (Sarvam)", VoiceGender.FEMALE, "sarvam_bulbul", true)
            )
        ),
        LanguageSpec(
            code = "pa",
            bcp47Tag = "pa-IN",
            englishName = "Punjabi",
            nativeName = "ਪੰਜਾਬੀ",
            sampleGreeting = "ਤੁਹਾਡੀ ਦੁਕਾਨ, ਤੁਹਾਡਾ AI ਸਹਾਇਕ।",
            sarvamSttCode = "pa-IN",
            sarvamSttSupported = true,
            sarvamTtsCode = "pa-IN",
            sarvamTtsSupported = true,
            codeMixHint = "Supports Punjabi and Punjabi-English mix",
            voices = listOf(
                VoiceOption("pa_male_default", "Male (Sarvam)", VoiceGender.MALE, "sarvam_bulbul", true),
                VoiceOption("pa_female_default", "Female (Sarvam)", VoiceGender.FEMALE, "sarvam_bulbul", true)
            )
        ),
        LanguageSpec(
            code = "or",
            bcp47Tag = "or-IN",
            englishName = "Odia",
            nativeName = "ଓଡ଼ିଆ",
            sampleGreeting = "ଆପଣଙ୍କ ଦୋକାନ, ଆପଣଙ୍କ AI ସହାୟକ।",
            sarvamSttCode = "od-IN",
            sarvamSttSupported = true,
            sarvamTtsCode = "od-IN",
            sarvamTtsSupported = true,
            codeMixHint = "Supports Odia (Sarvam code od-IN) and Odia-English mix",
            voices = listOf(
                VoiceOption("od_male_default", "Male (Sarvam)", VoiceGender.MALE, "sarvam_bulbul", true),
                VoiceOption("od_female_default", "Female (Sarvam)", VoiceGender.FEMALE, "sarvam_bulbul", true)
            )
        ),
        LanguageSpec(
            code = "as",
            bcp47Tag = "as-IN",
            englishName = "Assamese",
            nativeName = "অসমীয়া",
            sampleGreeting = "আপোনাৰ দোকান, আপোনাৰ AI সহায়ক।",
            sarvamSttCode = "as-IN",
            sarvamSttSupported = true,
            sarvamTtsCode = null,
            sarvamTtsSupported = false,
            codeMixHint = "Supports Assamese STT via Saaras and text responses",
            ttsFallbackNote = "Sarvam Bulbul TTS does not yet support Assamese. Using device TTS if installed, otherwise readable Assamese text (never silently switches to English).",
            voices = listOf(
                VoiceOption("android_as_default", "Device Voice (Fallback)", VoiceGender.DEFAULT, "android_tts", false)
            )
        ),
        LanguageSpec(
            code = "ur",
            bcp47Tag = "ur-IN",
            englishName = "Urdu",
            nativeName = "اردو",
            sampleGreeting = "آپ کی دکان، آپ کا AI اسسٹنٹ۔",
            isRtl = true,
            sarvamSttCode = "ur-IN",
            sarvamSttSupported = true,
            sarvamTtsCode = null,
            sarvamTtsSupported = false,
            codeMixHint = "RTL UI + Urdu STT via Saaras and text responses",
            ttsFallbackNote = "Sarvam Bulbul TTS does not yet support Urdu. Using device TTS if installed, otherwise readable Urdu text (never silently switches to English).",
            voices = listOf(
                VoiceOption("android_ur_default", "Device Voice (Fallback)", VoiceGender.DEFAULT, "android_tts", false)
            )
        )
    )

    fun findByCode(code: String?): LanguageSpec {
        if (code.isNullOrBlank()) return supportedLanguages.first() // Default Hinglish
        return supportedLanguages.firstOrNull {
            it.code.equals(code, ignoreCase = true) ||
                it.bcp47Tag.equals(code, ignoreCase = true)
        } ?: supportedLanguages.first()
    }

    fun resolveSpeechLocaleTag(code: String): String {
        val spec = findByCode(code)
        return when (spec.code) {
            "hi-Latn" -> "hi-IN"
            "or" -> "or-IN"
            else -> spec.bcp47Tag
        }
    }

    fun resolveVoice(languageCode: String, gender: VoiceGender): VoiceOption {
        val spec = findByCode(languageCode)
        return spec.voices.firstOrNull { it.gender == gender }
            ?: spec.voices.firstOrNull()
            ?: VoiceOption("android_default", "Device Voice", VoiceGender.DEFAULT, "android_tts", false)
    }

    fun sttSupportSummary(spec: LanguageSpec): String =
        if (spec.sarvamSttSupported) "Saaras STT (${spec.sarvamSttCode}) + Device"
        else "Device STT"

    fun ttsSupportSummary(spec: LanguageSpec): String =
        if (spec.sarvamTtsSupported) "Bulbul TTS (${spec.sarvamTtsCode}) + Device"
        else "Text / Device TTS Fallback (Sarvam TTS unavailable)"
}
