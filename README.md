# ApniDukan — Aapki Dukaan, Aapka AI Assistant.

Voice-first multilingual AI assistant for Indian kirana shops and small retailers.

- **Android App (`/app`)**: Native Kotlin + Jetpack Compose + Material 3 (strict premium **Yellow `#FFC928` & White `#FFFFFF`** light theme — zero dark mode). Runs with on-device Room + DataStore + Android SpeechRecognizer/TTS and connects to the live FastAPI server via **Settings → Backend Sync** for **Sarvam 105B** AI responses.
- **Python Backend (`/backend`)**: FastAPI, SQLAlchemy 2.0, PostgreSQL, Alembic, Pydantic v2, Argon2 + JWT multi-tenant auth, Sarvam AI (`sarvam-105b-conversations` / `sarvam-105b`, `saaras:v4`, `bulbul:v3`), Exotel, Twilio WhatsApp, and FCM.
- **14 Indian Languages**: Hinglish, Hindi, English, Bengali, Marathi, Gujarati, Tamil, Telugu, Kannada, Malayalam, Punjabi, Odia, Assamese, and Urdu (RTL) with independent Shopkeeper UI vs. Customer Conversation languages.

See `backend/README.md` for server setup and API docs.
