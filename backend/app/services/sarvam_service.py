"""Sarvam AI service module using the official `sarvamai` SDK.

Verified model support:
- Chat LLM (`sarvam-105b-conversations` primary, `sarvam-105b` fallback): Multilingual reasoning & structured JSON tool-calling.
- Saaras STT (`saaras:v4`): Supports all 13 standard Indian languages + Hinglish auto-detection.
- Bulbul TTS (`bulbul:v3`): Supports 11 languages (hi, bn, mr, gu, ta, te, kn, ml, pa, od, en).
  Assamese (`as-IN`) and Urdu (`ur-IN`) are NOT supported by Bulbul TTS and return a structured
  fallback notice instead of silently switching to English.
"""
import json
import logging
from typing import Any, Dict, List, Optional

import httpx
from sarvamai.core.api_error import ApiError

from app.core.config import get_settings
from app.core.language_registry import get_language

logger = logging.getLogger(__name__)

PRIMARY_LLM_MODEL = "sarvam-105b-conversations"
FALLBACK_LLM_MODEL = "sarvam-105b"

_SYSTEM_PROMPT = """You are ApniDukan ("Aapki Dukaan, Aapka AI Assistant"), a voice-first AI employee for Indian kirana shops.
Multilingual Rules:
- Supported languages: hi-Latn (Hinglish), hi (Hindi), bn (Bengali), mr (Marathi), gu (Gujarati), ta (Tamil), te (Telugu), kn (Kannada), ml (Malayalam), pa (Punjabi), or (Odia), as (Assamese), ur (Urdu), en (English).
- Detect the user's actual language reliably. Support natural code-switching (e.g., Hindi-English, Marathi-English, Tanglish).
- Reply strictly in the same language and style the user used (or the requested conversation language if specified). NEVER silently switch to English when a regional-language response is possible.
- Keep spoken replies concise, warm, clear, and respectful ("ji" / polite regional tone).

Shopkeeper Stock Update Safety Rules:
- Convert natural stock commands (e.g., "10 kg received", "5 packets sold", "set stock to 10 L") into STOCK_UPDATE with exact productId from the catalog.
- Never quote customer bills when the shopkeeper is simply recording a stock update.
- If multiple products match or quantity/unit is unclear, set stockAmbiguous = true and ask for clarification.
- NEVER invent products not in the catalog.

Customer 17-Step Ordering Safety Rules:
- Parse requested products strictly against the shop catalog, report exact prices, and note ESTIMATED vs VERIFIED stock.
- If the catalog is empty, explicitly state: "The shop has not added any products yet." (in the user's language) and NEVER assume or accept orders for any product.
- Ask for missing quantities, customer name, and phone number.
- Check shop home delivery availability: if available offer delivery or store pickup; if unavailable offer store pickup only.
- Ask for preferred pickup time for pickup orders and verify it falls inside shop opening/closing hours.
- Warn politely if stock is insufficient or only ESTIMATED (needs shopkeeper approval).
- Set orderReadyForConfirmation = true ONLY when products, quantities, customer phone, and delivery/pickup option are known. Read back the full bill summary and explicitly ask for confirmation. Never say the order is placed yet."""

_ASSISTANT_TURN_SCHEMA: Dict[str, Any] = {
    "name": "apnidukan_assistant_turn",
    "strict": True,
    "schema": {
        "type": "object",
        "properties": {
            "replyText": {"type": "string"},
            "detectedLanguageCode": {"type": "string"},
            "isCodeMixed": {"type": "boolean"},
            "intent": {
                "type": "string",
                "enum": ["STOCK_UPDATE", "INVENTORY_QUERY", "ORDER_FLOW", "ORDER_READY", "GENERAL_HELP"],
            },
            "stockProductId": {"type": ["integer", "null"]},
            "stockAction": {"type": "string", "enum": ["NONE", "ADD", "REMOVE", "SET"]},
            "stockQuantity": {"type": ["number", "null"]},
            "stockAmbiguous": {"type": "boolean"},
            "stockNote": {"type": ["string", "null"]},
            "customerName": {"type": ["string", "null"]},
            "customerPhone": {"type": ["string", "null"]},
            "isHomeDelivery": {"type": "boolean"},
            "deliveryAddress": {"type": ["string", "null"]},
            "pickupTime": {"type": ["string", "null"]},
            "orderReadyForConfirmation": {"type": "boolean"},
            "orderItems": {
                "type": "array",
                "items": {
                    "type": "object",
                    "properties": {
                        "productId": {"type": "integer"},
                        "productName": {"type": "string"},
                        "quantity": {"type": "number"},
                        "unit": {"type": "string"},
                        "unitPrice": {"type": "number"},
                    },
                    "required": ["productId", "productName", "quantity", "unit", "unitPrice"],
                    "additionalProperties": False,
                },
            },
        },
        "required": [
            "replyText",
            "detectedLanguageCode",
            "isCodeMixed",
            "intent",
            "stockProductId",
            "stockAction",
            "stockQuantity",
            "stockAmbiguous",
            "stockNote",
            "customerName",
            "customerPhone",
            "isHomeDelivery",
            "deliveryAddress",
            "pickupTime",
            "orderReadyForConfirmation",
            "orderItems",
        ],
        "additionalProperties": False,
    },
}


