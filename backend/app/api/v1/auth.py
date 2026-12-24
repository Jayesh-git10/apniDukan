"""Authentication routes: register shopkeeper + shop, login, profile."""
from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy.orm import Session

from app.core.security import create_access_token, hash_password, verify_password
from app.database import get_db
from app.models.models import Shop, ShopOperatingHours, User
from app.schemas.schemas import LoginRequest, RegisterRequest, TokenResponse

router = APIRouter(prefix="/auth", tags=["auth"])


@router.post("/register", response_model=TokenResponse, status_code=status.HTTP_201_CREATED)
def register(payload: RegisterRequest, db: Session = Depends(get_db)):
    norm_id = payload.identifier.strip().lower()
    if db.query(User).filter(User.identifier == norm_id).first():
        raise HTTPException(status_code=409, detail="Account already exists for this phone/email.")

    user = User(
        identifier=norm_id,
        owner_name=payload.owner_name.strip(),
        password_hash=hash_password(payload.password),
        ui_language=payload.ui_language,
    )
    db.add(user)
    db.flush()

    shop = Shop(
        owner_user_id=user.id,
        shop_name=payload.shop_name.strip(),
        owner_name=payload.owner_name.strip(),
        phone_number=payload.phone_number.strip() or norm_id,
        address=payload.address.strip(),
        village_or_town=payload.village_or_town.strip(),
        pin_code=payload.pin_code.strip(),
        home_delivery_available=payload.home_delivery_available,
        store_pickup_available=payload.store_pickup_available,
    )
    db.add(shop)
    db.flush()

    for day in range(7):
        db.add(ShopOperatingHours(shop_id=shop.id, day_of_week=day, open_time="08:00", close_time="21:30", is_closed=False))

    db.commit()
    token = create_access_token(subject=str(user.id), shop_id=shop.id)
    return TokenResponse(access_token=token, shop_id=shop.id)


@router.post("/login", response_model=TokenResponse)
def login(payload: LoginRequest, db: Session = Depends(get_db)):
    norm_id = payload.identifier.strip().lower()
    user = db.query(User).filter(User.identifier == norm_id).first()
    if not user or not verify_password(payload.password, user.password_hash):
        raise HTTPException(status_code=401, detail="Invalid credentials.")
    shop = db.query(Shop).filter(Shop.owner_user_id == user.id).first()
    if not shop:
        raise HTTPException(status_code=404, detail="Shop not found for account.")
    token = create_access_token(subject=str(user.id), shop_id=shop.id)
    return TokenResponse(access_token=token, shop_id=shop.id)
