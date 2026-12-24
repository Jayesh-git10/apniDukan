"""Sarvam AI service module using the official `sarvamai` SDK.

Verified model support:
- Saaras STT (`saaras:v4`): Supports all 13 standard Indian languages + Hinglish auto-detection.
- Bulbul TTS (`bulbul:v3`): Supports 11 languages (hi, bn, mr, gu, ta, te, kn, ml, pa, od, en).
  Assamese (`as-IN`) and Urdu (`ur-IN`) are NOT supported by Bulbul TTS and return a structured
  fallback notice instead of silently switching to English.
"""
from typing import Any, Dict, Optional

from app.core.config import get_settings
from app.core.language_registry import get_language


class SarvamNotConfiguredError(RuntimeError):
    pass


def transcribe_audio_saaras(audio_bytes: bytes, language_code: Optional[str] = None) -> Dict[str, Any]:
    settings = get_settings()
    if not settings.SARVAM_API_KEY:
        raise SarvamNotConfiguredError("SARVAM_API_KEY is not configured in backend/.env.")

    lang = get_language(language_code or "") if language_code else None
    stt_code = lang.sarvam_stt_code if (lang and lang.sarvam_stt_supported) else "unknown"

    from sarvamai import SarvamAI

    client = SarvamAI(api_subscription_key=settings.SARVAM_API_KEY)
    response = client.speech_to_text.transcribe(
        file=audio_bytes,
        model="saaras:v4",
        language_code=stt_code,
    )
    return {
        "transcript": getattr(response, "transcript", ""),
        "detected_language": getattr(response, "language_code", stt_code),
        "provider": "sarvam_saaras_v4",
    }


def synthesize_speech_bulbul(text: str, language_code: str, gender: str = "default") -> Dict[str, Any]:
    lang = get_language(language_code)
    if lang is None:
        return {
            "supported": False,
            "provider": "fallback_text",
            "audio_base64": None,
            "notice": f"Language '{language_code}' is not in the ApniDukan registry.",
        }
    if not lang.sarvam_tts_supported or not lang.sarvam_tts_code:
        # Honest fallback — never silently switch to English!
        return {
            "supported": False,
            "provider": "fallback_device_tts",
            "audio_base64": None,
            "notice": lang.tts_fallback_note or f"Sarvam Bulbul TTS does not support {lang.english_name}.",
        }

    settings = get_settings()
    if not settings.SARVAM_API_KEY:
        raise SarvamNotConfiguredError("SARVAM_API_KEY is not configured in backend/.env.")

    speaker = "ishita" if gender == "female" else "shubh"
    from sarvamai import SarvamAI

    client = SarvamAI(api_subscription_key=settings.SARVAM_API_KEY)
    response = client.text_to_speech.convert(
        text=text,
        target_language_code=lang.sarvam_tts_code,
        model="bulbul:v3",
        speaker=speaker,
    )
    audios = getattr(response, "audios", [])
    return {
        "supported": True,
        "provider": "sarvam_bulbul_v3",
        "language_code": lang.sarvam_tts_code,
        "speaker": speaker,
        "audio_base64": audios[0] if audios else None,
        "notice": None,
    }
