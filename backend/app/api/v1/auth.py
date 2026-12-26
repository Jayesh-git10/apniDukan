"""Authentication routes: separate role-locked owner & customer flows with backend-controlled RBAC."""
from fastapi import APIRouter, Depends, HTTPException, Request, status
from sqlalchemy.orm import Session

from app.core.dependencies import AuthContext, get_current_auth
from app.core.security import create_access_token, hash_password, verify_password
from app.database import get_db
from app.models.models import Customer, Shop, ShopOperatingHours, User, UserRole
from app.schemas.schemas import (
    CustomerRegisterRequest,
    LoginRequest,
    OwnerRegisterRequest,
    RegisterRequest,
    TokenResponse,
    UserMeResponse,
)

router = APIRouter(prefix="/auth", tags=["auth"])


def _build_token_response(user: User, shop: Shop) -> TokenResponse:
    role = user.role or UserRole.CUSTOMER.value
    token = create_access_token(subject=str(user.id), shop_id=shop.id, role=role)
    return TokenResponse(
        access_token=token,
        user_id=user.id,
        shop_id=shop.id,
        role=role,
        owner_name=user.owner_name,
        phone=user.phone or user.identifier,
        identifier=user.identifier,
        shop_name=shop.shop_name,
    )


def _create_owner_account(
    db: Session,
    *,
    identifier: str,
    password: str,
    owner_name: str,
    shop_name: str,
    phone_number: str,
    address: str,
    village_or_town: str,
    pin_code: str,
    ui_language: str,
    home_delivery_available: bool,
    store_pickup_available: bool,
) -> TokenResponse:
    norm_id = identifier.strip().lower()
    if db.query(User).filter(User.identifier == norm_id).first():
        raise HTTPException(status_code=409, detail="Account already exists for this phone/email.")
    if not shop_name.strip():
        raise HTTPException(status_code=400, detail="shop_name is required for Shop Owner registration.")

    phone = (phone_number or norm_id).strip()
    user = User(
        identifier=norm_id,
        owner_name=owner_name.strip(),
        password_hash=hash_password(password),
        role=UserRole.SHOP_OWNER.value,
        phone=phone,
        ui_language=ui_language,
    )
    db.add(user)
    db.flush()

    # New shops always start with zero products (completely empty inventory).
    shop = Shop(
        owner_user_id=user.id,
        shop_name=shop_name.strip(),
        owner_name=owner_name.strip(),
        phone_number=phone,
        address=address.strip(),
        village_or_town=village_or_town.strip(),
        pin_code=pin_code.strip(),
        home_delivery_available=home_delivery_available,
        store_pickup_available=store_pickup_available,
    )
    db.add(shop)
    db.flush()
    user.shop_id = shop.id

    for day in range(7):
        db.add(
            ShopOperatingHours(
                shop_id=shop.id,
                day_of_week=day,
                open_time="08:00",
                close_time="21:30",
                is_closed=False,
            )
        )

    db.commit()
    db.refresh(user)
    db.refresh(shop)
    return _build_token_response(user, shop)


def _create_customer_account(
    db: Session,
    *,
    identifier: str,
    password: str,
    customer_name: str,
    phone_number: str,
    shop_id: int | None,
    ui_language: str,
) -> TokenResponse:
    norm_id = identifier.strip().lower()
    if db.query(User).filter(User.identifier == norm_id).first():
        raise HTTPException(status_code=409, detail="Account already exists for this phone/email.")

    shop = (
        db.query(Shop).filter(Shop.id == shop_id).first()
        if shop_id
        else db.query(Shop).order_by(Shop.id.asc()).first()
    )
    if not shop:
        raise HTTPException(status_code=404, detail="Target shop not found for customer registration.")

    phone = (phone_number or norm_id).strip()
    user = User(
        identifier=norm_id,
        owner_name=customer_name.strip(),
        password_hash=hash_password(password),
        role=UserRole.CUSTOMER.value,
        phone=phone,
        shop_id=shop.id,
        ui_language=ui_language,
    )
    db.add(user)
    db.flush()

    existing_customer = (
        db.query(Customer).filter(Customer.shop_id == shop.id, Customer.phone == phone).first()
    )
    if not existing_customer:
        db.add(Customer(shop_id=shop.id, name=customer_name.strip(), phone=phone))

    db.commit()
    db.refresh(user)
    return _build_token_response(user, shop)


