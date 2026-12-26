"""Order creation, customer scoping, cancellation, status updates, and voice confirmation routes."""
import json
import logging
import re
from typing import List, Optional

import httpx
from fastapi import APIRouter, Depends, HTTPException, Request, status
from sqlalchemy.orm import Session

from app.core.dependencies import AuthContext, get_current_auth, require_shop_owner
from app.core.language_registry import get_language
from app.database import get_db
from app.models.models import (
    Customer,
    InventoryTransaction,
    Order,
    OrderStatus,
    Product,
    Shop,
    UserRole,
)
from app.schemas.schemas import (
    OrderCancelRequest,
    OrderCreate,
    OrderItemOut,
    OrderOut,
    OrderStatusUpdate,
)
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

_CUSTOMER_CANCELLABLE_STATUSES = {
    OrderStatus.NEW.value,
    OrderStatus.PENDING_APPROVAL.value,
    OrderStatus.PENDING_CUSTOMER_CONFIRMATION.value,
}


def _phone_digits_tail(raw: str) -> str:
    digits = re.sub(r"\D", "", raw or "")
    return digits[-10:] if len(digits) >= 10 else digits


def _customer_own_tails(auth: AuthContext) -> set[str]:
    return {
        t
        for t in (_phone_digits_tail(auth.user.phone), _phone_digits_tail(auth.user.identifier))
        if t
    }


def _is_order_owned_by_customer(order: Order, customer: Customer | None, auth: AuthContext) -> bool:
    if order.shop_id != auth.shop.id or customer is None:
        return False
    own_tails = _customer_own_tails(auth)
    cust_tail = _phone_digits_tail(customer.phone)
    return bool(own_tails and cust_tail and cust_tail in own_tails)


def _to_order_out(order: Order, db: Session, customer: Customer | None = None) -> OrderOut:
    cust = customer or db.query(Customer).filter(Customer.id == order.customer_id).first()
    return OrderOut(
        id=order.id,
        shop_id=order.shop_id,
        customer_id=order.customer_id,
        customer_name=cust.name if cust else "",
        customer_phone=cust.phone if cust else "",
        status=order.status,
        is_home_delivery=order.is_home_delivery,
        delivery_address=order.delivery_address,
        pickup_time=order.pickup_time,
        total_amount=order.total_amount,
        requires_approval=order.requires_approval,
        stock_warning=order.stock_warning,
        whatsapp_status=order.whatsapp_status,
        confirmation_call_status=order.confirmation_call_status,
        created_at=order.created_at,
        items=[OrderItemOut.model_validate(item) for item in order.items],
    )


@router.get("", response_model=List[OrderOut])
def list_orders(auth: AuthContext = Depends(get_current_auth), db: Session = Depends(get_db)):
    orders = (
        db.query(Order)
        .filter(Order.shop_id == auth.shop.id)
        .order_by(Order.created_at.desc())
        .all()
    )
    customers_by_id = {
        c.id: c for c in db.query(Customer).filter(Customer.shop_id == auth.shop.id).all()
    }
    if auth.role == UserRole.SHOP_OWNER.value:
        return [_to_order_out(o, db, customers_by_id.get(o.customer_id)) for o in orders]

    own_tails = _customer_own_tails(auth)
    if not own_tails:
        return []
    matching_customer_ids = {
        cid for cid, c in customers_by_id.items() if _phone_digits_tail(c.phone) in own_tails
    }
    return [
        _to_order_out(o, db, customers_by_id.get(o.customer_id))
        for o in orders
        if o.customer_id in matching_customer_ids
    ]


@router.get("/{order_id}", response_model=OrderOut)
def get_order(
    order_id: int,
    auth: AuthContext = Depends(get_current_auth),
    db: Session = Depends(get_db),
):
    order = db.query(Order).filter(Order.id == order_id).first()
    if not order:
        raise HTTPException(status_code=404, detail="Order not found.")
    if order.shop_id != auth.shop.id:
        raise HTTPException(status_code=403, detail="Access denied: order belongs to another shop.")
    customer = db.query(Customer).filter(Customer.id == order.customer_id).first()
    if auth.role == UserRole.CUSTOMER.value and not _is_order_owned_by_customer(order, customer, auth):
        raise HTTPException(status_code=403, detail="Access denied: you can only view your own orders.")
    return _to_order_out(order, db, customer)


