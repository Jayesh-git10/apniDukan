"""Add role-based access control columns to users table."""
from alembic import op
from sqlalchemy import Column, ForeignKey, Integer, String, inspect

from app.database import Base
from app.models import models  # noqa: F401 - register all SQLAlchemy models

revision = "20261226_add_user_role_rbac"
down_revision = "20261226_order_voice_confirm"
branch_labels = None
depends_on = None


def upgrade() -> None:
    bind = op.get_bind()
    Base.metadata.create_all(bind=bind)
    columns = {column["name"] for column in inspect(bind).get_columns("users")}
    if "role" not in columns:
        op.add_column(
            "users",
            Column("role", String(24), nullable=False, server_default="SHOP_OWNER"),
        )
    if "phone" not in columns:
        op.add_column(
            "users",
            Column("phone", String(32), nullable=False, server_default=""),
        )
    if "shop_id" not in columns:
        op.add_column(
            "users",
            Column("shop_id", Integer, ForeignKey("shops.id", ondelete="SET NULL"), nullable=True),
        )


def downgrade() -> None:
    bind = op.get_bind()
    columns = {column["name"] for column in inspect(bind).get_columns("users")}
    if "shop_id" in columns:
        op.drop_column("users", "shop_id")
    if "phone" in columns:
        op.drop_column("users", "phone")
    if "role" in columns:
        op.drop_column("users", "role")
