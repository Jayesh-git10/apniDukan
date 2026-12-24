"""Pydantic v2 request and response schemas for ApniDukan FastAPI endpoints."""
from datetime import datetime
from typing import List, Optional

from pydantic import BaseModel, Field


class RegisterRequest(BaseModel):
    identifier: str = Field(..., min_length=3, max_length=160)
    password: str = Field(..., min_length=6, max_length=128)
    owner_name: str = Field(..., min_length=1, max_length=120)
    shop_name: str = Field(..., min_length=1, max_length=160)
    phone_number: str = ""
    address: str = ""
    village_or_town: str = ""
    pin_code: str = ""
    ui_language: str = "hi-Latn"
    home_delivery_available: bool = True
    store_pickup_available: bool = True


class LoginRequest(BaseModel):
    identifier: str
    password: str


class TokenResponse(BaseModel):
    access_token: str
    token_type: str = "bearer"
    shop_id: int


class ShopUpdateRequest(BaseModel):
    shop_name: Optional[str] = None
    address: Optional[str] = None
    village_or_town: Optional[str] = None
    pin_code: Optional[str] = None
    home_delivery_available: Optional[bool] = None
    store_pickup_available: Optional[bool] = None
    conversation_language: Optional[str] = None
    preferred_voice_gender: Optional[str] = None


class ProductCreate(BaseModel):
    name: str = Field(..., min_length=1, max_length=160)
    category_name: str = "Grocery"
    price: float = Field(..., ge=0)
    unit: str = "kg"
    quantity: float = Field(..., ge=0)
    low_stock_threshold: float = Field(default=5.0, ge=0)
    verification_status: str = "ESTIMATED"


class ProductOut(BaseModel):
    id: int
    shop_id: int
    name: str
    category_name: str
    price: float
    unit: str
    quantity: float
    low_stock_threshold: float
    verification_status: str
    model_config = {"from_attributes": True}


class StockAdjustRequest(BaseModel):
    product_id: int
    new_quantity: float = Field(..., ge=0)
    mark_verified: bool = False
    source: str = "MANUAL"
    confirmed_by_user: bool = True
    note: str = ""


class OrderItemCreate(BaseModel):
    product_id: int
    quantity: float = Field(..., gt=0)


class OrderCreate(BaseModel):
    customer_name: str = Field(..., min_length=1)
    customer_phone: str = Field(..., min_length=5)
    is_home_delivery: bool = False
    delivery_address: str = ""
    pickup_time: str = ""
    language_code: str = "hi-Latn"
    explicit_customer_confirmation: bool = False
    items: List[OrderItemCreate]


class OrderStatusUpdate(BaseModel):
    status: str


class OrderOut(BaseModel):
    id: int
    shop_id: int
    customer_id: int
    status: str
    is_home_delivery: bool
    delivery_address: str
    pickup_time: str
    total_amount: float
    requires_approval: bool
    stock_warning: str
    whatsapp_status: str
    created_at: datetime
    model_config = {"from_attributes": True}


class AssistantChatRequest(BaseModel):
    mode: str = "CUSTOMER"  # SHOPKEEPER | CUSTOMER
    message: str = Field(..., min_length=1)
    preferred_language: str = "auto"
    voice_gender: str = "default"


class AssistantChatResponse(BaseModel):
    reply_text: str
    detected_language: str
    intent: str
    requires_confirmation: bool = False
    tts_provider: str = "sarvam_bulbul"
    tts_fallback_note: Optional[str] = None
