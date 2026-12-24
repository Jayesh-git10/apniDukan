"""Order creation, status updates, and WhatsApp notification trigger routes."""
from typing import List

from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy.orm import Session

from app.core.dependencies import AuthContext, get_current_auth
from app.database import get_db
from app.models.models import Order, OrderStatus
from app.schemas.schemas import OrderCreate, OrderOut, OrderStatusUpdate
from app.services.shop_tools import create_order
from app.services.whatsapp_service import send_whatsapp_message

router = APIRouter(prefix="/orders", tags=["orders"])


@router.get("", response_model=List[OrderOut])
def list_orders(auth: AuthContext = Depends(get_current_auth), db: Session = Depends(get_db)):
    return (
        db.query(Order)
        .filter(Order.shop_id == auth.shop.id)
        .order_by(Order.created_at.desc())
        .all()
    )


@router.post("", response_model=OrderOut, status_code=status.HTTP_201_CREATED)
async def create_shop_order(
    payload: OrderCreate,
    auth: AuthContext = Depends(get_current_auth),
    db: Session = Depends(get_db),
):
    try:
        order = create_order(
            db=db,
            shop=auth.shop,
            customer_name=payload.customer_name,
            customer_phone=payload.customer_phone,
            items=[item.model_dump() for item in payload.items],
            is_home_delivery=payload.is_home_delivery,
            delivery_address=payload.delivery_address,
            pickup_time=payload.pickup_time,
            language_code=payload.language_code,
            explicit_customer_confirmation=payload.explicit_customer_confirmation,
        )
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc))

    wa_result = await send_whatsapp_message(
        recipient_phone=payload.customer_phone,
        message_text=f"{auth.shop.shop_name}: Order #{order.id} received. Total: Rs.{order.total_amount}.",
    )
    order.whatsapp_status = wa_result.get("status", "pending")
    db.commit()
    db.refresh(order)
    return order


@router.patch("/{order_id}/status", response_model=OrderOut)
def update_status(
    order_id: int,
    payload: OrderStatusUpdate,
    auth: AuthContext = Depends(get_current_auth),
    db: Session = Depends(get_db),
):
    valid_statuses = {s.value for s in OrderStatus}
    if payload.status not in valid_statuses:
        raise HTTPException(status_code=400, detail=f"Invalid order status. Allowed: {sorted(valid_statuses)}")
    order = db.query(Order).filter(Order.shop_id == auth.shop.id, Order.id == order_id).first()
    if not order:
        raise HTTPException(status_code=404, detail="Order not found.")
    order.status = payload.status
    db.commit()
    db.refresh(order)
    return order
