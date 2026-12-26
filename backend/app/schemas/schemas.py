"""Pydantic v2 request and response schemas for ApniDukan FastAPI endpoints."""
from datetime import datetime
from typing import List, Optional

from pydantic import BaseModel, Field


class RegisterRequest(BaseModel):
    identifier: str = Field(..., min_length=3, max_length=160)
    password: str = Field(..., min_length=6, max_length=128)
    owner_name: str = Field(..., min_length=1, max_length=120)
    role: Optional[str] = None  # Legacy field: rejected if attempting privilege escalation
    shop_name: str = Field(default="", max_length=160)
    shop_id: Optional[int] = None
    phone_number: str = ""
    address: str = ""
    village_or_town: str = ""
    pin_code: str = ""
    ui_language: str = "hi-Latn"
    home_delivery_available: bool = True
    store_pickup_available: bool = True


class OwnerRegisterRequest(BaseModel):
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


class CustomerRegisterRequest(BaseModel):
    identifier: str = Field(..., min_length=3, max_length=160)
    password: str = Field(..., min_length=6, max_length=128)
    customer_name: str = Field(..., min_length=1, max_length=120)
    shop_id: Optional[int] = None
    phone_number: str = ""
    ui_language: str = "hi-Latn"


class LoginRequest(BaseModel):
    identifier: str
    password: str


class TokenResponse(BaseModel):
    access_token: str
    token_type: str = "bearer"
    user_id: int = 0
    shop_id: int
    role: str = "SHOP_OWNER"
    owner_name: str = ""
    phone: str = ""
    identifier: str = ""
    shop_name: str = ""


class UserMeResponse(BaseModel):
    id: int
    identifier: str
    owner_name: str
    role: str
    phone: str
    shop_id: Optional[int] = None
    shop_name: str = ""


class ShopPublicOut(BaseModel):
    id: int
    shop_name: str
    owner_name: str
    village_or_town: str
    home_delivery_available: bool
    store_pickup_available: bool
    model_config = {"from_attributes": True}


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


class ProductUpdate(BaseModel):
    name: Optional[str] = Field(default=None, min_length=1, max_length=160)
    category_name: Optional[str] = None
    price: Optional[float] = Field(default=None, ge=0)
    unit: Optional[str] = None
    quantity: Optional[float] = Field(default=None, ge=0)
    low_stock_threshold: Optional[float] = Field(default=None, ge=0)
    verification_status: Optional[str] = None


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
    items: List[OrderItemCreate]


class OrderStatusUpdate(BaseModel):
    status: str


class OrderCancelRequest(BaseModel):
    reason: str = ""


class OrderItemOut(BaseModel):
    id: int
    product_id: int
    product_name: str
    unit: str
    quantity: float
    unit_price: float
    line_total: float
    model_config = {"from_attributes": True}


class OrderOut(BaseModel):
    id: int
    shop_id: int
    customer_id: int
    customer_name: str = ""
    customer_phone: str = ""
    status: str
    is_home_delivery: bool
    delivery_address: str
    pickup_time: str
    total_amount: float
    requires_approval: bool
    stock_warning: str
    whatsapp_status: str
    confirmation_call_status: str
    created_at: datetime
    items: List[OrderItemOut] = Field(default_factory=list)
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


class AssistantShopContext(BaseModel):
    shop_name: str = "ApniDukan"
    village_or_town: str = ""
    opening_hour: str = "08:00"
    closing_hour: str = "21:30"
    home_delivery_available: bool = True
    store_pickup_available: bool = True


class AssistantProductItem(BaseModel):
    id: int
    name: str
    price: float
    unit: str
    quantity: float
    verification_status: str = "ESTIMATED"


class AssistantTranscriptTurn(BaseModel):
    role: str
    text: str


class AssistantTurnRequest(BaseModel):
    mode: str = "SHOPKEEPER"
    user_role: str = "SHOP_OWNER"
    user_message: str = Field(..., min_length=1)
    preferred_language_code: str = "auto"
    shop: Optional[AssistantShopContext] = None
    products: List[AssistantProductItem] = Field(default_factory=list)
    recent_transcript: List[AssistantTranscriptTurn] = Field(default_factory=list)


class ProposedStockUpdateOut(BaseModel):
    product_id: int
    product_name: str
    action: str
    quantity: float
    unit: str
    is_ambiguous: bool
    note: str


class ProposedOrderItemOut(BaseModel):
    product_id: int
    product_name: str
    unit: str
    quantity: float
    unit_price: float


class ProposedOrderDraftOut(BaseModel):
    customer_name: str = ""
    customer_phone: str = ""
    is_home_delivery: bool = False
    delivery_address: str = ""
    pickup_time: str = ""
    ready_for_confirmation: bool = False
    items: List[ProposedOrderItemOut] = Field(default_factory=list)


class AssistantTurnResponse(BaseModel):
    reply_text: str
    detected_language_code: str
    intent: str
    is_code_mixed: bool = False
    proposed_stock_update: Optional[ProposedStockUpdateOut] = None
    proposed_order_draft: Optional[ProposedOrderDraftOut] = None
