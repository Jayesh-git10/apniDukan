"""Tests for ApniDukan language registry, tenant isolation, inventory audits, and order safety rules."""
import hashlib
import hmac
import json
import os
import time
import asyncio

import pytest
from sqlalchemy import create_engine
from sqlalchemy.orm import sessionmaker
from sqlalchemy.pool import StaticPool

os.environ.setdefault("DATABASE_URL", "sqlite:///:memory:")
os.environ.setdefault("JWT_SECRET_KEY", "test-secret-key-for-unit-tests-only")

from app.core.language_registry import LANGUAGE_REGISTRY, get_language
from app.core.config import get_settings
from app.core.security import create_access_token, decode_access_token, hash_password, verify_password
from app.core.dependencies import AuthContext, get_current_auth
from app.database import Base, get_db
from app.models.models import Customer, InventoryTransaction, OrderStatus, Product, Shop, User
from app.main import app
from app.api.v1 import orders as orders_api
from app.api.v1.reports import sales_summary
from app.services.sarvam_voice_agents_service import (
    build_order_confirmation_script,
    confirmation_result,
    verify_campaign_webhook,
)
from app.services import sarvam_voice_agents_service
from app.services.sarvam_service import synthesize_speech_bulbul
from app.services.shop_tools import (
    apply_voice_order_confirmation,
    create_order,
    create_pending_confirmation_order,
    update_inventory,
)


def _make_session():
    engine = create_engine(
        "sqlite://",
        connect_args={"check_same_thread": False},
        poolclass=StaticPool,
    )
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


def test_voice_order_is_not_placed_or_deducted_until_customer_confirms():
    db = _make_session()
    user = User(identifier="9999999999", owner_name="Ramesh", password_hash=hash_password("secret1"))
    db.add(user)
    db.flush()
    shop = Shop(owner_user_id=user.id, shop_name="Shree Kirana", owner_name="Ramesh", phone_number="9999999999")
    db.add(shop)
    db.flush()
    product = Product(
        shop_id=shop.id,
        name="Aata",
        category_name="Grains",
        price=45.0,
        unit="kg",
        quantity=20.0,
        verification_status="VERIFIED",
    )
    db.add(product)
    db.commit()

    pending = create_pending_confirmation_order(
        db,
        shop,
        "Sita",
        "8888888888",
        [{"product_id": product.id, "quantity": 2}],
    )
    customer = db.query(Customer).filter_by(id=pending.customer_id).one()
    script = build_order_confirmation_script(pending, customer, shop)
    assert "Aata" in script
    assert "Rs.90.00" in script
    assert "clearly say yes" in script
    assert pending.status == OrderStatus.PENDING_CUSTOMER_CONFIRMATION.value
    assert product.quantity == 20.0
    assert customer.order_count == 0
    assert db.query(InventoryTransaction).filter_by(source="ORDER").count() == 0
    assert sales_summary(7, AuthContext(user=user, shop=shop), db)["total_orders"] == 0

    rejected = apply_voice_order_confirmation(db, pending.id, confirmed=False)
    assert rejected.status == OrderStatus.CANCELLED.value
    assert product.quantity == 20.0
    assert customer.order_count == 0

    pending = create_pending_confirmation_order(
        db,
        shop,
        "Sita",
        "8888888888",
        [{"product_id": product.id, "quantity": 2}],
    )
    placed = apply_voice_order_confirmation(db, pending.id, confirmed=True)
    assert placed.status == OrderStatus.NEW.value
    assert placed.confirmation_call_status == "confirmed"
    assert product.quantity == 18.0
    assert customer.order_count == 1
    assert db.query(InventoryTransaction).filter_by(source="ORDER").count() == 1
    summary = sales_summary(7, AuthContext(user=user, shop=shop), db)
    assert summary["total_orders"] == 1
    assert summary["total_revenue"] == 90.0


def test_sarvam_webhook_requires_fresh_signature_and_explicit_confirmation(monkeypatch):
    settings = get_settings()
    monkeypatch.setattr(settings, "SARVAM_VOICE_WEBHOOK_SIGNING_SECRET", "test-signing-secret")
    body = b'{"user_identifier":"7"}'
    timestamp = str(int(time.time()))
    digest = hmac.new(
        b"test-signing-secret",
        f"{timestamp}.".encode() + body,
        hashlib.sha256,
    ).hexdigest()

    assert verify_campaign_webhook(body, f"sha256={digest}", timestamp)
    assert not verify_campaign_webhook(body + b" ", f"sha256={digest}", timestamp)
    assert not verify_campaign_webhook(body, f"sha256={digest}", str(int(timestamp) - 301))
    assert confirmation_result({
        "completion_status": "completed",
        "connectivity_status": "connected",
        "output_agent_variables": {"order_confirmed": "yes"},
    }) is True
    assert confirmation_result({
        "completion_status": "completed",
        "connectivity_status": "connected",
        "output_agent_variables": {"order_confirmed": "maybe"},
    }) is None