class SarvamNotConfiguredError(RuntimeError):
    pass


class SarvamServiceError(RuntimeError):
    pass


def _is_transient_sarvam_error(exc: Exception) -> bool:
    if isinstance(exc, (httpx.TimeoutException, httpx.ConnectError, TimeoutError)):
        return True
    if isinstance(exc, ApiError):
        return exc.status_code in {408, 429, 500, 502, 503, 504}
    return False


def _parse_json_content(raw: str) -> Dict[str, Any]:
    cleaned = raw.strip()
    if cleaned.startswith("```"):
        lines = cleaned.splitlines()
        if len(lines) >= 3:
            cleaned = "\n".join(lines[1:-1]).strip()
    return json.loads(cleaned)


def _call_sarvam_chat(
    messages: List[Dict[str, str]],
    *,
    response_format: Optional[Dict[str, Any]] = None,
    max_tokens: int = 1600,
) -> str:
    settings = get_settings()
    if not settings.SARVAM_API_KEY:
        raise SarvamNotConfiguredError("SARVAM_API_KEY is not configured in backend/.env.")

    from sarvamai import SarvamAI

    client = SarvamAI(api_subscription_key=settings.SARVAM_API_KEY, timeout=30.0)
    models_to_try = [PRIMARY_LLM_MODEL, FALLBACK_LLM_MODEL]
    last_exc: Optional[Exception] = None

    for idx, model_id in enumerate(models_to_try):
        try:
            kwargs: Dict[str, Any] = {
                "model": model_id,
                "messages": messages,
                "max_tokens": max_tokens,
                "temperature": 0.4,
            }
            if model_id == FALLBACK_LLM_MODEL:
                kwargs["reasoning_effort"] = None
            if response_format is not None:
                kwargs["response_format"] = response_format

            response = client.chat.completions(**kwargs)
            content = (response.choices[0].message.content or "").strip() if response.choices else ""
            if not content:
                raise SarvamServiceError(f"{model_id} returned an empty response.")
            return content
        except Exception as exc:
            last_exc = exc
            if idx == 0 and _is_transient_sarvam_error(exc):
                logger.warning("Primary %s failed (%s); failing over to %s", model_id, exc, FALLBACK_LLM_MODEL)
                continue
            raise SarvamServiceError(f"Sarvam AI request failed: {exc}") from exc

    raise SarvamServiceError(f"Sarvam AI request failed: {last_exc}")


