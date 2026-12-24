"""WhatsApp Cloud API notification service for order confirmations and status updates."""
from typing import Any, Dict

import httpx

from app.core.config import get_settings


async def send_whatsapp_message(recipient_phone: str, message_text: str) -> Dict[str, Any]:
    settings = get_settings()
    if not settings.WHATSAPP_ACCESS_TOKEN or not settings.WHATSAPP_PHONE_NUMBER_ID:
        return {
            "sent": False,
            "status": "awaiting_configuration",
            "detail": "WHATSAPP_ACCESS_TOKEN or WHATSAPP_PHONE_NUMBER_ID missing in backend/.env.",
        }

    url = f"https://graph.facebook.com/v21.0/{settings.WHATSAPP_PHONE_NUMBER_ID}/messages"
    headers = {
        "Authorization": f"Bearer {settings.WHATSAPP_ACCESS_TOKEN}",
        "Content-Type": "application/json",
    }
    payload = {
        "messaging_product": "whatsapp",
        "to": recipient_phone.replace("+", "").strip(),
        "type": "text",
        "text": {"body": message_text},
    }
    async with httpx.AsyncClient(timeout=15.0) as client:
        resp = await client.post(url, headers=headers, json=payload)
        resp.raise_for_status()
        return {"sent": True, "status": "delivered_to_cloud_api", "response": resp.json()}
