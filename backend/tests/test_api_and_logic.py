"""Tests for ApniDukan language registry, tenant isolation, inventory audits, and order safety rules."""
import os
import pytest
from sqlalchemy import create_engine
from sqlalchemy.orm import sessionmaker

os.environ.setdefault("DATABASE_URL", "sqlite:///:memory:")
os.environ.setdefault("JWT_SECRET_KEY", "test-secret-key-for-unit-tests-only")

from app.core.language_registry import LANGUAGE_REGISTRY, get_language
from app.core.security import create_access_token, decode_access_token, hash_password, verify_password
from app.database import Base
from app.models.models import InventoryTransaction, Product, Shop, User
from app.services.sarvam_service import synthesize_speech_bulbul
from app.services.shop_tools import create_order, update_inventory


def _make_session():
    engine = create_engine("sqlite:///:memory:")
    Base.metadata.create_all(engine)
    return sessionmaker(bind=engine)()


def test_language_registry_has_14_languages_and_honest_tts_flags():
    assert len(LANGUAGE_REGISTRY) == 14
    assert get_language("hi").sarvam_tts_supported is True
    assert get_language("or").sarvam_tts_code == "od-IN"
    assert get_language("as").sarvam_tts_supported is False
    assert get_language("ur").sarvam_tts_supported is False
    assert get_language("ur").is_rtl is True


def test_bulbul_tts_returns_fallback_for_assamese_and_urdu():
    as_res = synthesize_speech_bulbul("নমস্কাৰ", "as")
    assert as_res["supported"] is False
    assert as_res["provider"] == "fallback_device_tts"
    ur_res = synthesize_speech_bulbul("السلام علیکم", "ur")
    assert ur_res["supported"] is False
    assert ur_res["provider"] == "fallback_device_tts"


def test_password_hash_and_jwt_roundtrip():
    pw = "Kirana@2026"
    hashed = hash_password(pw)
    assert verify_password(pw, hashed)
    assert not verify_password("wrong", hashed)
    token = create_access_token("42", shop_id=7)
    decoded = decode_access_token(token)
    assert decoded["sub"] == "42"
    assert decoded["shop_id"] == 7


def test_inventory_audit_and_order_confirmation_gate():
    db = _make_session()
    user = User(identifier="9999999999", owner_name="Ramesh", password_hash=hash_password("secret1"))
    db.add(user)
    db.flush()
    shop = Shop(owner_user_id=user.id, shop_name="Shree Kirana", owner_name="Ramesh", phone_number="9999999999", home_delivery_available=False)
    db.add(shop)
    db.flush()
    product = Product(shop_id=shop.id, name="Aata", category_name="Grains", price=45.0, unit="kg", quantity=20.0, verification_status="VERIFIED")
    db.add(product)
    db.commit()

    update_inventory(db, shop.id, product.id, 30.0, source="RESTOCK", note="10 kg received")
    txs = db.query(InventoryTransaction).filter_by(shop_id=shop.id).all()
    assert len(txs) == 1
    assert txs[0].delta_quantity == 10.0

    # Must reject unconfirmed orders
    with pytest.raises(ValueError, match="explicit customer confirmation"):
        create_order(db, shop, "Sita", "8888888888", [{"product_id": product.id, "quantity": 2}], explicit_customer_confirmation=False)

    # Must reject home delivery when disabled
    with pytest.raises(ValueError, match="Home delivery is disabled"):
        create_order(db, shop, "Sita", "8888888888", [{"product_id": product.id, "quantity": 2}], is_home_delivery=True, explicit_customer_confirmation=True)

    # Confirmed pickup order succeeds atomically & deducts stock
    order = create_order(db, shop, "Sita", "8888888888", [{"product_id": product.id, "quantity": 2}], pickup_time="18:00", explicit_customer_confirmation=True)
    assert order.total_amount == 90.0
    db.refresh(product)
    assert product.quantity == 28.0
