"""Inventory adjustment & audit log routes."""
from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.orm import Session

from app.core.dependencies import AuthContext, require_shop_owner
from app.database import get_db
from app.models.models import InventoryTransaction, Product
from app.schemas.schemas import StockAdjustRequest
from app.services.shop_tools import update_inventory

router = APIRouter(prefix="/inventory", tags=["inventory"])


@router.post("/adjust")
def adjust_stock(
    payload: StockAdjustRequest,
    auth: AuthContext = Depends(require_shop_owner),
    db: Session = Depends(get_db),
):
    product = db.query(Product).filter(Product.id == payload.product_id).first()
    if not product:
        raise HTTPException(status_code=404, detail="Product not found.")
    if product.shop_id != auth.shop.id:
        raise HTTPException(status_code=403, detail="Access denied: product belongs to another shop.")
    try:
        return update_inventory(
            db=db,
            shop_id=auth.shop.id,
            product_id=payload.product_id,
            new_quantity=payload.new_quantity,
            source=payload.source,
            mark_verified=payload.mark_verified,
            confirmed_by_user=payload.confirmed_by_user,
            note=payload.note,
        )
    except ValueError as exc:
        raise HTTPException(status_code=404, detail=str(exc))


@router.get("/audit-log")
def list_audit_log(
    auth: AuthContext = Depends(require_shop_owner),
    db: Session = Depends(get_db),
):
    txs = (
        db.query(InventoryTransaction)
        .filter(InventoryTransaction.shop_id == auth.shop.id)
        .order_by(InventoryTransaction.created_at.desc())
        .limit(100)
        .all()
    )
    return [
        {
            "id": t.id,
            "product_id": t.product_id,
            "delta_quantity": t.delta_quantity,
            "previous_quantity": t.previous_quantity,
            "new_quantity": t.new_quantity,
            "source": t.source,
            "confirmed_by_user": t.confirmed_by_user,
            "note": t.note,
            "created_at": t.created_at.isoformat(),
        }
        for t in txs
    ]
