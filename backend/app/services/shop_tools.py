"""Secure backend domain tool functions — AI never accesses the DB directly."""
from datetime import datetime, timezone
from typing import Any, Dict, List

from sqlalchemy.orm import Session

from app.core.language_registry import get_language
from app.models.models import (
    Customer,
    InventoryTransaction,
    Notification,
    Order,
    OrderItem,
    OrderStatus,
    Product,
    Shop,
    StockVerificationStatus,
)


def get_products(db: Session, shop_id: int, query: str = "") -> List[Dict[str, Any]]:
    q = db.query(Product).filter(Product.shop_id == shop_id)
    if query.strip():
        q = q.filter(Product.name.ilike(f"%{query.strip()}%"))
    return [
        {
            "id": p.id,
            "name": p.name,
            "category": p.category_name,
            "price": p.price,
            "unit": p.unit,
            "quantity": p.quantity,
            "verification_status": p.verification_status,
        }
        for p in q.order_by(Product.name.asc()).all()
    ]


def check_inventory(db: Session, shop_id: int, product_id: int) -> Dict[str, Any]:
    p = db.query(Product).filter(Product.shop_id == shop_id, Product.id == product_id).first()
    if not p:
        return {"found": False, "error": "Product not found for this shop."}
    return {
        "found": True,
        "product_id": p.id,
        "name": p.name,
        "quantity": p.quantity,
        "unit": p.unit,
        "low_stock": p.quantity <= p.low_stock_threshold,
        "verification_status": p.verification_status,
    }


def get_product_price(db: Session, shop_id: int, product_id: int) -> Dict[str, Any]:
    p = db.query(Product).filter(Product.shop_id == shop_id, Product.id == product_id).first()
    if not p:
        return {"found": False, "error": "Product not found."}
    return {"found": True, "product_id": p.id, "name": p.name, "price": p.price, "unit": p.unit}


def update_inventory(
    db: Session,
    shop_id: int,
    product_id: int,
    new_quantity: float,
    source: str = "MANUAL",
    mark_verified: bool = False,
    confirmed_by_user: bool = True,
    note: str = "",
) -> Dict[str, Any]:
    p = db.query(Product).filter(Product.shop_id == shop_id, Product.id == product_id).first()
    if not p:
        raise ValueError("Product not found in this shop.")
    prev = p.quantity
    safe_qty = max(0.0, float(new_quantity))
    p.quantity = safe_qty
    if mark_verified:
        p.verification_status = StockVerificationStatus.VERIFIED.value
    tx = InventoryTransaction(
        shop_id=shop_id,
        product_id=p.id,
        delta_quantity=safe_qty - prev,
        previous_quantity=prev,
        new_quantity=safe_qty,
        source=source,
        confirmed_by_user=confirmed_by_user,
        note=note,
    )
    db.add(tx)
    if safe_qty <= p.low_stock_threshold:
        db.add(
            Notification(
                shop_id=shop_id,
                kind="LOW_STOCK",
                title=f"Low stock: {p.name}",
                body=f"{safe_qty} {p.unit} remaining (threshold {p.low_stock_threshold}).",
            )
        )
    db.commit()
    db.refresh(p)
    return {"product_id": p.id, "name": p.name, "previous": prev, "new_quantity": safe_qty, "unit": p.unit}


def request_shopkeeper_approval(db: Session, shop_id: int, order_id: int, reason: str) -> None:
    order = db.query(Order).filter(Order.shop_id == shop_id, Order.id == order_id).first()
    if not order:
        return
    order.status = OrderStatus.PENDING_APPROVAL.value
    order.requires_approval = True
    order.stock_warning = reason
    db.add(
        Notification(
            shop_id=shop_id,
            kind="APPROVAL_NEEDED",
            title=f"Approval needed for Order #{order.id}",
            body=reason,
        )
    )
    db.commit()


