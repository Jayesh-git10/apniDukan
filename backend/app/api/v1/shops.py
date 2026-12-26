"""Shop directory, profile, & operating hours routes."""
from typing import List

from fastapi import APIRouter, Depends
from sqlalchemy.orm import Session

from app.core.dependencies import AuthContext, get_current_auth, require_shop_owner
from app.database import get_db
from app.models.models import Shop
from app.schemas.schemas import ShopPublicOut, ShopUpdateRequest

router = APIRouter(prefix="/shops", tags=["shops"])


@router.get("", response_model=List[ShopPublicOut])
def list_public_shops(db: Session = Depends(get_db)):
    """Public non-sensitive shop directory so customers can pick a shop before signup."""
    return db.query(Shop).order_by(Shop.id.asc()).all()


@router.get("/me")
def get_my_shop(auth: AuthContext = Depends(get_current_auth)):
    s = auth.shop
    return {
        "id": s.id,
        "shop_name": s.shop_name,
        "owner_name": s.owner_name,
        "phone_number": s.phone_number,
        "address": s.address,
        "village_or_town": s.village_or_town,
        "pin_code": s.pin_code,
        "home_delivery_available": s.home_delivery_available,
        "store_pickup_available": s.store_pickup_available,
        "conversation_language": s.conversation_language,
        "preferred_voice_gender": s.preferred_voice_gender,
    }


@router.patch("/me")
def update_my_shop(
    payload: ShopUpdateRequest,
    auth: AuthContext = Depends(require_shop_owner),
    db: Session = Depends(get_db),
):
    s = auth.shop
    for field, value in payload.model_dump(exclude_none=True).items():
        setattr(s, field, value)
    db.commit()
    db.refresh(s)
    return get_my_shop(auth)
