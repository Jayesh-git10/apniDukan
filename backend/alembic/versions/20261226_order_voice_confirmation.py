"""Add order voice-confirmation tracking."""
from alembic import op
from sqlalchemy import Column, String, inspect

from app.database import Base
from app.models import models  # noqa: F401 - register all SQLAlchemy models

revision = "20261226_order_voice_confirmation"
down_revision = None
branch_labels = None
depends_on = None


def upgrade() -> None:
    bind = op.get_bind()
    Base.metadata.create_all(bind=bind)
    columns = {column["name"] for column in inspect(bind).get_columns("orders")}
    if "confirmation_call_status" not in columns:
        op.add_column(
            "orders",
            Column("confirmation_call_status", String(32), nullable=False, server_default="not_requested"),
        )
    if "sarvam_confirmation_cohort_id" not in columns:
        op.add_column(
            "orders",
            Column("sarvam_confirmation_cohort_id", String(120), nullable=False, server_default=""),
        )


def downgrade() -> None:
    bind = op.get_bind()
    columns = {column["name"] for column in inspect(bind).get_columns("orders")}
    if "sarvam_confirmation_cohort_id" in columns:
        op.drop_column("orders", "sarvam_confirmation_cohort_id")
    if "confirmation_call_status" in columns:
        op.drop_column("orders", "confirmation_call_status")
