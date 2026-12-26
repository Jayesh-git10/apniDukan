"""Order creation, status updates, and WhatsApp notification trigger routes."""
import json
import logging
from typing import List

import httpx
from fastapi import APIRouter, Depends, HTTPException, Request, status
from sqlalchemy.orm import Session

from app.core.dependencies import AuthContext, get_current_auth
from app.database import get_db
from app.core.language_registry import get_language
from app.models.models import Customer, Order, OrderStatus, Shop
from app.schemas.schemas import OrderCreate, OrderOut, OrderStatusUpdate
from app.services.sarvam_voice_agents_service import (
    SarvamVoiceAgentsError,
    confirmation_result,
    ensure_voice_agents_configured,
    normalize_indian_phone_number,
    queue_order_confirmation_call,
    verify_campaign_webhook,
    webhook_has_more_attempts,
)
from app.services.shop_tools import (
    apply_voice_order_confirmation,
    create_pending_confirmation_order,
)
from app.services.whatsapp_service import send_whatsapp_message

router = APIRouter(prefix="/orders", tags=["orders"])
logger = logging.getLogger(__name__)


@router.get("", response_model=List[OrderOut])
def list_orders(auth: AuthContext = Depends(get_current_auth), db: Session = Depends(get_db)):
    return (
        db.query(Order)
        .filter(Order.shop_id == auth.shop.id)
        .order_by(Order.created_at.desc())
        .all()
    )


@router.post("", response_model=OrderOut, status_code=status.HTTP_202_ACCEPTED)
async def create_shop_order(
    payload: OrderCreate,
    auth: AuthContext = Depends(get_current_auth),
    db: Session = Depends(get_db),
):
    try:
        ensure_voice_agents_configured()
    except SarvamVoiceAgentsError as exc:
        raise HTTPException(status_code=503, detail=str(exc)) from exc
    try:
        normalize_indian_phone_number(payload.customer_phone)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    if not get_language(payload.language_code):
        raise HTTPException(status_code=400, detail="Unsupported order language code.")

    try:
        order = create_pending_confirmation_order(
            db=db,
            shop=auth.shop,
            customer_name=payload.customer_name,
            customer_phone=payload.customer_phone,
            items=[item.model_dump() for item in payload.items],
            is_home_delivery=payload.is_home_delivery,
            delivery_address=payload.delivery_address,
            pickup_time=payload.pickup_time,
            language_code=payload.language_code,
        )
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc

    customer = db.query(Customer).filter(Customer.id == order.customer_id).first()
    if not customer:
        raise HTTPException(status_code=500, detail="Order customer could not be loaded.")
    try:
        cohort = await queue_order_confirmation_call(order, customer, auth.shop)
    except SarvamVoiceAgentsError as exc:
        order.confirmation_call_status = "failed"
        db.commit()
        raise HTTPException(
            status_code=502,
            detail=(
                f"Order #{order.id} is pending and was not placed because the confirmation "
                f"call could not be queued. Retry with POST /api/v1/orders/{order.id}/confirmation-call."
            ),
        ) from exc
    order.confirmation_call_status = str(cohort["status"])
    order.sarvam_confirmation_cohort_id = str(cohort["cohort_id"])
    db.commit()
    db.refresh(order)
    return order


@router.post("/{order_id}/confirmation-call", response_model=OrderOut)
async def retry_confirmation_call(
    order_id: int,
    auth: AuthContext = Depends(get_current_auth),
    db: Session = Depends(get_db),
):
    order = db.query(Order).filter(
        Order.shop_id == auth.shop.id,
        Order.id == order_id,
    ).first()
    if not order:
        raise HTTPException(status_code=404, detail="Order not found.")
    if order.status != OrderStatus.PENDING_CUSTOMER_CONFIRMATION.value:
        raise HTTPException(status_code=409, detail="This order is no longer awaiting customer confirmation.")
    if order.confirmation_call_status not in {"failed", "not_requested"}:
        raise HTTPException(status_code=409, detail="A confirmation call is already queued or in progress.")

    customer = db.query(Customer).filter(Customer.id == order.customer_id).first()
    if not customer:
        raise HTTPException(status_code=500, detail="Order customer could not be loaded.")
    try:
        cohort = await queue_order_confirmation_call(order, customer, auth.shop)
    except SarvamVoiceAgentsError as exc:
        order.confirmation_call_status = "failed"
        db.commit()
        raise HTTPException(status_code=502, detail="Could not queue the confirmation call.") from exc
    order.confirmation_call_status = str(cohort["status"])
    order.sarvam_confirmation_cohort_id = str(cohort["cohort_id"])
    db.commit()
    db.refresh(order)
    return order


