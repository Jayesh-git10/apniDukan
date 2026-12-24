"""Firebase Cloud Messaging (FCM) push notification service."""
from typing import Any, Dict

from app.core.config import get_settings


def send_fcm_push(device_token: str, title: str, body: str) -> Dict[str, Any]:
    settings = get_settings()
    if not all([settings.FIREBASE_PROJECT_ID, settings.FIREBASE_CLIENT_EMAIL, settings.FIREBASE_PRIVATE_KEY]):
        return {
            "sent": False,
            "status": "awaiting_configuration",
            "detail": "Firebase Admin credentials missing in backend/.env.",
        }
    if not device_token:
        return {"sent": False, "status": "skipped", "detail": "No FCM token registered for user."}

    import firebase_admin
    from firebase_admin import credentials, messaging

    if not firebase_admin._apps:
        cred = credentials.Certificate({
            "type": "service_account",
            "project_id": settings.FIREBASE_PROJECT_ID,
            "client_email": settings.FIREBASE_CLIENT_EMAIL,
            "private_key": settings.FIREBASE_PRIVATE_KEY.replace("\\n", "\n"),
            "token_uri": "https://oauth2.googleapis.com/token",
        })
        firebase_admin.initialize_app(cred)

    msg = messaging.Message(
        notification=messaging.Notification(title=title, body=body),
        token=device_token,
    )
    message_id = messaging.send(msg)
    return {"sent": True, "status": "sent", "message_id": message_id}