def test_sarvam_campaign_receives_personalized_order_script(monkeypatch):
    db = _make_session()
    user = User(identifier="9999999999", owner_name="Ramesh", password_hash=hash_password("secret1"))
    db.add(user)
    db.flush()
    shop = Shop(owner_user_id=user.id, shop_name="Shree Kirana", owner_name="Ramesh", phone_number="9999999999")
    db.add(shop)
    db.flush()
    product = Product(
        shop_id=shop.id,
        name="Aata",
        category_name="Grains",
        price=45.0,
        unit="kg",
        quantity=20.0,
        verification_status="VERIFIED",
    )
    db.add(product)
    db.commit()
    order = create_pending_confirmation_order(
        db,
        shop,
        "Sita",
        "8888888888",
        [{"product_id": product.id, "quantity": 2}],
    )
    customer = db.query(Customer).filter_by(id=order.customer_id).one()

    settings = get_settings()
    monkeypatch.setattr(settings, "SARVAM_VOICE_AGENTS_API_KEY", "test-workspace-key")
    monkeypatch.setattr(settings, "SARVAM_VOICE_ORG_ID", "org-1")
    monkeypatch.setattr(settings, "SARVAM_VOICE_WORKSPACE_ID", "workspace-1")
    monkeypatch.setattr(settings, "SARVAM_VOICE_CAMPAIGN_ID", "campaign-1")
    monkeypatch.setattr(settings, "SARVAM_VOICE_WEBHOOK_SIGNING_SECRET", "test-signing-secret")
    request_data = {}

    class MockResponse:
        is_error = False

        @staticmethod
        def json():
            return {"cohort_id": "cohort-1", "status": "processing"}

    class MockAsyncClient:
        def __init__(self, timeout):
            pass

        async def __aenter__(self):
            return self

        async def __aexit__(self, exc_type, exc_value, traceback):
            return False

        async def post(self, url, json, headers):
            request_data.update({"url": url, "json": json, "headers": headers})
            return MockResponse()

    monkeypatch.setattr(sarvam_voice_agents_service.httpx, "AsyncClient", MockAsyncClient)
    result = asyncio.run(sarvam_voice_agents_service.queue_order_confirmation_call(order, customer, shop))

    assert result["cohort_id"] == "cohort-1"
    assert request_data["url"].endswith("/org-1/workspaces/workspace-1/campaigns/campaign-1/cohorts/stream")
    assert request_data["headers"]["X-API-Key"] == "test-workspace-key"
    contact = request_data["json"]["users"][0]
    assert contact["user_phone_number"] == "+918888888888"
    assert contact["user_identifier"] == str(order.id)
    assert contact["app_overrides"]["initial_language_name"] == "Hinglish"
    assert "Rs.90.00" in contact["app_variables"]["confirmation_script"]


def test_order_api_waits_for_signed_sarvam_confirmation(monkeypatch):
    from fastapi.testclient import TestClient

    db = _make_session()
    user = User(identifier="9999999999", owner_name="Ramesh", password_hash=hash_password("secret1"))
    db.add(user)
    db.flush()
    shop = Shop(owner_user_id=user.id, shop_name="Shree Kirana", owner_name="Ramesh", phone_number="9999999999")
    db.add(shop)
    db.flush()
    product = Product(
        shop_id=shop.id,
        name="Aata",
        category_name="Grains",
        price=45.0,
        unit="kg",
        quantity=20.0,
        verification_status="VERIFIED",
    )
    db.add(product)
    db.commit()

    def override_db():
        yield db

    async def fake_queue_call(*args, **kwargs):
        return {"cohort_id": "cohort-order-1", "status": "processing"}

    async def fake_whatsapp(*args, **kwargs):
        return {"sent": True, "status": "delivered_to_twilio"}

    settings = get_settings()
    monkeypatch.setattr(settings, "SARVAM_VOICE_WEBHOOK_SIGNING_SECRET", "test-signing-secret")
    monkeypatch.setattr(orders_api, "ensure_voice_agents_configured", lambda: None)
    monkeypatch.setattr(orders_api, "queue_order_confirmation_call", fake_queue_call)
    monkeypatch.setattr(orders_api, "send_whatsapp_message", fake_whatsapp)
    app.dependency_overrides[get_db] = override_db
    app.dependency_overrides[get_current_auth] = lambda: AuthContext(user=user, shop=shop)
    try:
        with TestClient(app) as client:
            response = client.post(
                "/api/v1/orders",
                json={
                    "customer_name": "Sita",
                    "customer_phone": "8888888888",
                    "items": [{"product_id": product.id, "quantity": 2}],
                    "language_code": "hi-Latn",
                },
            )
            assert response.status_code == 202
            order_id = response.json()["id"]
            assert response.json()["status"] == OrderStatus.PENDING_CUSTOMER_CONFIRMATION.value
            assert product.quantity == 20.0

            webhook_payload = {
                "user_identifier": str(order_id),
                "user_phone_number": "+918888888888",
                "cohort_id": "cohort-order-1",
                "completion_status": "completed",
                "connectivity_status": "connected",
                "next_action_status": None,
                "output_agent_variables": {"order_confirmed": "yes"},
            }
            body = json.dumps(webhook_payload, separators=(",", ":")).encode()
            timestamp = str(int(time.time()))
            signature = hmac.new(
                b"test-signing-secret",
                f"{timestamp}.".encode() + body,
                hashlib.sha256,
            ).hexdigest()
            callback = client.post(
                "/api/v1/orders/webhooks/sarvam",
                content=body,
                headers={
                    "Sarvam-Signature": f"sha256={signature}",
                    "Sarvam-Timestamp": timestamp,
                    "Content-Type": "application/json",
                },
            )
            assert callback.status_code == 200
            assert callback.json()["status"] == OrderStatus.NEW.value
            assert product.quantity == 18.0

            duplicate = client.post(
                "/api/v1/orders/webhooks/sarvam",
                content=body,
                headers={
                    "Sarvam-Signature": f"sha256={signature}",
                    "Sarvam-Timestamp": timestamp,
                    "Content-Type": "application/json",
                },
            )
            assert duplicate.status_code == 200
            assert duplicate.json()["processed"] is False
            assert product.quantity == 18.0
    finally:
        app.dependency_overrides.clear()
