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
    monkeypatch.setattr(settings, "EXOTEL_VOICEBOT_APP_ID", "")
    monkeypatch.setattr(settings, "SARVAM_VOICE_AGENTS_API_KEY", "test-workspace-key")
    monkeypatch.setattr(settings, "SARVAM_VOICE_ORG_ID", "org-1")
    monkeypatch.setattr(settings, "SARVAM_VOICE_WORKSPACE_ID", "workspace-1")
    monkeypatch.setattr(settings, "SARVAM_VOICE_APP_ID", "")
    monkeypatch.setattr(settings, "SARVAM_VOICE_CONNECTION_ID", "")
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


def test_role_based_access_control_for_shop_owner_and_customer(monkeypatch):
    from fastapi.testclient import TestClient

    db = _make_session()

    def override_db():
        yield db

    async def fake_queue_call(*args, **kwargs):
        return {"cohort_id": "cohort-rbac-1", "status": "processing"}

    monkeypatch.setattr(orders_api, "ensure_voice_agents_configured", lambda: None)
    monkeypatch.setattr(orders_api, "queue_order_confirmation_call", fake_queue_call)
    app.dependency_overrides[get_db] = override_db
    try:
        with TestClient(app) as client:
            # --- Role escalation prevention ---
            esc_legacy = client.post(
                "/api/v1/auth/register",
                json={
                    "identifier": "escalate1@example.com",
                    "password": "Password@1",
                    "owner_name": "Attacker",
                    "role": "SHOP_OWNER",
                },
            )
            assert esc_legacy.status_code == 403

            # --- Scenario 1 & 5: Owner registers and logs in; inventory starts EMPTY ---
            owner_reg = client.post(
                "/api/v1/auth/owner/register",
                json={
                    "identifier": "9999999999",
                    "password": "Password@1",
                    "owner_name": "Ramesh",
                    "shop_name": "Shree Kirana",
                    "phone_number": "9999999999",
                },
            )
            assert owner_reg.status_code == 201
            assert owner_reg.json()["role"] == "SHOP_OWNER"
            owner_token = owner_reg.json()["access_token"]
            shop_id = owner_reg.json()["shop_id"]
            owner_headers = {"Authorization": f"Bearer {owner_token}"}

            owner_login = client.post(
                "/api/v1/auth/owner/login",
                json={"identifier": "9999999999", "password": "Password@1"},
            )
            assert owner_login.status_code == 200
            assert owner_login.json()["role"] == "SHOP_OWNER"
            # Owner cannot log in at customer login endpoint
            assert client.post(
                "/api/v1/auth/customer/login",
                json={"identifier": "9999999999", "password": "Password@1"},
            ).status_code == 403

            # /auth/me resolves role & shop from DB
            me_owner = client.get("/api/v1/auth/me", headers=owner_headers)
            assert me_owner.status_code == 200
            assert me_owner.json()["role"] == "SHOP_OWNER"
            assert me_owner.json()["shop_id"] == shop_id

            # Scenario 5: New shop inventory MUST be empty
            assert client.get("/api/v1/products", headers=owner_headers).json() == []

            # Public shop directory lists non-sensitive shop summary
            shops_pub = client.get("/api/v1/shops")
            assert shops_pub.status_code == 200
            assert any(s["id"] == shop_id and s["shop_name"] == "Shree Kirana" for s in shops_pub.json())

            # Role injection rejected on customer registration
            esc_cust = client.post(
                "/api/v1/auth/customer/register",
                json={
                    "identifier": "escalate2@example.com",
                    "password": "Password@2",
                    "customer_name": "Evil",
                    "shop_id": shop_id,
                    "role": "SHOP_OWNER",
                },
            )
            assert esc_cust.status_code == 403

            # --- Scenario 2 & 6: Customer registers, logs in, sees EMPTY shop & cannot order ---
            cust_reg = client.post(
                "/api/v1/auth/customer/register",
                json={
                    "identifier": "8888888888",
                    "password": "Password@2",
                    "customer_name": "Sita",
                    "shop_id": shop_id,
                    "phone_number": "8888888888",
                },
            )
            assert cust_reg.status_code == 201
            assert cust_reg.json()["role"] == "CUSTOMER"
            cust_token = cust_reg.json()["access_token"]
            cust_headers = {"Authorization": f"Bearer {cust_token}"}

            cust_login = client.post(
                "/api/v1/auth/customer/login",
                json={"identifier": "8888888888", "password": "Password@2"},
            )
            assert cust_login.status_code == 200
            assert cust_login.json()["role"] == "CUSTOMER"
            # Customer cannot log in at owner login endpoint
            assert client.post(
                "/api/v1/auth/owner/login",
                json={"identifier": "8888888888", "password": "Password@2"},
            ).status_code == 403

            # Scenario 6: Empty inventory visible to customer; order blocked
            assert client.get("/api/v1/products", headers=cust_headers).json() == []
            empty_order_res = client.post(
                "/api/v1/orders",
                json={
                    "customer_name": "Sita",
                    "customer_phone": "8888888888",
                    "items": [{"product_id": 999, "quantity": 1}],
                },
                headers=cust_headers,
            )
            assert empty_order_res.status_code == 400
            assert "not added any products" in empty_order_res.json()["detail"]

            # --- Assistant turn rejects unauthenticated & enforces empty DB catalog ---
            assert client.post(
                "/api/v1/assistant/turn",
                json={"mode": "CUSTOMER", "user_message": "Give me rice"},
            ).status_code == 401

            from app.api.v1 import assistant as assistant_api
            captured = {}

            def fake_turn(**kwargs):
                captured.update(kwargs)
                return {
                    "reply_text": "The shop has not added any products yet.",
                    "detected_language_code": "en",
                    "intent": "ORDER_FLOW",
                    "is_code_mixed": False,
                    "proposed_stock_update": {
                        "product_id": 1,
                        "product_name": "FakeItem",
                        "action": "ADD",
                        "quantity": 5.0,
                        "unit": "kg",
                        "is_ambiguous": False,
                        "note": "test",
                    },
                    "proposed_order_draft": {
                        "customer_name": "Sita",
                        "customer_phone": "8888888888",
                        "is_home_delivery": False,
                        "delivery_address": "",
                        "pickup_time": "18:00",
                        "ready_for_confirmation": True,
                        "items": [{"product_id": 1, "product_name": "FakeItem", "unit": "kg", "quantity": 1.0, "unit_price": 10.0}],
                    },
                }

            monkeypatch.setattr(assistant_api, "process_assistant_turn", fake_turn)
            empty_turn_res = client.post(
                "/api/v1/assistant/turn",
                json={
                    "mode": "SHOPKEEPER",
                    "user_role": "SHOP_OWNER",
                    "user_message": "Give me rice",
                    "products": [{"id": 1, "name": "Spoofed", "price": 1.0, "unit": "kg", "quantity": 99.0}],
                },
                headers=cust_headers,
            )
            assert empty_turn_res.status_code == 200
            assert captured["mode"] == "CUSTOMER"
            assert captured["products"] == []  # Loaded strictly from DB, not spoofed payload!
            assert empty_turn_res.json()["proposed_stock_update"] is None
            assert empty_turn_res.json()["proposed_order_draft"] is None

            # --- Scenario 7: Owner adds a product -> Customer sees it ---
            prod_res = client.post(
                "/api/v1/products",
                json={"name": "Wheat Flour", "category_name": "Grains", "price": 46.0, "unit": "kg", "quantity": 20.0},
                headers=owner_headers,
            )
            assert prod_res.status_code == 201
            prod_id = prod_res.json()["id"]
            cust_prods = client.get("/api/v1/products", headers=cust_headers).json()
            assert len(cust_prods) == 1
            assert cust_prods[0]["name"] == "Wheat Flour"

            # Owner edits own product via PATCH
            edit_res = client.patch(
                f"/api/v1/products/{prod_id}",
                json={"price": 48.0, "quantity": 22.0},
                headers=owner_headers,
            )
            assert edit_res.status_code == 200
            assert edit_res.json()["price"] == 48.0

            # --- Scenario 8: Customer places an order -> Owner sees incoming order ---
            # Spoofing another customer's phone is rejected
            assert client.post(
                "/api/v1/orders",
                json={
                    "customer_name": "Sita",
                    "customer_phone": "7777777777",
                    "items": [{"product_id": prod_id, "quantity": 1}],
                },
                headers=cust_headers,
            ).status_code == 403

            # Ordering nonexistent product rejected
            assert client.post(
                "/api/v1/orders",
                json={
                    "customer_name": "Sita",
                    "customer_phone": "8888888888",
                    "items": [{"product_id": 99999, "quantity": 1}],
                },
                headers=cust_headers,
            ).status_code == 400

            order_res = client.post(
                "/api/v1/orders",
                json={
                    "customer_name": "Sita",
                    "customer_phone": "8888888888",
                    "items": [{"product_id": prod_id, "quantity": 2}],
                    "language_code": "hi-Latn",
                },
                headers=cust_headers,
            )
            assert order_res.status_code == 202
            sita_order_id = order_res.json()["id"]
            assert order_res.json()["items"][0]["product_name"] == "Wheat Flour"

            # Register a second customer (Mohan) in the same shop and create an order for Mohan
            cust2_reg = client.post(
                "/api/v1/auth/customer/register",
                json={
                    "identifier": "7777777777",
                    "password": "Password@3",
                    "customer_name": "Mohan",
                    "shop_id": shop_id,
                    "phone_number": "7777777777",
                },
            )
            assert cust2_reg.status_code == 201
            cust2_headers = {"Authorization": f"Bearer {cust2_reg.json()['access_token']}"}
            mohan_order_res = client.post(
                "/api/v1/orders",
                json={
                    "customer_name": "Mohan",
                    "customer_phone": "7777777777",
                    "items": [{"product_id": prod_id, "quantity": 1}],
                    "language_code": "hi-Latn",
                },
                headers=cust2_headers,
            )
            assert mohan_order_res.status_code == 202
            mohan_order_id = mohan_order_res.json()["id"]

            # Owner sees BOTH incoming orders
            assert len(client.get("/api/v1/orders", headers=owner_headers).json()) == 2

            # --- Scenario 3 & 4: Customer attempts owner APIs & inventory modify -> 403 ---
            assert client.patch("/api/v1/shops/me", json={"shop_name": "Hacked"}, headers=cust_headers).status_code == 403
            assert client.post("/api/v1/products", json={"name": "Oil", "price": 100.0, "quantity": 5.0}, headers=cust_headers).status_code == 403
            assert client.patch(f"/api/v1/products/{prod_id}", json={"price": 1.0}, headers=cust_headers).status_code == 403
            assert client.delete(f"/api/v1/products/{prod_id}", headers=cust_headers).status_code == 403
            assert client.post("/api/v1/inventory/adjust", json={"product_id": prod_id, "new_quantity": 99}, headers=cust_headers).status_code == 403
            assert client.get("/api/v1/inventory/audit-log", headers=cust_headers).status_code == 403
            assert client.get("/api/v1/customers", headers=cust_headers).status_code == 403
            assert client.get("/api/v1/reports/summary", headers=cust_headers).status_code == 403
            assert client.patch(f"/api/v1/orders/{sita_order_id}/status", json={"status": "ACCEPTED"}, headers=cust_headers).status_code == 403
            assert client.post(f"/api/v1/orders/{sita_order_id}/confirmation-call", headers=cust_headers).status_code == 403

            # --- Scenario 9: Customer sees ONLY own orders; denied on another customer's order ---
            cust_orders = client.get("/api/v1/orders", headers=cust_headers).json()
            assert [o["id"] for o in cust_orders] == [sita_order_id]
            assert client.get(f"/api/v1/orders/{mohan_order_id}", headers=cust_headers).status_code == 403
            assert client.post(f"/api/v1/orders/{mohan_order_id}/cancel", headers=cust_headers).status_code == 403

            # Customer CAN view and cancel their own eligible order
            assert client.get(f"/api/v1/orders/{sita_order_id}", headers=cust_headers).status_code == 200
            cancel_res = client.post(f"/api/v1/orders/{sita_order_id}/cancel", headers=cust_headers)
            assert cancel_res.status_code == 200
            assert cancel_res.json()["status"] == OrderStatus.CANCELLED.value

            # --- Scenario 10: Owner B CANNOT modify/delete/adjust Owner A's inventory or orders ---
            owner2_reg = client.post(
                "/api/v1/auth/owner/register",
                json={
                    "identifier": "6666666666",
                    "password": "Password@4",
                    "owner_name": "Vikram",
                    "shop_name": "Vikram Mart",
                    "phone_number": "6666666666",
                },
            )
            assert owner2_reg.status_code == 201
            owner2_headers = {"Authorization": f"Bearer {owner2_reg.json()['access_token']}"}
            assert client.get("/api/v1/products", headers=owner2_headers).json() == []
            assert client.patch(f"/api/v1/products/{prod_id}", json={"price": 1.0}, headers=owner2_headers).status_code == 403
            assert client.delete(f"/api/v1/products/{prod_id}", headers=owner2_headers).status_code == 403
            assert client.post("/api/v1/inventory/adjust", json={"product_id": prod_id, "new_quantity": 0}, headers=owner2_headers).status_code == 403
            assert client.get(f"/api/v1/orders/{mohan_order_id}", headers=owner2_headers).status_code == 403
            assert client.patch(f"/api/v1/orders/{mohan_order_id}/status", json={"status": "CANCELLED"}, headers=owner2_headers).status_code == 403
            assert client.post(f"/api/v1/orders/{mohan_order_id}/cancel", headers=owner2_headers).status_code == 403
    finally:
        app.dependency_overrides.clear()