def create_order(
    db: Session,
    shop: Shop,
    customer_name: str,
    customer_phone: str,
    items: List[Dict[str, Any]],
    is_home_delivery: bool = False,
    delivery_address: str = "",
    pickup_time: str = "",
    language_code: str = "hi-Latn",
    explicit_customer_confirmation: bool = False,
) -> Order:
    if not explicit_customer_confirmation:
        raise ValueError("Order cannot be created without explicit customer confirmation.")
    if is_home_delivery and not shop.home_delivery_available:
        raise ValueError("Home delivery is disabled for this shop. Offer store pickup instead.")
    if not items:
        raise ValueError("Order must include at least one item.")

    now = datetime.now(timezone.utc)
    customer = db.query(Customer).filter(Customer.shop_id == shop.id, Customer.phone == customer_phone.strip()).first()
    if not customer:
        customer = Customer(shop_id=shop.id, name=customer_name.strip(), phone=customer_phone.strip(), total_spent=0.0, order_count=0)
        db.add(customer)
        db.flush()

    total = 0.0
    warnings: List[str] = []
    requires_approval = False
    order_items: List[OrderItem] = []

    for req in items:
        p = db.query(Product).filter(Product.shop_id == shop.id, Product.id == int(req["product_id"])).first()
        if not p:
            raise ValueError(f"Product ID {req['product_id']} not found in this shop.")
        qty = float(req["quantity"])
        if qty <= 0:
            raise ValueError("Item quantity must be positive.")
        if p.quantity < qty:
            requires_approval = True
            warnings.append(f"{p.name}: requested {qty} {p.unit}, only {p.quantity} available")
        if p.verification_status != StockVerificationStatus.VERIFIED.value:
            requires_approval = True
            warnings.append(f"{p.name}: estimated stock requires verification")
        line_total = round(qty * p.price, 2)
        total += line_total
        order_items.append(
            OrderItem(
                product_id=p.id,
                product_name=p.name,
                unit=p.unit,
                quantity=qty,
                unit_price=p.price,
                line_total=line_total,
            )
        )
        prev = p.quantity
        p.quantity = max(0.0, prev - qty)
        db.add(
            InventoryTransaction(
                shop_id=shop.id,
                product_id=p.id,
                delta_quantity=-qty,
                previous_quantity=prev,
                new_quantity=p.quantity,
                source="ORDER",
                confirmed_by_user=True,
                note=f"Customer order ({customer_phone})",
            )
        )

    order = Order(
        shop_id=shop.id,
        customer_id=customer.id,
        status=OrderStatus.PENDING_APPROVAL.value if requires_approval else OrderStatus.NEW.value,
        is_home_delivery=is_home_delivery,
        delivery_address=delivery_address,
        pickup_time=pickup_time,
        total_amount=round(total, 2),
        requires_approval=requires_approval,
        stock_warning="; ".join(warnings),
        language_code=language_code,
        created_at=now,
        updated_at=now,
    )
    order.items = order_items
    db.add(order)

    customer.total_spent += round(total, 2)
    customer.order_count += 1
    customer.last_order_at = now
    db.add(
        Notification(
            shop_id=shop.id,
            kind="APPROVAL_NEEDED" if requires_approval else "NEW_ORDER",
            title=f"New Order for {shop.shop_name}",
            body=f"{customer.name} ({customer.phone}) - Rs.{round(total, 2)}",
        )
    )
    db.commit()
    db.refresh(order)
    return order


