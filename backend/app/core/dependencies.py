"""Tenant-isolated FastAPI auth dependencies enforcing shop_id scoping on every request."""
from dataclasses import dataclass

import jwt
from fastapi import Depends, HTTPException, status
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from sqlalchemy.orm import Session

from app.core.security import decode_access_token
from app.database import get_db
from app.models.models import Shop, User

_bearer = HTTPBearer(auto_error=False)


@dataclass
class AuthContext:
    user: User
    shop: Shop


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
    shop = db.query(Shop).filter(Shop.id == shop_id, Shop.owner_user_id == user_id).first()
    if not user or not shop:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Tenant access denied.")
    return AuthContext(user=user, shop=shop)