def test_instant_outbound_uses_exotel_virtual_number_and_handles_signed_webhook(monkeypatch):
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

    settings = get_settings()
    monkeypatch.setattr(settings, "EXOTEL_VOICEBOT_APP_ID", "")
    monkeypatch.setattr(settings, "SARVAM_VOICE_AGENTS_API_KEY", "test-voice-key")
    monkeypatch.setattr(settings, "SARVAM_VOICE_ORG_ID", "org-1")
    monkeypatch.setattr(settings, "SARVAM_VOICE_WORKSPACE_ID", "ws-1")
    monkeypatch.setattr(settings, "SARVAM_VOICE_APP_ID", "apnidukan-agent")
    monkeypatch.setattr(settings, "SARVAM_VOICE_APP_VERSION", 2)
    monkeypatch.setattr(settings, "SARVAM_VOICE_CONNECTION_ID", "conn-exotel-1")
    monkeypatch.setattr(settings, "SARVAM_VOICE_AGENT_PHONE_NUMBER", "")
    monkeypatch.setattr(settings, "EXOTEL_VIRTUAL_NUMBER", "095-138-86363")
    monkeypatch.setattr(settings, "SARVAM_VOICE_CAMPAIGN_ID", "")
    monkeypatch.setattr(settings, "SARVAM_VOICE_WEBHOOK_ID", "")
    monkeypatch.setattr(settings, "BACKEND_BASE_URL", "https://api.example.com")
    monkeypatch.setattr(settings, "SARVAM_VOICE_WEBHOOK_SIGNING_SECRET", "test-signing-secret")

    assert settings.is_instant_outbound_configured() is True
    assert settings.integration_status()["sarvam_calling_mode"] == "instant_outbound"

    captured_req = {}

    class MockResponse:
        is_error = False

        @staticmethod
        def json():
            return {"attempt_id": "att-123"}

    class MockAsyncClient:
        def __init__(self, timeout):
            pass

        async def __aenter__(self):
            return self

        async def __aexit__(self, exc_type, exc_value, traceback):
            return False

        async def post(self, url, json, headers):
            captured_req.update({"url": url, "json": json, "headers": headers})
            return MockResponse()

    monkeypatch.setattr(sarvam_voice_agents_service.httpx, "AsyncClient", MockAsyncClient)

    async def fake_whatsapp(*args, **kwargs):
        return {"sent": True, "status": "delivered_to_twilio"}

    def override_db():
        yield db

    monkeypatch.setattr(orders_api, "send_whatsapp_message", fake_whatsapp)
    app.dependency_overrides[get_db] = override_db
    app.dependency_overrides[get_current_auth] = lambda: AuthContext(user=user, shop=shop)
    try:
        with TestClient(app) as client:
            order_res = client.post(
                "/api/v1/orders",
                json={
                    "customer_name": "Sita",
                    "customer_phone": "8888888888",
                    "items": [{"product_id": product.id, "quantity": 2}],
                    "language_code": "hi-Latn",
                },
            )
            assert order_res.status_code == 202
            order_id = order_res.json()["id"]
            assert captured_req["url"] == "https://apps.sarvam.ai/api/outbounds/v1/orgs/org-1/workspaces/ws-1/outbounds"
            assert captured_req["headers"]["X-API-Key"] == "test-voice-key"
            assert captured_req["json"]["app_config"]["app_id"] == "apnidukan-agent"
            assert captured_req["json"]["app_config"]["app_version"] == 2
            assert captured_req["json"]["app_config"]["connection_config"]["agent_phone_number"] == "+919513886363"
            assert captured_req["json"]["user_config"]["user_phone_number"] == "+918888888888"
            assert captured_req["json"]["webhook_config"]["url"] == "https://api.example.com/api/v1/orders/webhooks/sarvam"
            assert captured_req["json"]["webhook_config"]["metadata"]["order_id"] == str(order_id)
            assert product.quantity == 20.0

            instant_webhook = {
                "attempt_id": "att-123",
                "outcome": "connected",
                "user_config": {"user_phone_number": "+918888888888"},
                "webhook_config": {
                    "metadata": {"order_id": str(order_id), "customer_phone": "+918888888888"}
                },
                "agent_variables": {"confirmation_status": "confirmed"},
            }
            body = json.dumps(instant_webhook, separators=(",", ":")).encode()
            timestamp = str(int(time.time()))
            signature = hmac.new(
                b"test-signing-secret",
                f"{timestamp}.".encode() + body,
                hashlib.sha256,
            ).hexdigest()

            cb = client.post(
                "/api/v1/orders/webhooks/sarvam",
                content=body,
                headers={
                    "Sarvam-Signature": f"sha256={signature}",
                    "Sarvam-Timestamp": timestamp,
                    "Content-Type": "application/json",
                },
            )
            assert cb.status_code == 200
            assert cb.json()["status"] == OrderStatus.NEW.value
            db.refresh(product)
            assert product.quantity == 18.0
    finally:
        app.dependency_overrides.clear()


