"""Environment-driven settings for ApniDukan FastAPI backend. Never logs or hardcodes secrets."""
from functools import lru_cache
from typing import Dict

from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")

    APP_NAME: str = "ApniDukan"
    APP_ENV: str = "development"
    DEBUG: bool = True
    HOST: str = "0.0.0.0"
    PORT: int = 8000

    DATABASE_URL: str = ""

    JWT_SECRET_KEY: str = ""
    JWT_ALGORITHM: str = "HS256"
    ACCESS_TOKEN_EXPIRE_MINUTES: int = 60

    GEMINI_API_KEY: str = ""
    SARVAM_API_KEY: str = ""

    EXOTEL_ACCOUNT_SID: str = ""
    EXOTEL_API_KEY: str = ""
    EXOTEL_API_TOKEN: str = ""
    EXOTEL_SUBDOMAIN: str = ""
    EXOTEL_VIRTUAL_NUMBER: str = ""

    WHATSAPP_ACCESS_TOKEN: str = ""
    WHATSAPP_PHONE_NUMBER_ID: str = ""
    WHATSAPP_BUSINESS_ACCOUNT_ID: str = ""

    FIREBASE_PROJECT_ID: str = ""
    FIREBASE_CLIENT_EMAIL: str = ""
    FIREBASE_PRIVATE_KEY: str = ""

    FRONTEND_BASE_URL: str = ""
    BACKEND_BASE_URL: str = ""

    def integration_status(self) -> Dict[str, str]:
        return {
            "database": "configured" if bool(self.DATABASE_URL) else "awaiting_configuration",
            "jwt": "configured" if bool(self.JWT_SECRET_KEY) else "awaiting_configuration",
            "gemini": "configured" if bool(self.GEMINI_API_KEY) else "awaiting_configuration",
            "sarvam": "configured" if bool(self.SARVAM_API_KEY) else "awaiting_configuration",
            "exotel": "configured" if all([self.EXOTEL_ACCOUNT_SID, self.EXOTEL_API_KEY, self.EXOTEL_API_TOKEN]) else "awaiting_configuration",
            "whatsapp": "configured" if all([self.WHATSAPP_ACCESS_TOKEN, self.WHATSAPP_PHONE_NUMBER_ID]) else "awaiting_configuration",
            "fcm": "configured" if all([self.FIREBASE_PROJECT_ID, self.FIREBASE_CLIENT_EMAIL, self.FIREBASE_PRIVATE_KEY]) else "awaiting_configuration",
        }


@lru_cache
def get_settings() -> Settings:
    return Settings()
