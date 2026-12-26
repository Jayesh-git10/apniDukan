"""Sarvam Voice Agents calling integration for customer order confirmations.

Supports both:
1. Instant Outbound Call API (preferred for individual per-order calls — no campaign ID required):
   POST https://apps.sarvam.ai/api/outbounds/v1/orgs/{org_id}/workspaces/{workspace_id}/outbounds
2. Campaign Cohort Stream API (legacy/bulk mode when SARVAM_VOICE_CAMPAIGN_ID is configured):
   POST https://apps.sarvam.ai/api/scheduling/v1/orgs/{org_id}/workspaces/{workspace_id}/campaigns/{campaign_id}/cohorts/stream
"""
import hashlib
import hmac
import re
import time
from typing import Any, Dict, Optional
from urllib.parse import quote

import httpx

from app.core.config import get_settings
from app.core.language_registry import get_language
from app.models.models import Customer, Order, Shop


class SarvamVoiceAgentsError(RuntimeError):
    pass


def ensure_voice_agents_configured() -> None:
    settings = get_settings()
    if (
        settings.is_exotel_voicebot_configured()
        or settings.is_instant_outbound_configured()
        or settings.is_campaign_configured()
    ):
        return
    raise SarvamVoiceAgentsError(
        "Voice calling is not fully configured in backend/.env. "
        "Set EXOTEL_VOICEBOT_APP_ID (recommended for Exotel + Sarvam Voicebot flow), "
        "or configure Sarvam Instant Outbound / Campaign credentials."
    )


def _to_exotel_local_number(phone: str) -> str:
    digits = re.sub(r"\D", "", phone)
    if len(digits) == 12 and digits.startswith("91"):
        return f"0{digits[2:]}"
    if len(digits) == 11 and digits.startswith("0"):
        return digits
    if len(digits) == 10:
        return f"0{digits}"
    raise ValueError(f"Invalid Indian phone number for Exotel: {phone}")


async def _queue_exotel_voicebot_call(order: Order, customer: Customer, shop: Shop) -> Dict[str, Any]:
    """Place an outbound call via Exotel Connect-to-App so it goes straight into the Voicebot applet."""
    settings = get_settings()
    user_phone = normalize_indian_phone_number(customer.phone)
    agent_phone = normalize_agent_phone_number(settings.effective_agent_phone_number())
    script = build_order_confirmation_script(order, customer, shop)

    subdomain = settings.EXOTEL_SUBDOMAIN.strip().removeprefix("https://").removeprefix("http://").rstrip("/")
    url = f"https://{subdomain}/v1/Accounts/{quote(settings.EXOTEL_ACCOUNT_SID, safe='')}/Calls/connect.json"
    app_url = f"http://my.exotel.com/{settings.EXOTEL_ACCOUNT_SID}/exoml/start_voice/{settings.EXOTEL_VOICEBOT_APP_ID.strip()}"
    form_data = {
        "From": _to_exotel_local_number(user_phone),
        "CallerId": _to_exotel_local_number(agent_phone),
        "Url": app_url,
    }

    try:
        async with httpx.AsyncClient(timeout=20.0) as client:
            response = await client.post(
                url,
                auth=(settings.EXOTEL_API_KEY, settings.EXOTEL_API_TOKEN),
                data=form_data,
            )
    except httpx.HTTPError as exc:
        raise SarvamVoiceAgentsError("Could not submit the Exotel Voicebot confirmation call.") from exc

    if response.is_error:
        raise SarvamVoiceAgentsError(
            f"Exotel rejected the confirmation call (HTTP {response.status_code})."
        )
    try:
        result = response.json()
    except ValueError as exc:
        raise SarvamVoiceAgentsError("Exotel returned an invalid response.") from exc

    call_info = result.get("Call") if isinstance(result, dict) else None
    call_sid = call_info.get("Sid") if isinstance(call_info, dict) else None
    if not call_sid:
        raise SarvamVoiceAgentsError("Exotel response did not include a Call Sid.")

    return {
        "call_sid": str(call_sid),
        "cohort_id": str(call_sid),
        "status": "queued",
        "mode": "exotel_voicebot",
        "confirmation_script": script,
    }


def normalize_indian_phone_number(phone: str) -> str:
    if not re.fullmatch(r"\+?[\d\s()-]+", phone.strip()):
        raise ValueError("Customer phone must be a valid 10-digit Indian mobile number.")
    digits = re.sub(r"\D", "", phone)
    if len(digits) == 10 and digits[0] in "6789":
        return f"+91{digits}"
    if len(digits) == 12 and digits.startswith("91") and digits[2] in "6789":
        return f"+{digits}"
    raise ValueError("Customer phone must be a valid 10-digit Indian mobile number.")


def normalize_agent_phone_number(phone: str) -> str:
    cleaned = phone.strip()
    digits = re.sub(r"\D", "", cleaned)
    if cleaned.startswith("+") and len(digits) >= 10:
        return f"+{digits}"
    if len(digits) == 11 and digits.startswith("0"):
        return f"+91{digits[1:]}"
    if len(digits) == 10:
        return f"+91{digits}"
    if len(digits) == 12 and digits.startswith("91"):
        return f"+{digits}"
    raise ValueError("Agent/Exotel virtual phone number is invalid.")