def test_exotel_voicebot_places_outbound_call_without_self_loop(monkeypatch):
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
        db, shop, "Test Customer", "9876543210", [{"product_id": product.id, "quantity": 1}]
    )
    customer = db.query(Customer).filter_by(id=order.customer_id).one()

    settings = get_settings()
    monkeypatch.setattr(settings, "EXOTEL_ACCOUNT_SID", "demo_sid")
    monkeypatch.setattr(settings, "EXOTEL_API_KEY", "ekey")
    monkeypatch.setattr(settings, "EXOTEL_API_TOKEN", "etok")
    monkeypatch.setattr(settings, "EXOTEL_SUBDOMAIN", "api.exotel.com")
    monkeypatch.setattr(settings, "EXOTEL_VOICEBOT_APP_ID", "999999")
    monkeypatch.setattr(settings, "SARVAM_VOICE_AGENT_PHONE_NUMBER", "+918000000000")

    assert settings.is_exotel_voicebot_configured() is True
    assert settings.integration_status()["sarvam_calling_mode"] == "exotel_voicebot"

    captured = {}

    class MockResponse:
        is_error = False

        @staticmethod
        def json():
            return {"Call": {"Sid": "exotel-sid-1", "Status": "in-progress"}}

    class MockAsyncClient:
        def __init__(self, timeout):
            pass

        async def __aenter__(self):
            return self

        async def __aexit__(self, exc_type, exc_value, traceback):
            return False

        async def post(self, url, auth, data):
            captured.update({"url": url, "auth": auth, "data": data})
            return MockResponse()

    monkeypatch.setattr(sarvam_voice_agents_service.httpx, "AsyncClient", MockAsyncClient)
    result = asyncio.run(sarvam_voice_agents_service.queue_order_confirmation_call(order, customer, shop))

    assert result["call_sid"] == "exotel-sid-1"
    assert result["mode"] == "exotel_voicebot"
    assert captured["url"] == "https://api.exotel.com/v1/Accounts/demo_sid/Calls/connect.json"
    assert captured["auth"] == ("ekey", "etok")
    assert captured["data"] == {
        "From": "09876543210",
        "CallerId": "08000000000",
        "Url": "http://my.exotel.com/demo_sid/exoml/start_voice/999999",
    }
    assert "To" not in captured["data"]
