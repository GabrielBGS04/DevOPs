from __future__ import annotations

import json
import sqlite3
import uuid
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Any


def _utc_now() -> datetime:
    return datetime.now(timezone.utc)


def _iso_utc(dt: datetime) -> str:
    return dt.isoformat().replace("+00:00", "Z")


class WorkerStore:
    def __init__(self, db_path: str | Path):
        self.db_path = Path(db_path)
        self.db_path.parent.mkdir(parents=True, exist_ok=True)
        self._init_schema()

    def _connect(self) -> sqlite3.Connection:
        conn = sqlite3.connect(self.db_path, timeout=30.0)
        conn.row_factory = sqlite3.Row
        return conn

    def _init_schema(self) -> None:
        with self._connect() as conn:
            conn.executescript(
                """
                CREATE TABLE IF NOT EXISTS worker_jobs (
                    job_id TEXT PRIMARY KEY,
                    correlation_id TEXT NOT NULL,
                    dataset_id TEXT NOT NULL,
                    dataset_versao TEXT NOT NULL,
                    status TEXT NOT NULL,
                    revision INTEGER NOT NULL,
                    attempt INTEGER NOT NULL DEFAULT 0,
                    lease_until TEXT,
                    modelo_versao TEXT,
                    erro_codigo TEXT,
                    erro_mensagem TEXT,
                    criado_em TEXT NOT NULL,
                    atualizado_em TEXT NOT NULL
                );

                CREATE TABLE IF NOT EXISTS worker_outbox (
                    event_id TEXT PRIMARY KEY,
                    job_id TEXT NOT NULL,
                    correlation_id TEXT NOT NULL,
                    routing_key TEXT NOT NULL,
                    payload_json TEXT NOT NULL,
                    published INTEGER NOT NULL DEFAULT 0,
                    criado_em TEXT NOT NULL,
                    publicado_em TEXT
                );
                """
            )

    def registrar_recebimento(
        self,
        job_id: str,
        correlation_id: str,
        dataset_id: str,
        dataset_versao: str,
    ) -> bool:
        """Registra recebimento com unicidade por job_id. Retorna False se for duplicata."""
        agora = _iso_utc(_utc_now())
        with self._connect() as conn:
            cur = conn.execute(
                """
                INSERT OR IGNORE INTO worker_jobs (
                    job_id, correlation_id, dataset_id, dataset_versao,
                    status, revision, attempt, criado_em, atualizado_em
                ) VALUES (?, ?, ?, ?, 'RECEIVED', 0, 0, ?, ?)
                """,
                (job_id, correlation_id, dataset_id, dataset_versao, agora, agora),
            )
            return cur.rowcount == 1

    def adquirir_proximo_job(self, lease_seconds: int = 120) -> dict[str, Any] | None:
        """Adquire job RECEIVED ou RUNNING com lease vencido e grava evento RUNNING na outbox."""
        agora_dt = _utc_now()
        agora = _iso_utc(agora_dt)
        lease_until = _iso_utc(agora_dt + timedelta(seconds=lease_seconds))

        with self._connect() as conn:
            row = conn.execute(
                """
                SELECT * FROM worker_jobs
                WHERE status = 'RECEIVED'
                   OR (status = 'RUNNING' AND (lease_until IS NULL OR lease_until <= ?))
                ORDER BY criado_em ASC
                LIMIT 1
                """,
                (agora,),
            ).fetchone()

            if row is None:
                return None

            novo_attempt = int(row["attempt"]) + 1
            era_received = row["status"] == "RECEIVED"

            conn.execute(
                """
                UPDATE worker_jobs
                SET status = 'RUNNING',
                    revision = 1,
                    attempt = ?,
                    lease_until = ?,
                    atualizado_em = ?
                WHERE job_id = ? AND status IN ('RECEIVED', 'RUNNING')
                """,
                (novo_attempt, lease_until, agora, row["job_id"]),
            )

            if era_received:
                self._enfileirar_status(
                    conn=conn,
                    job_id=row["job_id"],
                    correlation_id=row["correlation_id"],
                    payload={"revision": 1, "status": "RUNNING"},
                    occurred_at=agora,
                )

            atualizado = conn.execute(
                "SELECT * FROM worker_jobs WHERE job_id = ?", (row["job_id"],)
            ).fetchone()
            return dict(atualizado) if atualizado else None

    def concluir_job(
        self,
        job_id: str,
        attempt: int,
        modelo_versao: str,
        metricas: dict[str, Any],
    ) -> bool:
        """Marca COMPLETED (revisão 2) somente se attempt ainda for o atual."""
        agora = _iso_utc(_utc_now())
        with self._connect() as conn:
            row = conn.execute(
                "SELECT correlation_id FROM worker_jobs WHERE job_id = ? AND attempt = ? AND status = 'RUNNING'",
                (job_id, attempt),
            ).fetchone()
            if row is None:
                return False

            cur = conn.execute(
                """
                UPDATE worker_jobs
                SET status = 'COMPLETED',
                    revision = 2,
                    modelo_versao = ?,
                    lease_until = NULL,
                    atualizado_em = ?
                WHERE job_id = ? AND attempt = ? AND status = 'RUNNING'
                """,
                (modelo_versao, agora, job_id, attempt),
            )
            if cur.rowcount != 1:
                return False

            self._enfileirar_status(
                conn=conn,
                job_id=job_id,
                correlation_id=row["correlation_id"],
                payload={
                    "revision": 2,
                    "status": "COMPLETED",
                    "modeloVersao": modelo_versao,
                    "metricas": metricas,
                },
                occurred_at=agora,
            )
            return True

    def falhar_job(
        self,
        job_id: str,
        attempt: int,
        codigo: str,
        mensagem: str,
    ) -> bool:
        """Marca FAILED (revisão 2) somente se attempt ainda for o atual."""
        agora = _iso_utc(_utc_now())
        with self._connect() as conn:
            row = conn.execute(
                "SELECT correlation_id FROM worker_jobs WHERE job_id = ? AND attempt = ? AND status = 'RUNNING'",
                (job_id, attempt),
            ).fetchone()
            if row is None:
                return False

            cur = conn.execute(
                """
                UPDATE worker_jobs
                SET status = 'FAILED',
                    revision = 2,
                    erro_codigo = ?,
                    erro_mensagem = ?,
                    lease_until = NULL,
                    atualizado_em = ?
                WHERE job_id = ? AND attempt = ? AND status = 'RUNNING'
                """,
                (codigo, mensagem, agora, job_id, attempt),
            )
            if cur.rowcount != 1:
                return False

            self._enfileirar_status(
                conn=conn,
                job_id=job_id,
                correlation_id=row["correlation_id"],
                payload={
                    "revision": 2,
                    "status": "FAILED",
                    "falha": {"codigo": codigo, "mensagem": mensagem},
                },
                occurred_at=agora,
            )
            return True

    def _enfileirar_status(
        self,
        conn: sqlite3.Connection,
        job_id: str,
        correlation_id: str,
        payload: dict[str, Any],
        occurred_at: str,
    ) -> str:
        event_id = str(uuid.uuid4())
        envelope = {
            "schemaVersion": 1,
            "eventId": event_id,
            "type": "training.status.updated",
            "jobId": job_id,
            "correlationId": correlation_id,
            "occurredAt": occurred_at,
            "payload": payload,
        }
        conn.execute(
            """
            INSERT INTO worker_outbox (
                event_id, job_id, correlation_id, routing_key, payload_json, published, criado_em
            ) VALUES (?, ?, ?, 'training.status.updated', ?, 0, ?)
            """,
            (event_id, job_id, correlation_id, json.dumps(envelope, ensure_ascii=False), occurred_at),
        )
        return event_id

    def listar_outbox_pendente(self, limit: int = 50) -> list[dict[str, Any]]:
        with self._connect() as conn:
            rows = conn.execute(
                """
                SELECT * FROM worker_outbox
                WHERE published = 0
                ORDER BY criado_em ASC
                LIMIT ?
                """,
                (limit,),
            ).fetchall()
            return [dict(r) for r in rows]

    def marcar_outbox_publicado(self, event_id: str) -> None:
        agora = _iso_utc(_utc_now())
        with self._connect() as conn:
            conn.execute(
                "UPDATE worker_outbox SET published = 1, publicado_em = ? WHERE event_id = ?",
                (agora, event_id),
            )

    def obter_job(self, job_id: str) -> dict[str, Any] | None:
        with self._connect() as conn:
            row = conn.execute("SELECT * FROM worker_jobs WHERE job_id = ?", (job_id,)).fetchone()
            return dict(row) if row else None