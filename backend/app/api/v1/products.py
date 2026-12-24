"""Product CRUD routes with strict shop_id isolation."""
from typing import List

from fastapi import APIRouter, Depends, HTTPException, Query, status
from sqlalchemy.orm import Session

from app.core.dependencies import AuthContext, get_current_auth
from app.database import get_db
from app.models.models import Product
from app.schemas.schemas import ProductCreate, ProductOut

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
    auth: AuthContext = Depends(get_current_auth),
    db: Session = Depends(get_db),
):
    product = Product(shop_id=auth.shop.id, **payload.model_dump())
    db.add(product)
    db.commit()
    db.refresh(product)
    return product


@router.delete("/{product_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_product(
    product_id: int,
    auth: AuthContext = Depends(get_current_auth),
    db: Session = Depends(get_db),
):
    product = db.query(Product).filter(Product.shop_id == auth.shop.id, Product.id == product_id).first()
    if not product:
        raise HTTPException(status_code=404, detail="Product not found.")
    db.delete(product)
    db.commit()