def build_order_confirmation_script(order: Order, customer: Customer, shop: Shop) -> str:
    item_lines = [
        f"{item.quantity:g} {item.unit} of {item.product_name} at Rs.{item.unit_price:.2f} each"
        for item in order.items
    ]
    items_text = "; ".join(item_lines)
    fulfillment = "home delivery" if order.is_home_delivery else "store pickup"
    if order.pickup_time and not order.is_home_delivery:
        fulfillment += f" at {order.pickup_time}"
    language = get_language(order.language_code)
    if not language:
        raise ValueError(f"Unsupported language code: {order.language_code}")

    return (
        f"Hello {customer.name}. This is {shop.shop_name} calling to confirm your order. "
        f"The order is {items_text}. The total is Rs.{order.total_amount:.2f} for {fulfillment}. "
        f"Please clearly say yes to place this order, or no to cancel it. "
        f"Speak in {language.english_name}. Do not place the order unless the customer clearly says yes."
    )


def _build_instant_webhook_config(order: Order, customer_phone: str) -> Optional[Dict[str, Any]]:
    settings = get_settings()
    metadata = {
        "order_id": str(order.id),
        "customer_phone": customer_phone,
    }
    if settings.SARVAM_VOICE_WEBHOOK_ID.strip():
        return {
            "webhook_id": settings.SARVAM_VOICE_WEBHOOK_ID.strip(),
            "metadata": metadata,
        }
    base_url = settings.BACKEND_BASE_URL.strip().rstrip("/")
    if base_url.startswith("https://"):
        return {
            "url": f"{base_url}/api/v1/orders/webhooks/sarvam",
            "metadata": metadata,
        }
    return None


async def _queue_instant_outbound_call(order: Order, customer: Customer, shop: Shop) -> Dict[str, Any]:
    settings = get_settings()
    user_phone = normalize_indian_phone_number(customer.phone)
    agent_phone = normalize_agent_phone_number(settings.effective_agent_phone_number())
    script = build_order_confirmation_script(order, customer, shop)
    language = get_language(order.language_code)
    if not language:
        raise ValueError(f"Unsupported language code: {order.language_code}")

    order_lines = [
        f"{item.quantity:g} {item.unit} {item.product_name}"
        for item in order.items
    ]
    fulfillment = "home delivery" if order.is_home_delivery else "store pickup"
    if order.pickup_time and not order.is_home_delivery:
        fulfillment += f" at {order.pickup_time}"

    url = (
        "https://apps.sarvam.ai/api/outbounds/v1/orgs/"
        f"{quote(settings.SARVAM_VOICE_ORG_ID, safe='')}/workspaces/"
        f"{quote(settings.SARVAM_VOICE_WORKSPACE_ID, safe='')}/outbounds"
    )
    payload: Dict[str, Any] = {
        "app_config": {
            "app_id": settings.SARVAM_VOICE_APP_ID.strip(),
            "app_version": int(settings.SARVAM_VOICE_APP_VERSION),
            "app_type": "agent",
            "connection_config": {
                "connection_id": settings.SARVAM_VOICE_CONNECTION_ID.strip(),
                "agent_phone_number": agent_phone,
            },
            "agent_variables": {
                "call_summary": "",
                "confirmation_script": script,
                "customer_name": customer.name,
                "fulfillment_method": fulfillment,
                "order_confirmed": "",
                "order_id": str(order.id),
                "order_items": "; ".join(order_lines),
                "order_total": f"{order.total_amount:.2f}",
                "shop_name": shop.shop_name,
                "user_name": customer.name,
            },
            "app_overrides": {
                "initial_bot_message": (
                    f"Namaste {customer.name}! Main {shop.shop_name} se bol raha hoon "
                    f"aapke order #{order.id} ki confirmation ke liye."
                ),
            },
        },
        "user_config": {
            "user_phone_number": user_phone,
        },
        "webhook_config": _build_instant_webhook_config(order, user_phone),
    }

    try:
        async with httpx.AsyncClient(timeout=20.0) as client:
            response = await client.post(
                url,
                json=payload,
                headers={"X-API-Key": settings.SARVAM_VOICE_AGENTS_API_KEY},
            )
    except httpx.HTTPError as exc:
        raise SarvamVoiceAgentsError("Could not submit the instant outbound confirmation call.") from exc

    if response.is_error:
        raise SarvamVoiceAgentsError(
            f"Sarvam Instant Outbound rejected the call (HTTP {response.status_code})."
        )
    try:
        result = response.json()
    except ValueError as exc:
        raise SarvamVoiceAgentsError("Sarvam Instant Outbound returned an invalid response.") from exc

    attempt_id = result.get("attempt_id") if isinstance(result, dict) else None
    if not attempt_id:
        raise SarvamVoiceAgentsError("Sarvam Instant Outbound response did not include an attempt_id.")

    return {
        "attempt_id": str(attempt_id),
        "cohort_id": str(attempt_id),
        "status": "queued",
        "mode": "instant_outbound",
        "confirmation_script": script,
    }


