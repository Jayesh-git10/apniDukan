"""Sarvam Voice Agents campaign integration for customer order confirmations."""
import hashlib
import hmac
import re
import time
from typing import Any, Dict
from urllib.parse import quote

import httpx

from app.core.config import get_settings
from app.core.language_registry import get_language
from app.models.models import Customer, Order, Shop


class SarvamVoiceAgentsError(RuntimeError):
    pass


def ensure_voice_agents_configured() -> None:
    settings = get_settings()
    required = (
        settings.SARVAM_VOICE_AGENTS_API_KEY,
        settings.SARVAM_VOICE_ORG_ID,
        settings.SARVAM_VOICE_WORKSPACE_ID,
        settings.SARVAM_VOICE_CAMPAIGN_ID,
        settings.SARVAM_VOICE_WEBHOOK_SIGNING_SECRET,
    )
    if not all(required):
        raise SarvamVoiceAgentsError(
            "Sarvam Voice Agents is not fully configured in backend/.env."
        )


def normalize_indian_phone_number(phone: str) -> str:
    if not re.fullmatch(r"\+?[\d\s()-]+", phone.strip()):
        raise ValueError("Customer phone must be a valid 10-digit Indian mobile number.")
    digits = re.sub(r"\D", "", phone)
    if len(digits) == 10 and digits[0] in "6789":
        return f"+91{digits}"
    if len(digits) == 12 and digits.startswith("91") and digits[2] in "6789":
        return f"+{digits}"
    raise ValueError("Customer phone must be a valid 10-digit Indian mobile number.")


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


async def queue_order_confirmation_call(order: Order, customer: Customer, shop: Shop) -> Dict[str, Any]:
    ensure_voice_agents_configured()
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
    if payload.get("completion_status") != "completed":
        return None
    if payload.get("connectivity_status") != "connected":
        return None
    variables = payload.get("output_agent_variables")
    if not isinstance(variables, dict):
        return None
    result = str(variables.get("order_confirmed", "")).strip().lower()
    if result == "yes":
        return True
    if result == "no":
        return False
    return None


def webhook_has_more_attempts(payload: Dict[str, Any]) -> bool:
    return bool(payload.get("next_action_status"))