async def _reject_injected_role(request: Request) -> None:
    try:
        raw = await request.json()
    except Exception:
        return
    if isinstance(raw, dict) and "role" in raw and raw["role"] is not None:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Role cannot be assigned or modified by client requests.",
        )


def _authenticate_user(db: Session, payload: LoginRequest, expected_role: str | None = None) -> TokenResponse:
    norm_id = payload.identifier.strip().lower()
    user = db.query(User).filter(User.identifier == norm_id).first()
    if not user or not verify_password(payload.password, user.password_hash):
        raise HTTPException(status_code=401, detail="Invalid credentials.")

    role = user.role or UserRole.SHOP_OWNER.value
    if expected_role and role != expected_role:
        label = "Shop Owner" if role == UserRole.SHOP_OWNER.value else "Customer"
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail=f"This account is registered as a {label}. Use the {label} login endpoint.",
        )

    if role == UserRole.CUSTOMER.value:
        shop = db.query(Shop).filter(Shop.id == user.shop_id).first() if user.shop_id else None
    else:
        shop = db.query(Shop).filter(Shop.owner_user_id == user.id).first()

    if not shop:
        raise HTTPException(status_code=404, detail="Shop not found for account.")
    return _build_token_response(user, shop)


@router.post("/owner/register", response_model=TokenResponse, status_code=status.HTTP_201_CREATED)
async def register_owner(
    payload: OwnerRegisterRequest,
    request: Request,
    db: Session = Depends(get_db),
):
    await _reject_injected_role(request)
    return _create_owner_account(
        db,
        identifier=payload.identifier,
        password=payload.password,
        owner_name=payload.owner_name,
        shop_name=payload.shop_name,
        phone_number=payload.phone_number,
        address=payload.address,
        village_or_town=payload.village_or_town,
        pin_code=payload.pin_code,
        ui_language=payload.ui_language,
        home_delivery_available=payload.home_delivery_available,
        store_pickup_available=payload.store_pickup_available,
    )


@router.post("/owner/login", response_model=TokenResponse)
def login_owner(payload: LoginRequest, db: Session = Depends(get_db)):
    return _authenticate_user(db, payload, expected_role=UserRole.SHOP_OWNER.value)


@router.post("/customer/register", response_model=TokenResponse, status_code=status.HTTP_201_CREATED)
async def register_customer(
    payload: CustomerRegisterRequest,
    request: Request,
    db: Session = Depends(get_db),
):
    await _reject_injected_role(request)
    return _create_customer_account(
        db,
        identifier=payload.identifier,
        password=payload.password,
        customer_name=payload.customer_name,
        phone_number=payload.phone_number,
        shop_id=payload.shop_id,
        ui_language=payload.ui_language,
    )


@router.post("/customer/login", response_model=TokenResponse)
def login_customer(payload: LoginRequest, db: Session = Depends(get_db)):
    return _authenticate_user(db, payload, expected_role=UserRole.CUSTOMER.value)


@router.post("/register", response_model=TokenResponse, status_code=status.HTTP_201_CREATED)
def register(payload: RegisterRequest, db: Session = Depends(get_db)):
    # Legacy shared endpoint: strictly least-privilege (CUSTOMER only).
    # Clients cannot escalate to SHOP_OWNER via payload.role; owners must use /auth/owner/register.
    if payload.role is not None and payload.role.strip().upper() != UserRole.CUSTOMER.value:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Self-assigned role escalation is not allowed. Use /api/v1/auth/owner/register for Shop Owner accounts.",
        )
    return _create_customer_account(
        db,
        identifier=payload.identifier,
        password=payload.password,
        customer_name=payload.owner_name,
        phone_number=payload.phone_number,
        shop_id=payload.shop_id,
        ui_language=payload.ui_language,
    )


@router.post("/login", response_model=TokenResponse)
def login(payload: LoginRequest, db: Session = Depends(get_db)):
    return _authenticate_user(db, payload, expected_role=None)


@router.get("/me", response_model=UserMeResponse)
def get_me(auth: AuthContext = Depends(get_current_auth)):
    return UserMeResponse(
        id=auth.user.id,
        identifier=auth.user.identifier,
        owner_name=auth.user.owner_name,
        role=auth.role,
        phone=auth.user.phone or auth.user.identifier,
        shop_id=auth.shop.id,
        shop_name=auth.shop.shop_name,
    )
