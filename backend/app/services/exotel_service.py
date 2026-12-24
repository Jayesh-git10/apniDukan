"""Exotel telephony webhook handler for shop-specific virtual numbers and call routing."""
from typing import Any, Dict

from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.models.models import CallLog, Shop


def handle_incoming_call(db: Session, call_sid: str, caller: str, virtual_number: str) -> Dict[str, Any]:
    settings = get_settings()
    configured = all([settings.EXOTEL_ACCOUNT_SID, settings.EXOTEL_API_KEY, settings.EXOTEL_API_TOKEN])
    shop = db.query(Shop).filter(Shop.exotel_virtual_number == virtual_number).first()
    if not shop:
        return {
            "routed": False,
            "configured": configured,
            "detail": f"No shop mapped to virtual number {virtual_number}.",
        }
    existing = db.query(CallLog).filter(CallLog.exotel_call_sid == call_sid).first()
    if not existing:
        db.add(
            CallLog(
                shop_id=shop.id,
                exotel_call_sid=call_sid,
                caller_number=caller,
                detected_language=shop.conversation_language,
                status="received",
            )
        )
        db.commit()
    return {
        "routed": True,
        "configured": configured,
        "shop_id": shop.id,
        "shop_name": shop.shop_name,
        "conversation_language": shop.conversation_language,
    }
