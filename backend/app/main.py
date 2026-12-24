"""ApniDukan FastAPI application entrypoint."""
import logging

from fastapi import FastAPI, Query
from fastapi.middleware.cors import CORSMiddleware

from app.api.v1 import assistant, auth, customers, inventory, orders, products, reports, shops
from app.core.config import get_settings
from app.core.language_registry import list_languages_as_dicts

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")
settings = get_settings()

app = FastAPI(
    title="ApniDukan API",
    description="Multilingual AI-powered kirana shop backend (Python FastAPI + PostgreSQL + Sarvam AI + Gemini).",
    version="1.0.0",
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=[settings.FRONTEND_BASE_URL] if settings.FRONTEND_BASE_URL else ["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)


@app.get("/api/v1/health", tags=["system"])
def health_check():
    return {
        "status": "ok",
        "app": settings.APP_NAME,
        "environment": settings.APP_ENV,
        "integrations": settings.integration_status(),
    }


@app.get("/api/v1/languages", tags=["system"])
def get_supported_languages(include_voices: bool = Query(default=True)):
    return list_languages_as_dicts(include_voices=include_voices)


app.include_router(auth.router, prefix="/api/v1")
app.include_router(shops.router, prefix="/api/v1")
app.include_router(products.router, prefix="/api/v1")
app.include_router(inventory.router, prefix="/api/v1")
app.include_router(customers.router, prefix="/api/v1")
app.include_router(orders.router, prefix="/api/v1")
app.include_router(reports.router, prefix="/api/v1")
app.include_router(assistant.router, prefix="/api/v1")
