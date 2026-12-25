# ApniDukan — Python FastAPI Backend

Production-oriented **Python 3.12+ FastAPI** backend for **ApniDukan** (*Aapki Dukaan, Aapka AI Assistant.*).
Zero Node.js, Express, or Prisma.

## Quick Setup
```bash
cd backend
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
```

Fill in real credentials in `backend/.env` (never commit `.env`):
- `DATABASE_URL` (PostgreSQL, e.g. `postgresql+psycopg://user:pass@localhost:5432/apnidukan`)
- `JWT_SECRET_KEY`
- `SARVAM_API_KEY` (powers `sarvam-105b-conversations` / `sarvam-105b` LLM, `saaras:v4` STT, and `bulbul:v3` TTS)
- Exotel, Twilio WhatsApp, and Firebase Admin keys (optional until enabled)

Run migrations & server:
```bash
alembic upgrade head
uvicorn app.main:app --host 0.0.0.0 --port 8000 --reload
```

API docs: `http://localhost:8000/docs`
Health & integration status: `http://localhost:8000/api/v1/health`
14-language Sarvam capability matrix: `http://localhost:8000/api/v1/languages`

## Run Tests
```bash
pytest
```

## Verified Sarvam AI Language Support
- **Saaras STT (`saaras:v4`)**: Supports all 13 standard Indian languages + Hinglish auto-detection.
- **Bulbul TTS (`bulbul:v3`)**: Supports 11 languages (`hi-IN`, `bn-IN`, `mr-IN`, `gu-IN`, `ta-IN`, `te-IN`, `kn-IN`, `ml-IN`, `pa-IN`, `od-IN`, `en-IN`). Assamese (`as-IN`) and Urdu (`ur-IN`) return an explicit fallback notice instead of silently switching to English.
