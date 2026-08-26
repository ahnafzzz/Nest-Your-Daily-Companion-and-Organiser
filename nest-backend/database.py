from pathlib import Path

from sqlalchemy import inspect, text
from sqlmodel import SQLModel, Session, create_engine

BACKEND_ROOT = Path(__file__).resolve().parent
DATABASE_PATH = BACKEND_ROOT / "nest.db"
DATABASE_URL = f"sqlite:///{DATABASE_PATH.as_posix()}"

engine = create_engine(
    DATABASE_URL,
    echo=False,
    connect_args={"check_same_thread": False},
)

def create_db_and_tables():
    SQLModel.metadata.create_all(engine)
    # create_all does not add columns to an existing prototype database. This additive,
    # data-preserving compatibility migration enables safe client-request retries.
    with engine.begin() as connection:
        columns = {column["name"] for column in inspect(connection).get_columns("conversation_messages")}
        if "client_request_id" not in columns:
            connection.execute(text("ALTER TABLE conversation_messages ADD COLUMN client_request_id VARCHAR"))
        connection.execute(text(
            "CREATE INDEX IF NOT EXISTS ix_conversation_messages_client_request_id "
            "ON conversation_messages (client_request_id)"
        ))

async def get_session():
    with Session(engine) as session:
        yield session
