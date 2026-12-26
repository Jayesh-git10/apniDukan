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

    SARVAM_API_KEY: str = ""
    SARVAM_VOICE_AGENTS_API_KEY: str = ""
    SARVAM_VOICE_ORG_ID: str = ""
    SARVAM_VOICE_WORKSPACE_ID: str = ""
    # Instant Outbound API (preferred for per-order calls — no campaign ID required)
    SARVAM_VOICE_APP_ID: str = ""
    SARVAM_VOICE_APP_VERSION: int = 1
    SARVAM_VOICE_CONNECTION_ID: str = ""
    SARVAM_VOICE_AGENT_PHONE_NUMBER: str = ""
    SARVAM_VOICE_WEBHOOK_ID: str = ""
    # Campaign Cohort Stream API (optional bulk/legacy mode)
    SARVAM_VOICE_CAMPAIGN_ID: str = ""
    SARVAM_VOICE_WEBHOOK_SIGNING_SECRET: str = ""

    EXOTEL_ACCOUNT_SID: str = ""
    EXOTEL_API_KEY: str = ""
    EXOTEL_API_TOKEN: str = ""
    EXOTEL_SUBDOMAIN: str = ""
    EXOTEL_VIRTUAL_NUMBER: str = ""
    EXOTEL_VOICEBOT_APP_ID: str = ""

    TWILIO_ACCOUNT_SID: str = ""
    TWILIO_AUTH_TOKEN: str = ""
    TWILIO_WHATSAPP_NUMBER: str = ""

    FIREBASE_PROJECT_ID: str = ""
    FIREBASE_CLIENT_EMAIL: str = ""
    FIREBASE_PRIVATE_KEY: str = ""

    FRONTEND_BASE_URL: str = ""
    BACKEND_BASE_URL: str = ""

    def effective_agent_phone_number(self) -> str:
        return (self.SARVAM_VOICE_AGENT_PHONE_NUMBER or self.EXOTEL_VIRTUAL_NUMBER).strip()

    def is_exotel_voicebot_configured(self) -> bool:
        return all([
            self.EXOTEL_ACCOUNT_SID,
            self.EXOTEL_API_KEY,
            self.EXOTEL_API_TOKEN,
            self.EXOTEL_SUBDOMAIN,
            self.EXOTEL_VOICEBOT_APP_ID,
            self.effective_agent_phone_number(),
        ])

    def is_instant_outbound_configured(self) -> bool:
        return all([
            self.SARVAM_VOICE_AGENTS_API_KEY,
            self.SARVAM_VOICE_ORG_ID,
            self.SARVAM_VOICE_WORKSPACE_ID,
            self.SARVAM_VOICE_APP_ID,
            self.SARVAM_VOICE_CONNECTION_ID,
            self.effective_agent_phone_number(),
            self.SARVAM_VOICE_WEBHOOK_SIGNING_SECRET,
        ])

    def is_campaign_configured(self) -> bool:
        return all([
            self.SARVAM_VOICE_AGENTS_API_KEY,
            self.SARVAM_VOICE_ORG_ID,
            self.SARVAM_VOICE_WORKSPACE_ID,
            self.SARVAM_VOICE_CAMPAIGN_ID,
            self.SARVAM_VOICE_WEBHOOK_SIGNING_SECRET,
        ])

    def integration_status(self) -> Dict[str, str]:
        return {
            "database": "configured" if bool(self.DATABASE_URL) else "awaiting_configuration",
            "jwt": "configured" if bool(self.JWT_SECRET_KEY) else "awaiting_configuration",
            "sarvam": "configured" if bool(self.SARVAM_API_KEY) else "awaiting_configuration",
            "sarvam_voice_agents": "configured" if (
                self.is_exotel_voicebot_configured()
                or self.is_instant_outbound_configured()
                or self.is_campaign_configured()
            ) else "awaiting_configuration",
            "sarvam_calling_mode": (
                "exotel_voicebot" if self.is_exotel_voicebot_configured()
                else (
                    "instant_outbound" if self.is_instant_outbound_configured()
                    else ("campaign" if self.is_campaign_configured() else "unconfigured")
                )
            ),
            "exotel": "configured" if all([self.EXOTEL_ACCOUNT_SID, self.EXOTEL_API_KEY, self.EXOTEL_API_TOKEN]) else "awaiting_configuration",
            "whatsapp": "configured" if all([self.TWILIO_ACCOUNT_SID, self.TWILIO_AUTH_TOKEN, self.TWILIO_WHATSAPP_NUMBER]) else "awaiting_configuration",
            "fcm": "configured" if all([self.FIREBASE_PROJECT_ID, self.FIREBASE_CLIENT_EMAIL, self.FIREBASE_PRIVATE_KEY]) else "awaiting_configuration",
        }


@lru_cache
def get_settings() -> Settings:
    return Settings()
