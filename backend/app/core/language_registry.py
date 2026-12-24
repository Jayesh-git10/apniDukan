"""Extensible 14-language India-first registry mirrored with Android LanguageRegistry.kt.

Verified against official Sarvam AI documentation:
- Saaras STT (saaras:v4): Supports all 13 standard Indian languages + Hinglish auto-detection.
- Bulbul TTS (bulbul:v3 / bulbul:v4-flash): Supports 11 languages; Assamese (as-IN) and Urdu (ur-IN)
  are NOT supported by Bulbul TTS and return an explicit fallback flag instead of silently switching to English.
"""
from dataclasses import dataclass, field, asdict
from typing import List, Optional


@dataclass(frozen=True)
class VoiceSpec:
    id: str
    display_name: str
    gender: str  # "male" | "female" | "default"
    provider: str
    verified: bool


@dataclass(frozen=True)
class LanguageEntry:
    code: str
    bcp47_tag: str
    english_name: str
    native_name: str
    is_rtl: bool
    sarvam_stt_code: Optional[str]
    sarvam_stt_supported: bool
    sarvam_tts_code: Optional[str]
    sarvam_tts_supported: bool
    code_mix_supported: bool = True
    tts_fallback_note: Optional[str] = None
    voices: List[VoiceSpec] = field(default_factory=list)


LANGUAGE_REGISTRY: List[LanguageEntry] = [
    LanguageEntry("hi-Latn", "hi-Latn", "Hinglish", "Hinglish", False, "hi-IN", True, "hi-IN", True, True, None, [
        VoiceSpec("shubh_enhi_conv", "Shubh (Warm)", "male", "sarvam_bulbul", True),
        VoiceSpec("ishita_hi_conv", "Ishita (Friendly)", "female", "sarvam_bulbul", True),
    ]),
    LanguageEntry("hi", "hi-IN", "Hindi", "हिन्दी", False, "hi-IN", True, "hi-IN", True, True, None, [
        VoiceSpec("shubh_hi_conv", "Shubh", "male", "sarvam_bulbul", True),
        VoiceSpec("shreya_hi_conv", "Shreya", "female", "sarvam_bulbul", True),
        VoiceSpec("manan_hi_conv", "Manan", "male", "sarvam_bulbul", True),
    ]),
    LanguageEntry("en", "en-IN", "English (India)", "English", False, "en-IN", True, "en-IN", True, True, None, [
        VoiceSpec("simran_en_customer", "Simran", "female", "sarvam_bulbul", True),
        VoiceSpec("shubh_en_conv", "Shubh", "male", "sarvam_bulbul", True),
    ]),
    LanguageEntry("bn", "bn-IN", "Bengali", "বাংলা", False, "bn-IN", True, "bn-IN", True, True),
    LanguageEntry("mr", "mr-IN", "Marathi", "मराठी", False, "mr-IN", True, "mr-IN", True, True),
    LanguageEntry("gu", "gu-IN", "Gujarati", "ગુજરાતી", False, "gu-IN", True, "gu-IN", True, True),
    LanguageEntry("ta", "ta-IN", "Tamil", "தமிழ்", False, "ta-IN", True, "ta-IN", True, True),
    LanguageEntry("te", "te-IN", "Telugu", "తెలుగు", False, "te-IN", True, "te-IN", True, True),
    LanguageEntry("kn", "kn-IN", "Kannada", "ಕನ್ನಡ", False, "kn-IN", True, "kn-IN", True, True),
    LanguageEntry("ml", "ml-IN", "Malayalam", "മലയാളം", False, "ml-IN", True, "ml-IN", True, True),
    LanguageEntry("pa", "pa-IN", "Punjabi", "ਪੰਜਾਬੀ", False, "pa-IN", True, "pa-IN", True, True),
    LanguageEntry("or", "or-IN", "Odia", "ଓଡ଼ିଆ", False, "od-IN", True, "od-IN", True, True),
    LanguageEntry(
        "as", "as-IN", "Assamese", "অসমীয়া", False, "as-IN", True, None, False, True,
        "Sarvam Bulbul TTS does not yet support Assamese. Fall back to device TTS or readable Assamese text.",
    ),
    LanguageEntry(
        "ur", "ur-IN", "Urdu", "اردو", True, "ur-IN", True, None, False, True,
        "Sarvam Bulbul TTS does not yet support Urdu. Fall back to device TTS or readable Urdu text.",
    ),
]


def get_language(code: str) -> Optional[LanguageEntry]:
    lowered = (code or "").strip().lower()
    for entry in LANGUAGE_REGISTRY:
        if entry.code.lower() == lowered or entry.bcp47_tag.lower() == lowered:
            return entry
    return None


def list_languages_as_dicts(include_voices: bool = True) -> List[dict]:
    out = []
    for entry in LANGUAGE_REGISTRY:
        item = asdict(entry)
        if not include_voices:
            item.pop("voices", None)
        out.append(item)
    return out