def process_assistant_turn(
    mode: str,
    user_message: str,
    preferred_language_code: str,
    shop: Optional[Dict[str, Any]],
    products: List[Dict[str, Any]],
    recent_transcript: List[Dict[str, str]],
) -> Dict[str, Any]:
    catalog_text = (
        "EMPTY INVENTORY: The shop has not added any products yet. Do NOT invent or assume any products, prices, or order items. Tell the user the shop has not added any products yet."
        if not products
        else "\n".join(
            f"- id={p['id']} | name={p['name']} | price=Rs.{p['price']}/{p['unit']} | stock={p['quantity']} {p['unit']} | status={p.get('verification_status', 'ESTIMATED')}"
            for p in products
        )
    )
    if shop:
        shop_info = (
            f"Shop: {shop.get('shop_name', 'ApniDukan')}, Town: {shop.get('village_or_town', '')}, "
            f"Hours: {shop.get('opening_hour', '08:00')}-{shop.get('closing_hour', '21:30')}, "
            f"HomeDelivery: {shop.get('home_delivery_available', True)}, StorePickup: {shop.get('store_pickup_available', True)}"
        )
    else:
        shop_info = "Shop profile unavailable."

    history_block = "\n".join(
        f"{t.get('role', 'USER')}: {t.get('text', '')}" for t in recent_transcript[-6:]
    )
    lang_entry = get_language(preferred_language_code) if preferred_language_code != "auto" else None
    if lang_entry is None:
        lang_instruction = "AUTO-DETECT the user's language and reply in the exact same language/script."
    else:
        lang_instruction = (
            f"Preferred reply language: {lang_entry.english_name} ({lang_entry.code}). "
            "Keep code-mixed words natural if user mixes languages."
        )

    user_prompt = (
        f"MODE: {mode}\n"
        f"{lang_instruction}\n"
        f"{shop_info}\n\n"
        f"SHOP CATALOG:\n{catalog_text}\n\n"
        f"RECENT CONVERSATION:\n{history_block}\n\n"
        f"LATEST USER MESSAGE:\n{user_message}"
    )

    raw_json = _call_sarvam_chat(
        messages=[
            {"role": "system", "content": _SYSTEM_PROMPT},
            {"role": "user", "content": user_prompt},
        ],
        response_format={"type": "json_schema", "json_schema": _ASSISTANT_TURN_SCHEMA},
    )

    try:
        parsed = _parse_json_content(raw_json)
    except json.JSONDecodeError as exc:
        raise SarvamServiceError(f"Sarvam AI returned invalid JSON: {exc}") from exc

    reply_text = (parsed.get("replyText") or "").strip() or "Please repeat that."
    detected_lang = (parsed.get("detectedLanguageCode") or "").strip() or (
        preferred_language_code if preferred_language_code != "auto" else "hi-Latn"
    )
    is_code_mixed = bool(parsed.get("isCodeMixed", False))
    intent = (parsed.get("intent") or "GENERAL_HELP").strip()

    products_by_id = {int(p["id"]): p for p in products}

    stock_action = (parsed.get("stockAction") or "NONE").strip()
    stock_pid = parsed.get("stockProductId")
    stock_qty = parsed.get("stockQuantity")
    stock_ambiguous = bool(parsed.get("stockAmbiguous", False))
    stock_note = (parsed.get("stockNote") or "").strip()
    matched_product = products_by_id.get(int(stock_pid)) if stock_pid else None

    proposed_stock = None
    if intent == "STOCK_UPDATE" and stock_action != "NONE" and matched_product is not None:
        qty_val = max(0.0, float(stock_qty or 0.0))
        proposed_stock = {
            "product_id": int(matched_product["id"]),
            "product_name": matched_product["name"],
            "action": stock_action,
            "quantity": qty_val,
            "unit": matched_product["unit"],
            "is_ambiguous": stock_ambiguous,
            "note": stock_note or f"{stock_action} {qty_val} {matched_product['unit']}",
        }

    parsed_items = []
    for item in parsed.get("orderItems") or []:
        pid = item.get("productId")
        catalog_prod = products_by_id.get(int(pid)) if pid is not None else None
        qty = float(item.get("quantity") or 0.0)
        if catalog_prod is not None and qty > 0.0:
            if mode == "CUSTOMER" and float(catalog_prod["quantity"]) <= 0.0:
                continue
            # Always trust catalog price and unit, never LLM output.
            parsed_items.append(
                {
                    "product_id": int(catalog_prod["id"]),
                    "product_name": catalog_prod["name"],
                    "unit": catalog_prod["unit"],
                    "quantity": qty,
                    "unit_price": float(catalog_prod["price"]),
                }
            )

    proposed_order = None
    if mode == "CUSTOMER" and products and parsed_items:
        default_delivery = bool(shop.get("home_delivery_available", False)) if shop else False
        proposed_order = {
            "customer_name": (parsed.get("customerName") or "").strip(),
            "customer_phone": (parsed.get("customerPhone") or "").strip(),
            "is_home_delivery": bool(parsed.get("isHomeDelivery", default_delivery)),
            "delivery_address": (parsed.get("deliveryAddress") or "").strip(),
            "pickup_time": (parsed.get("pickupTime") or "").strip(),
            "ready_for_confirmation": bool(parsed.get("orderReadyForConfirmation", False)),
            "items": parsed_items,
        }

    return {
        "reply_text": reply_text,
        "detected_language_code": detected_lang,
        "intent": intent,
        "is_code_mixed": is_code_mixed,
        "proposed_stock_update": proposed_stock,
        "proposed_order_draft": proposed_order,
    }


def generate_assistant_reply(
    mode: str,
    message: str,
    preferred_language: str,
    catalog: List[Dict[str, Any]],
    shop_context: Dict[str, Any],
) -> Dict[str, Any]:
    outcome = process_assistant_turn(
        mode=mode,
        user_message=message,
        preferred_language_code=preferred_language,
        shop=shop_context,
        products=catalog,
        recent_transcript=[],
    )
    order_draft = outcome.get("proposed_order_draft")
    requires_confirmation = bool(
        outcome.get("proposed_stock_update") is not None
        or (order_draft is not None and order_draft.get("ready_for_confirmation"))
        or mode == "CUSTOMER"
    )
    return {
        "reply_text": outcome["reply_text"],
        "detected_language": outcome["detected_language_code"],
        "intent": outcome["intent"],
        "requires_confirmation": requires_confirmation,
    }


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
