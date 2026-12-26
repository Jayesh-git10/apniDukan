"""Tenant-isolated & role-based FastAPI auth dependencies."""
from dataclasses import dataclass

import jwt
from fastapi import Depends, HTTPException, status
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from sqlalchemy.orm import Session

from app.core.security import decode_access_token
from app.database import get_db
from app.models.models import Shop, User, UserRole

_bearer = HTTPBearer(auto_error=False)


@dataclass
class AuthContext:
    user: User
    shop: Shop
    role: str = UserRole.SHOP_OWNER.value


def get_current_auth(
    credentials: HTTPAuthorizationCredentials = Depends(_bearer),
    db: Session = Depends(get_db),
) -> AuthContext:
    if credentials is None:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Authorization token required.")
    try:
        payload = decode_access_token(credentials.credentials)
        user_id = int(payload["sub"])
        shop_id = int(payload["shop_id"])
    except (jwt.PyJWTError, KeyError, ValueError, RuntimeError):
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Invalid or expired token.")

    user = db.query(User).filter(User.id == user_id).first()
    if not user:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Tenant access denied.")

    effective_role = user.role or UserRole.SHOP_OWNER.value
    token_role = payload.get("role")
    if token_role and token_role != effective_role:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Token role mismatch.")

    if effective_role == UserRole.CUSTOMER.value:
        shop = db.query(Shop).filter(Shop.id == shop_id).first()
        if not shop or user.shop_id != shop.id:
            raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Customer shop access denied.")
    else:
        shop = db.query(Shop).filter(Shop.id == shop_id, Shop.owner_user_id == user_id).first()
        if not shop:
            raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Tenant access denied.")

    return AuthContext(user=user, shop=shop, role=effective_role)


def require_shop_owner(auth: AuthContext = Depends(get_current_auth)) -> AuthContext:
    if auth.role != UserRole.SHOP_OWNER.value:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Shop owner role is required for this action.",
        )
    return auth
