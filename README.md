# ApniDukan — Aapki Dukaan, Aapka AI Assistant.

Voice-first multilingual AI assistant for Indian kirana shops and small retailers.

- **Android App (`/app`)**: Native Kotlin + Jetpack Compose + Material 3 (strict premium **Yellow `#FFC928` & White `#FFFFFF`** light theme — zero dark mode). Runs out of the box in Local Mode (Room + DataStore + live Gemini via Firebase AI Logic + Android SpeechRecognizer/TTS) and connects to the live FastAPI server via **Settings → Backend Sync**.
- **Python Backend (`/backend`)**: FastAPI, SQLAlchemy 2.0, PostgreSQL, Alembic, Pydantic v2, Argon2 + JWT multi-tenant auth, Sarvam AI (`saaras:v4` / `bulbul:v3`), Google Gemini, Exotel, WhatsApp Cloud API, and FCM.
- **14 Indian Languages**: Hinglish, Hindi, English, Bengali, Marathi, Gujarati, Tamil, Telugu, Kannada, Malayalam, Punjabi, Odia, Assamese, and Urdu (RTL) with independent Shopkeeper UI vs. Customer Conversation languages.

See `backend/README.md` for server setup and API docs.
