"""Google Gemini backend reasoning & tool-calling service for ApniDukan.

Requires GEMINI_API_KEY in backend/.env. Never falls back to dummy responses when missing.
"""
from typing import Any, Dict, List

from app.core.config import get_settings
from app.core.language_registry import get_language


class GeminiServiceError(RuntimeError):
    pass


def generate_assistant_reply(
    mode: str,
    message: str,
    preferred_language: str,
    catalog: List[Dict[str, Any]],
    shop_context: Dict[str, Any],
) -> Dict[str, Any]:
    settings = get_settings()
    if not settings.GEMINI_API_KEY:
        raise GeminiServiceError(
            "GEMINI_API_KEY is missing in backend/.env. Configure it before calling the backend AI endpoint."
        )

    from google import genai
    from google.genai import types

    lang_entry = get_language(preferred_language)
    lang_note = (
        "Auto-detect customer language and respond in the exact same language and code-mix style."
        if lang_entry is None
        else f"Respond in {lang_entry.english_name} ({lang_entry.code}) preserving natural code-switching."
    )

    system_prompt = (
        "You are ApniDukan ('Aapki Dukaan, Aapka AI Assistant'), a multilingual kirana shop AI assistant. "
        f"{lang_note} Never silently switch to English when a regional language is requested. "
        "Never confirm an order without explicit customer confirmation. Flag ambiguous stock updates."
    )

    client = genai.Client(api_key=settings.GEMINI_API_KEY)
    prompt = f"MODE={mode}\nSHOP={shop_context}\nCATALOG={catalog}\nUSER={message}"
    response = client.models.generate_content(
        model="gemini-2.5-flash",
        contents=prompt,
        config=types.GenerateContentConfig(system_instruction=system_prompt),
    )
    reply_text = (response.text or "").strip()
    return {
        "reply_text": reply_text,
        "detected_language": lang_entry.code if lang_entry else "hi-Latn",
        "intent": "GENERAL_HELP",
        "requires_confirmation": mode == "CUSTOMER",
    }
