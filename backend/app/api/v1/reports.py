"""Sales reporting & inventory insights routes."""
from datetime import datetime, timedelta, timezone

from fastapi import APIRouter, Depends, Query
from sqlalchemy.orm import Session

from app.core.dependencies import AuthContext, require_shop_owner
from app.database import get_db
from app.models.models import Order, OrderStatus, Product

router = APIRouter(prefix="/reports", tags=["reports"])


@router.get("/summary")
def sales_summary(
    days: int = Query(default=7, ge=1, le=365),
    auth: AuthContext = Depends(require_shop_owner),
    db: Session = Depends(get_db),
):
    cutoff = datetime.now(timezone.utc) - timedelta(days=days)
    orders = (
        db.query(Order)
        .filter(
            Order.shop_id == auth.shop.id,
            Order.created_at >= cutoff,
            Order.status != OrderStatus.CANCELLED.value,
            Order.status != OrderStatus.PENDING_CUSTOMER_CONFIRMATION.value,
        )
        .all()
    )
    products = db.query(Product).filter(Product.shop_id == auth.shop.id).all()
    total_revenue = round(sum(o.total_amount for o in orders), 2)
    low_stock_count = sum(1 for p in products if p.quantity <= p.low_stock_threshold)
    estimated_count = sum(1 for p in products if p.verification_status != "VERIFIED")
    return {
        "period_days": days,
        "total_revenue": total_revenue,
        "total_orders": len(orders),
        "products_total": len(products),
        "low_stock_count": low_stock_count,
        "estimated_stock_count": estimated_count,
    }