@router.post("", response_model=OrderOut, status_code=status.HTTP_202_ACCEPTED)
async def create_shop_order(
    payload: OrderCreate,
    auth: AuthContext = Depends(get_current_auth),
    db: Session = Depends(get_db),
):
    # Check real database inventory before accepting any order (never assume products exist).
    product_count = db.query(Product).filter(Product.shop_id == auth.shop.id).count()
    if product_count == 0:
        raise HTTPException(
            status_code=400,
            detail="The shop has not added any products yet.",
        )

    customer_name = payload.customer_name
    customer_phone = payload.customer_phone
    if auth.role == UserRole.CUSTOMER.value:
        own_tails = _customer_own_tails(auth)
        req_tail = _phone_digits_tail(payload.customer_phone)
        if req_tail and own_tails and req_tail not in own_tails:
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail="Customers can only place orders under their own phone number.",
            )
        customer_phone = auth.user.phone or auth.user.identifier
        customer_name = payload.customer_name.strip() or auth.user.owner_name

    # Reject unavailable/nonexistent/out-of-stock products strictly against DB inventory.
    if not payload.items:
        raise HTTPException(status_code=400, detail="Order must include at least one item.")
    for item in payload.items:
        prod = db.query(Product).filter(
            Product.shop_id == auth.shop.id,
            Product.id == item.product_id,
        ).first()
        if not prod:
            raise HTTPException(status_code=400, detail=f"Product ID {item.product_id} is unavailable in this shop.")
        if prod.quantity <= 0 or item.quantity > prod.quantity:
            raise HTTPException(
                status_code=400,
                detail=f"{prod.name}: requested {item.quantity} {prod.unit}, only {prod.quantity} {prod.unit} available.",
            )

    try:
        ensure_voice_agents_configured()
    except SarvamVoiceAgentsError as exc:
        raise HTTPException(status_code=503, detail=str(exc)) from exc
    try:
        normalize_indian_phone_number(customer_phone)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    if not get_language(payload.language_code):
        raise HTTPException(status_code=400, detail="Unsupported order language code.")

    try:
        order = create_pending_confirmation_order(
            db=db,
            shop=auth.shop,
            customer_name=customer_name,
            customer_phone=customer_phone,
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
    return _to_order_out(order, db, customer)


@router.post("/{order_id}/cancel", response_model=OrderOut)
def cancel_order(
    order_id: int,
    payload: Optional[OrderCancelRequest] = None,
    auth: AuthContext = Depends(get_current_auth),
    db: Session = Depends(get_db),
):
    order = db.query(Order).filter(Order.id == order_id).first()
    if not order:
        raise HTTPException(status_code=404, detail="Order not found.")
    if order.shop_id != auth.shop.id:
        raise HTTPException(status_code=403, detail="Access denied: order belongs to another shop.")

    customer = db.query(Customer).filter(Customer.id == order.customer_id).first()
    if auth.role == UserRole.CUSTOMER.value:
        if not _is_order_owned_by_customer(order, customer, auth):
            raise HTTPException(status_code=403, detail="Access denied: you can only cancel your own orders.")
        if order.status not in _CUSTOMER_CANCELLABLE_STATUSES:
            raise HTTPException(
                status_code=409,
                detail=f"Order in status '{order.status}' can no longer be cancelled by customer.",
            )
    elif order.status in {OrderStatus.COMPLETED.value, OrderStatus.CANCELLED.value}:
        raise HTTPException(status_code=409, detail=f"Order in status '{order.status}' cannot be cancelled.")

    previous_status = order.status
    order.status = OrderStatus.CANCELLED.value
    order.requires_approval = False

    # Restore stock only if inventory was already deducted (not pending voice confirmation).
    if previous_status != OrderStatus.PENDING_CUSTOMER_CONFIRMATION.value:
        for item in order.items:
            prod = db.query(Product).filter(
                Product.shop_id == order.shop_id,
                Product.id == item.product_id,
            ).first()
            if prod:
                prev_qty = prod.quantity
                prod.quantity = prev_qty + item.quantity
                db.add(
                    InventoryTransaction(
                        shop_id=order.shop_id,
                        product_id=prod.id,
                        delta_quantity=item.quantity,
                        previous_quantity=prev_qty,
                        new_quantity=prod.quantity,
                        source="ORDER",
                        confirmed_by_user=True,
                        note=f"Cancelled Order #{order.id}{(': ' + payload.reason) if (payload and payload.reason) else ''}",
                    )
                )

    db.commit()
    db.refresh(order)
    return _to_order_out(order, db, customer)


@router.post("/{order_id}/confirmation-call", response_model=OrderOut)
async def retry_confirmation_call(
    order_id: int,
    auth: AuthContext = Depends(require_shop_owner),
    db: Session = Depends(get_db),
):
    order = db.query(Order).filter(Order.id == order_id).first()
    if not order:
        raise HTTPException(status_code=404, detail="Order not found.")
    if order.shop_id != auth.shop.id:
        raise HTTPException(status_code=403, detail="Access denied: order belongs to another shop.")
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
    return _to_order_out(order, db, customer)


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

    is_instant_payload = bool(payload.get("attempt_id")) and "user_identifier" not in payload
    if is_instant_payload:
        webhook_cfg = payload.get("webhook_config") if isinstance(payload.get("webhook_config"), dict) else {}
        metadata = webhook_cfg.get("metadata") if isinstance(webhook_cfg.get("metadata"), dict) else {}
        raw_order_id = metadata.get("order_id", "")
        raw_tracking_id = str(payload.get("attempt_id", ""))
        user_cfg = payload.get("user_config") if isinstance(payload.get("user_config"), dict) else {}
        raw_phone = str(user_cfg.get("user_phone_number") or metadata.get("customer_phone") or "")
    else:
        raw_order_id = payload.get("user_identifier", "")
        raw_tracking_id = str(payload.get("cohort_id", ""))
        raw_phone = str(payload.get("user_phone_number", ""))

    try:
        order_id = int(raw_order_id)
    except (TypeError, ValueError) as exc:
        raise HTTPException(status_code=400, detail="Webhook has no valid order identifier.") from exc

    order = db.query(Order).filter(Order.id == order_id).first()
    if not order:
        raise HTTPException(status_code=404, detail="Order not found.")
    if order.status != OrderStatus.PENDING_CUSTOMER_CONFIRMATION.value:
        return {"processed": False, "reason": "Order confirmation has already been resolved."}
    if raw_tracking_id != order.sarvam_confirmation_cohort_id:
        raise HTTPException(status_code=409, detail="Webhook cohort/attempt ID does not match the active confirmation call.")
    customer = db.query(Customer).filter(Customer.id == order.customer_id).first()
    try:
        caller_number = normalize_indian_phone_number(raw_phone)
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
    auth: AuthContext = Depends(require_shop_owner),
    db: Session = Depends(get_db),
):
    valid_statuses = {s.value for s in OrderStatus}
    if payload.status not in valid_statuses:
        raise HTTPException(status_code=400, detail=f"Invalid order status. Allowed: {sorted(valid_statuses)}")
    order = db.query(Order).filter(Order.id == order_id).first()
    if not order:
        raise HTTPException(status_code=404, detail="Order not found.")
    if order.shop_id != auth.shop.id:
        raise HTTPException(status_code=403, detail="Access denied: order belongs to another shop.")
    if (
        order.status == OrderStatus.PENDING_CUSTOMER_CONFIRMATION.value
        and payload.status != OrderStatus.CANCELLED.value
    ):
        raise HTTPException(status_code=409, detail="Order can only be placed after customer voice confirmation.")
    order.status = payload.status
    db.commit()
    db.refresh(order)
    return _to_order_out(order, db)
