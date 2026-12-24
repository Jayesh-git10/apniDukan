"""Customer management routes."""
from fastapi import APIRouter, Depends
from sqlalchemy.orm import Session

from app.core.dependencies import AuthContext, get_current_auth
from app.database import get_db
from app.models.models import Customer

router = APIRouter(prefix="/customers", tags=["customers"])


@router.get("")
def list_customers(auth: AuthContext = Depends(get_current_auth), db: Session = Depends(get_db)):
    customers = (
        db.query(Customer)
        .filter(Customer.shop_id == auth.shop.id)
        .order_by(Customer.last_order_at.desc())
        .all()
    )
    return [
        {
            "id": c.id,
            "name": c.name,
            "phone": c.phone,
            "total_spent": c.total_spent,
            "order_count": c.order_count,
            "last_order_at": c.last_order_at.isoformat() if c.last_order_at else None,
        }
        for c in customers
    ]