@router.post("/webhooks/sarvam")
async def sarvam_campaign_webhook(request: Request, db: Session = Depends(get_db)):
    raw_body = await request.body()
    signature = request.headers.get("Sarvam-Signature", "")
    timestamp = request.headers.get("Sarvam-Timestamp", "")
    if not verify_campaign_webhook(raw_body, signature, timestamp):
        raise HTTPException(status_code=401, detail="Invalid Sarvam webhook signature.")
    try:
        payload = json.loads(raw_body)
    except (json.JSONDecodeError, UnicodeDecodeError) as exc:
        raise HTTPException(status_code=400, detail="Invalid webhook JSON.") from exc
    if not isinstance(payload, dict):
        raise HTTPException(status_code=400, detail="Invalid webhook payload.")
    try:
        order_id = int(payload.get("user_identifier", ""))
    except (TypeError, ValueError) as exc:
        raise HTTPException(status_code=400, detail="Webhook has no valid order identifier.") from exc

    order = db.query(Order).filter(Order.id == order_id).first()
    if not order:
        raise HTTPException(status_code=404, detail="Order not found.")
    if order.status != OrderStatus.PENDING_CUSTOMER_CONFIRMATION.value:
        return {"processed": False, "reason": "Order confirmation has already been resolved."}
    if str(payload.get("cohort_id", "")) != order.sarvam_confirmation_cohort_id:
        raise HTTPException(status_code=409, detail="Webhook cohort does not match the active confirmation call.")
    customer = db.query(Customer).filter(Customer.id == order.customer_id).first()
    try:
        caller_number = normalize_indian_phone_number(str(payload.get("user_phone_number", "")))
        expected_number = normalize_indian_phone_number(customer.phone if customer else "")
    except ValueError as exc:
        raise HTTPException(status_code=400, detail="Webhook customer phone is invalid.") from exc
    if caller_number != expected_number:
        raise HTTPException(status_code=400, detail="Webhook phone does not match the pending order.")

    if webhook_has_more_attempts(payload):
        order.confirmation_call_status = "retrying"
        db.commit()
        return {"processed": True, "status": "retrying"}

    confirmed = confirmation_result(payload)
    try:
        finalized_order = apply_voice_order_confirmation(db, order.id, confirmed is True)
    except ValueError as exc:
        raise HTTPException(status_code=409, detail=str(exc)) from exc
    if finalized_order is None:
        return {"processed": False, "reason": "Order confirmation has already been resolved."}
    if confirmed is None:
        finalized_order.confirmation_call_status = "unconfirmed"
        db.commit()
    if confirmed is True:
        try:
            shop = db.query(Shop).filter(Shop.id == finalized_order.shop_id).first()
            if not shop:
                raise HTTPException(status_code=500, detail="Order shop could not be loaded.")
            wa_result = await send_whatsapp_message(
                recipient_phone=customer.phone,
                message_text=(
                    f"{shop.shop_name}: Order #{finalized_order.id} confirmed. "
                    f"Total: Rs.{finalized_order.total_amount}."
                ),
            )
            finalized_order.whatsapp_status = wa_result.get("status", "pending")
            db.commit()
        except httpx.HTTPError:
            logger.error("WhatsApp notification failed for confirmed order %s.", finalized_order.id)
            finalized_order.whatsapp_status = "failed"
            db.commit()
    return {"processed": True, "status": finalized_order.status}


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
    if (
        order.status == OrderStatus.PENDING_CUSTOMER_CONFIRMATION.value
        and payload.status != OrderStatus.CANCELLED.value
    ):
        raise HTTPException(status_code=409, detail="Order can only be placed after customer voice confirmation.")
    order.status = payload.status
    db.commit()
    db.refresh(order)
    return order