async def _queue_campaign_call(order: Order, customer: Customer, shop: Shop) -> Dict[str, Any]:
    settings = get_settings()
    phone_number = normalize_indian_phone_number(customer.phone)
    script = build_order_confirmation_script(order, customer, shop)
    language = get_language(order.language_code)
    if not language:
        raise ValueError(f"Unsupported language code: {order.language_code}")
    order_lines = [
        f"{item.quantity:g} {item.unit} {item.product_name}"
        for item in order.items
    ]
    url = (
        "https://apps.sarvam.ai/api/scheduling/v1/orgs/"
        f"{quote(settings.SARVAM_VOICE_ORG_ID, safe='')}/workspaces/"
        f"{quote(settings.SARVAM_VOICE_WORKSPACE_ID, safe='')}/campaigns/"
        f"{quote(settings.SARVAM_VOICE_CAMPAIGN_ID, safe='')}/cohorts/stream"
    )
    payload = {
        "name": f"order-{order.id}",
        "users": [
            {
                "user_phone_number": phone_number,
                "user_identifier": str(order.id),
                "app_overrides": {
                    "initial_language_name": "English" if language.code == "en" else language.english_name,
                },
                "app_variables": {
                    "order_id": str(order.id),
                    "customer_name": customer.name,
                    "shop_name": shop.shop_name,
                    "order_items": "; ".join(order_lines),
                    "order_total": f"{order.total_amount:.2f}",
                    "fulfillment_method": "home delivery" if order.is_home_delivery else "store pickup",
                    "confirmation_script": script,
                },
            }
        ],
    }

    try:
        async with httpx.AsyncClient(timeout=20.0) as client:
            response = await client.post(
                url,
                json=payload,
                headers={"X-API-Key": settings.SARVAM_VOICE_AGENTS_API_KEY},
            )
    except httpx.HTTPError as exc:
        raise SarvamVoiceAgentsError("Could not submit the order confirmation call.") from exc

    if response.is_error:
        raise SarvamVoiceAgentsError(
            f"Sarvam Voice Agents rejected the order confirmation call (HTTP {response.status_code})."
        )
    try:
        result = response.json()
    except ValueError as exc:
        raise SarvamVoiceAgentsError("Sarvam Voice Agents returned an invalid response.") from exc
    cohort_id = result.get("cohort_id") if isinstance(result, dict) else None
    if not cohort_id:
        raise SarvamVoiceAgentsError("Sarvam Voice Agents response did not include a cohort ID.")
    if result.get("status") not in {"processing", "completed"}:
        raise SarvamVoiceAgentsError("Sarvam Voice Agents did not accept the confirmation cohort.")
    return result


async def queue_order_confirmation_call(order: Order, customer: Customer, shop: Shop) -> Dict[str, Any]:
    ensure_voice_agents_configured()
    settings = get_settings()
    if settings.is_exotel_voicebot_configured():
        return await _queue_exotel_voicebot_call(order, customer, shop)
    if settings.is_instant_outbound_configured():
        return await _queue_instant_outbound_call(order, customer, shop)
    return await _queue_campaign_call(order, customer, shop)


def verify_campaign_webhook(
    raw_body: bytes,
    signature: str,
    timestamp: str,
    *,
    now: float | None = None,
) -> bool:
    settings = get_settings()
    if not settings.SARVAM_VOICE_WEBHOOK_SIGNING_SECRET:
        return False
    try:
        timestamp_seconds = int(timestamp)
    except (TypeError, ValueError):
        return False
    current_time = time.time() if now is None else now
    if timestamp_seconds > current_time + 30 or current_time - timestamp_seconds > 300:
        return False

    expected_signature = hmac.new(
        settings.SARVAM_VOICE_WEBHOOK_SIGNING_SECRET.encode(),
        f"{timestamp}.".encode() + raw_body,
        hashlib.sha256,
    ).hexdigest()
    return hmac.compare_digest(f"sha256={expected_signature}", signature)


def confirmation_result(payload: Dict[str, Any]) -> bool | None:
    is_instant_payload = bool(payload.get("attempt_id")) and "completion_status" not in payload
    if is_instant_payload:
        call_status = str(
            payload.get("outcome") or payload.get("status") or payload.get("connectivity_status") or ""
        ).strip().lower()
        if call_status != "connected":
            return None
        variables = payload.get("agent_variables") or payload.get("output_agent_variables")
    else:
        if payload.get("completion_status") != "completed":
            return None
        if payload.get("connectivity_status") != "connected":
            return None
        variables = payload.get("output_agent_variables") or payload.get("agent_variables")

    if not isinstance(variables, dict):
        return None
    raw_value = variables.get("order_confirmed")
    if raw_value is None:
        raw_value = variables.get("confirmation_status", "")
    result = str(raw_value).strip().lower()
    if result in {"yes", "confirmed"}:
        return True
    if result in {"no", "cancelled", "rejected"}:
        return False
    return None


def webhook_has_more_attempts(payload: Dict[str, Any]) -> bool:
    return bool(payload.get("next_action_status"))
