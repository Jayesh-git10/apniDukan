"""Twilio WhatsApp API notification service for order confirmations and status updates."""
from typing import Any, Dict

import httpx

from app.core.config import get_settings


def _format_whatsapp_address(phone: str) -> str:
    cleaned = phone.strip()
    if cleaned.startswith("whatsapp:"):
        return cleaned
    return f"whatsapp:{cleaned}" if cleaned.startswith("+") else f"whatsapp:+{cleaned}"


async def send_whatsapp_message(recipient_phone: str, message_text: str) -> Dict[str, Any]:
    settings = get_settings()
    if not all([settings.TWILIO_ACCOUNT_SID, settings.TWILIO_AUTH_TOKEN, settings.TWILIO_WHATSAPP_NUMBER]):
        return {
            "sent": False,
            "status": "awaiting_configuration",
            "detail": "TWILIO_ACCOUNT_SID, TWILIO_AUTH_TOKEN, or TWILIO_WHATSAPP_NUMBER missing in backend/.env.",
        }

    url = f"https://api.twilio.com/2010-04-01/Accounts/{settings.TWILIO_ACCOUNT_SID}/Messages.json"
    payload = {
        "From": _format_whatsapp_address(settings.TWILIO_WHATSAPP_NUMBER),
        "To": _format_whatsapp_address(recipient_phone),
        "Body": message_text,
    }
    async with httpx.AsyncClient(timeout=15.0) as client:
        resp = await client.post(
            url,
            auth=(settings.TWILIO_ACCOUNT_SID, settings.TWILIO_AUTH_TOKEN),
            data=payload,
        )
        resp.raise_for_status()
        return {"sent": True, "status": "delivered_to_twilio", "response": resp.json()}
