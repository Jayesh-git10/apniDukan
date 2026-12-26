"""Product CRUD routes with strict shop_id tenant isolation and owner-only mutations."""
from typing import List

from fastapi import APIRouter, Depends, HTTPException, Query, status
from sqlalchemy.orm import Session

from app.core.dependencies import AuthContext, get_current_auth, require_shop_owner
from app.database import get_db
from app.models.models import InventoryTransaction, Notification, Product, StockVerificationStatus
from app.schemas.schemas import ProductCreate, ProductOut, ProductUpdate

router = APIRouter(prefix="/products", tags=["products"])


@router.get("", response_model=List[ProductOut])
def list_products(
    q: str = Query(default=""),
    auth: AuthContext = Depends(get_current_auth),
    db: Session = Depends(get_db),
):
    query = db.query(Product).filter(Product.shop_id == auth.shop.id)
    if q.strip():
        query = query.filter(Product.name.ilike(f"%{q.strip()}%"))
    return query.order_by(Product.name.asc()).all()


@router.post("", response_model=ProductOut, status_code=status.HTTP_201_CREATED)
def create_product(
    payload: ProductCreate,
    auth: AuthContext = Depends(require_shop_owner),
    db: Session = Depends(get_db),
):
    product = Product(shop_id=auth.shop.id, **payload.model_dump())
    db.add(product)
    db.flush()
    db.add(
        InventoryTransaction(
            shop_id=auth.shop.id,
            product_id=product.id,
            delta_quantity=product.quantity,
            previous_quantity=0.0,
            new_quantity=product.quantity,
            source="MANUAL",
            confirmed_by_user=True,
            note="Initial stock added by owner",
        )
    )
    db.commit()
    db.refresh(product)
    return product


@router.patch("/{product_id}", response_model=ProductOut)
def update_product(
    product_id: int,
    payload: ProductUpdate,
    auth: AuthContext = Depends(require_shop_owner),
    db: Session = Depends(get_db),
):
    product = db.query(Product).filter(Product.id == product_id).first()
    if not product:
        raise HTTPException(status_code=404, detail="Product not found.")
    if product.shop_id != auth.shop.id:
        raise HTTPException(status_code=403, detail="Access denied: product belongs to another shop.")

    prev_qty = product.quantity
    updates = payload.model_dump(exclude_none=True)
    if "verification_status" in updates:
        allowed_vs = {v.value for v in StockVerificationStatus}
        if updates["verification_status"] not in allowed_vs:
            raise HTTPException(status_code=400, detail=f"Invalid verification_status. Allowed: {sorted(allowed_vs)}")
    for field, value in updates.items():
        if isinstance(value, str):
            value = value.strip()
        setattr(product, field, value)

    if "quantity" in updates and product.quantity != prev_qty:
        db.add(
            InventoryTransaction(
                shop_id=auth.shop.id,
                product_id=product.id,
                delta_quantity=product.quantity - prev_qty,
                previous_quantity=prev_qty,
                new_quantity=product.quantity,
                source="MANUAL",
                confirmed_by_user=True,
                note="Edited product quantity",
            )
        )
        if product.quantity <= product.low_stock_threshold:
            db.add(
                Notification(
                    shop_id=auth.shop.id,
                    kind="LOW_STOCK",
                    title=f"Low stock: {product.name}",
                    body=f"{product.quantity} {product.unit} remaining (threshold {product.low_stock_threshold}).",
                )
            )

    db.commit()
    db.refresh(product)
    return product


@router.delete("/{product_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_product(
    product_id: int,
    auth: AuthContext = Depends(require_shop_owner),
    db: Session = Depends(get_db),
):
    product = db.query(Product).filter(Product.id == product_id).first()
    if not product:
        raise HTTPException(status_code=404, detail="Product not found.")
    if product.shop_id != auth.shop.id:
        raise HTTPException(status_code=403, detail="Access denied: product belongs to another shop.")
    db.delete(product)
    db.commit()
