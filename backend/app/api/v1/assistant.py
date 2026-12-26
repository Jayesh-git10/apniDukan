"""AI Voice Assistant, Sarvam STT/TTS proxy, and Exotel telephony webhook routes."""
from fastapi import APIRouter, Depends, File, Form, HTTPException, UploadFile
from sqlalchemy.orm import Session

from app.core.dependencies import AuthContext, get_current_auth
from app.core.language_registry import get_language
from app.database import get_db
from app.models.models import AIConversationLog, UserRole
from app.schemas.schemas import (
    AssistantChatRequest,
    AssistantChatResponse,
    AssistantTurnRequest,
    AssistantTurnResponse,
)
from app.services.exotel_service import handle_incoming_call
from app.services.sarvam_service import (
    SarvamNotConfiguredError,
    SarvamServiceError,
    generate_assistant_reply,
    process_assistant_turn,
    synthesize_speech_bulbul,
    transcribe_audio_saaras,
)
from app.services.shop_tools import get_products

router = APIRouter(prefix="/assistant", tags=["assistant"])


@router.post("/chat", response_model=AssistantChatResponse)
def chat(
    payload: AssistantChatRequest,
    auth: AuthContext = Depends(get_current_auth),
    db: Session = Depends(get_db),
):
    catalog = get_products(db, auth.shop.id)
    shop_ctx = {
        "shop_name": auth.shop.shop_name,
        "home_delivery_available": auth.shop.home_delivery_available,
        "store_pickup_available": auth.shop.store_pickup_available,
    }
    effective_mode = "CUSTOMER" if auth.role == UserRole.CUSTOMER.value else payload.mode
    try:
        result = generate_assistant_reply(
            mode=effective_mode,
            message=payload.message,
            preferred_language=payload.preferred_language,
            catalog=catalog,
            shop_context=shop_ctx,
        )
    except (SarvamNotConfiguredError, SarvamServiceError) as exc:
        raise HTTPException(status_code=503, detail=str(exc))

    lang = get_language(result["detected_language"])
    tts_provider = "sarvam_bulbul" if (lang and lang.sarvam_tts_supported) else "fallback_device_tts"
    tts_note = None if (lang and lang.sarvam_tts_supported) else (lang.tts_fallback_note if lang else None)

    db.add(
        AIConversationLog(
            shop_id=auth.shop.id,
            mode=effective_mode,
            detected_language=result["detected_language"],
            user_text=payload.message,
            assistant_reply=result["reply_text"],
        )
    )
    db.commit()

    return AssistantChatResponse(
        reply_text=result["reply_text"],
        detected_language=result["detected_language"],
        intent=result["intent"],
        requires_confirmation=result["requires_confirmation"],
        tts_provider=tts_provider,
        tts_fallback_note=tts_note,
    )


@router.post("/turn", response_model=AssistantTurnResponse)
def voice_turn(
    payload: AssistantTurnRequest,
    auth: AuthContext = Depends(get_current_auth),
    db: Session = Depends(get_db),
):
    # Strictly derive role, shop context, and inventory from authenticated DB records.
    is_customer = auth.role == UserRole.CUSTOMER.value
    effective_mode = "CUSTOMER" if is_customer else payload.mode
    db_catalog = get_products(db, auth.shop.id)
    shop_ctx = {
        "shop_name": auth.shop.shop_name,
        "village_or_town": auth.shop.village_or_town,
        "opening_hour": "08:00",
        "closing_hour": "21:30",
        "home_delivery_available": auth.shop.home_delivery_available,
        "store_pickup_available": auth.shop.store_pickup_available,
    }
    try:
        result = process_assistant_turn(
            mode=effective_mode,
            user_message=payload.user_message,
            preferred_language_code=payload.preferred_language_code,
            shop=shop_ctx,
            products=db_catalog,
            recent_transcript=[t.model_dump() for t in payload.recent_transcript],
        )
    except (SarvamNotConfiguredError, SarvamServiceError) as exc:
        raise HTTPException(status_code=503, detail=str(exc))
    if is_customer or not db_catalog:
        result["proposed_stock_update"] = None
    if not db_catalog:
        result["proposed_order_draft"] = None
    return AssistantTurnResponse(**result)


@router.post("/stt")
async def speech_to_text(
    audio: UploadFile = File(...),
    language_code: str = Form(default="auto"),
    auth: AuthContext = Depends(get_current_auth),
):
    audio_bytes = await audio.read()
    try:
        return transcribe_audio_saaras(audio_bytes, language_code=None if language_code == "auto" else language_code)
    except SarvamNotConfiguredError as exc:
        raise HTTPException(status_code=503, detail=str(exc))


@router.post("/tts")
def text_to_speech(
    text: str = Form(...),
    language_code: str = Form(...),
    gender: str = Form(default="default"),
    auth: AuthContext = Depends(get_current_auth),
):
    try:
        return synthesize_speech_bulbul(text=text, language_code=language_code, gender=gender)
    except SarvamNotConfiguredError as exc:
        raise HTTPException(status_code=503, detail=str(exc))


@router.post("/webhooks/exotel/incoming")
def exotel_incoming_call(
    CallSid: str = Form(...),
    From: str = Form(...),
    To: str = Form(...),
    db: Session = Depends(get_db),
):
    return handle_incoming_call(db=db, call_sid=CallSid, caller=From, virtual_number=To)