def create_pending_confirmation_order(
    db: Session,
    shop: Shop,
    customer_name: str,
    customer_phone: str,
    items: List[Dict[str, Any]],
    is_home_delivery: bool = False,
    delivery_address: str = "",
    pickup_time: str = "",
    language_code: str = "hi-Latn",
) -> Order:
    if is_home_delivery and not shop.home_delivery_available:
        raise ValueError("Home delivery is disabled for this shop. Offer store pickup instead.")
    if not items:
        raise ValueError("Order must include at least one item.")
    if not get_language(language_code):
        raise ValueError(f"Unsupported language code: {language_code}")

    customer = db.query(Customer).filter(
        Customer.shop_id == shop.id,
        Customer.phone == customer_phone.strip(),
    ).first()
    if not customer:
        customer = Customer(
            shop_id=shop.id,
            name=customer_name.strip(),
            phone=customer_phone.strip(),
            total_spent=0.0,
            order_count=0,
        )
        db.add(customer)
        db.flush()

    total = 0.0
    order_items: List[OrderItem] = []
    for req in items:
        product = db.query(Product).filter(
            Product.shop_id == shop.id,
            Product.id == int(req["product_id"]),
        ).first()
        if not product:
            raise ValueError(f"Product ID {req['product_id']} not found in this shop.")
        quantity = float(req["quantity"])
        if quantity <= 0:
            raise ValueError("Item quantity must be positive.")
        line_total = round(quantity * product.price, 2)
        total += line_total
        order_items.append(
            OrderItem(
                product_id=product.id,
                product_name=product.name,
                unit=product.unit,
                quantity=quantity,
                unit_price=product.price,
                line_total=line_total,
            )
        )

    order = Order(
        shop_id=shop.id,
        customer_id=customer.id,
        status=OrderStatus.PENDING_CUSTOMER_CONFIRMATION.value,
        is_home_delivery=is_home_delivery,
        delivery_address=delivery_address,
        pickup_time=pickup_time,
        total_amount=round(total, 2),
        language_code=language_code,
        confirmation_call_status="queued",
    )
    order.items = order_items
    db.add(order)
    db.commit()
    db.refresh(order)
    return order


def apply_voice_order_confirmation(db: Session, order_id: int, confirmed: bool) -> Order | None:
    order = (
        db.query(Order)
        .filter(Order.id == order_id)
        .with_for_update()
        .first()
    )
    if not order or order.status != OrderStatus.PENDING_CUSTOMER_CONFIRMATION.value:
        return None

    if not confirmed:
        order.status = OrderStatus.CANCELLED.value
        order.confirmation_call_status = "not_confirmed"
        db.commit()
        db.refresh(order)
        return order

    customer = db.query(Customer).filter(Customer.id == order.customer_id).first()
    if not customer:
        raise ValueError("Order customer no longer exists.")

    warnings: List[str] = []
    requires_approval = False
    for item in order.items:
        product = db.query(Product).filter(
            Product.shop_id == order.shop_id,
            Product.id == item.product_id,
        ).first()
        if not product:
            raise ValueError(f"Product ID {item.product_id} no longer exists in this shop.")
        if product.quantity < item.quantity:
            requires_approval = True
            warnings.append(
                f"{product.name}: requested {item.quantity} {product.unit}, "
                f"only {product.quantity} available"
            )
        if product.verification_status != StockVerificationStatus.VERIFIED.value:
            requires_approval = True
            warnings.append(f"{product.name}: estimated stock requires verification")

        previous_quantity = product.quantity
        product.quantity = max(0.0, previous_quantity - item.quantity)
        db.add(
            InventoryTransaction(
                shop_id=order.shop_id,
                product_id=product.id,
                delta_quantity=-item.quantity,
                previous_quantity=previous_quantity,
                new_quantity=product.quantity,
                source="ORDER",
                confirmed_by_user=True,
                note=f"Customer order ({customer.phone})",
            )
        )

    now = datetime.now(timezone.utc)
    order.requires_approval = requires_approval
    order.stock_warning = "; ".join(warnings)
    order.status = (
        OrderStatus.PENDING_APPROVAL.value if requires_approval else OrderStatus.NEW.value
    )
    order.confirmation_call_status = "confirmed"
    customer.total_spent += order.total_amount
    customer.order_count += 1
    customer.last_order_at = now
    db.add(
        Notification(
            shop_id=order.shop_id,
            kind="APPROVAL_NEEDED" if requires_approval else "NEW_ORDER",
            title=f"New Order for {customer.name}",
            body=f"{customer.name} ({customer.phone}) - Rs.{order.total_amount}",
        )
    )
    db.commit()
    db.refresh(order)
    return order
