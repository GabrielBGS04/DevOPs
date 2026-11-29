from __future__ import annotations

import json
import sqlite3
import uuid

import pytest

from app.ml_pipeline import ModelRegistry
from app.worker import InvalidMessageError, TrainingProcessor
from app.worker_store import WorkerStore


def _evento_training_requested(job_id: str, dataset_id: str = "competencias-academico", versao: str = "1") -> bytes:
    return json.dumps(
        {
            "schemaVersion": 1,
            "eventId": str(uuid.uuid4()),
            "type": "training.requested",
            "jobId": job_id,
            "correlationId": str(uuid.uuid4()),
            "occurredAt": "2026-11-28T20:00:00Z",
            "payload": {"datasetId": dataset_id, "datasetVersao": versao},
        }
    ).encode("utf-8")


def test_fluxo_completo_treinamento_e_outbox(tmp_path):
    registry = ModelRegistry(tmp_path / "models")
    store = WorkerStore(tmp_path / "worker.db")
    processor = TrainingProcessor(registry, store)

    job_id = str(uuid.uuid4())
    assert processor.receber_mensagem(_evento_training_requested(job_id)) is True
    # Mensagem duplicada com o mesmo jobId deve ser ignorada (idempotência)
    assert processor.receber_mensagem(_evento_training_requested(job_id)) is False

    resultado = processor.processar_proximo_job()
    assert resultado is not None
    assert resultado["status"] == "COMPLETED"
    assert resultado["revision"] == 2
    assert resultado["modelo_versao"] == "competencias-v1"

    publicados: list[dict] = []

    def fake_publish(routing_key, event_id, correlation_id, payload_json):
        publicados.append(
            {
                "routing_key": routing_key,
                "event_id": event_id,
                "correlation_id": correlation_id,
                "body": json.loads(payload_json),
            }
        )

    qtd = processor.despachar_outbox(fake_publish)
    assert qtd == 2
    assert publicados[0]["body"]["payload"]["revision"] == 1
    assert publicados[0]["body"]["payload"]["status"] == "RUNNING"
    assert publicados[1]["body"]["payload"]["revision"] == 2
    assert publicados[1]["body"]["payload"]["status"] == "COMPLETED"
    assert publicados[1]["body"]["payload"]["modeloVersao"] == "competencias-v1"

    # Outbox vazia após publicação
    assert processor.despachar_outbox(fake_publish) == 0


def test_dataset_invalido_gera_failed(tmp_path):
    registry = ModelRegistry(tmp_path / "models")
    store = WorkerStore(tmp_path / "worker.db")
    processor = TrainingProcessor(registry, store)

    job_id = str(uuid.uuid4())
    processor.receber_mensagem(_evento_training_requested(job_id, dataset_id="inexistente", versao="99"))

    resultado = processor.processar_proximo_job()
    assert resultado is not None
    assert resultado["status"] == "FAILED"
    assert resultado["revision"] == 2
    assert resultado["erro_codigo"] == "DATASET_INVALIDO"


def test_recuperacao_lease_vencido_invalida_tentativa_antiga(tmp_path):
    store = WorkerStore(tmp_path / "worker.db")
    job_id = str(uuid.uuid4())
    store.registrar_recebimento(job_id, str(uuid.uuid4()), "competencias-academico", "1")

    tentativa_1 = store.adquirir_proximo_job(lease_seconds=60)
    assert tentativa_1["attempt"] == 1

    # Simula expiração do lease no banco
    with sqlite3.connect(tmp_path / "worker.db") as conn:
        conn.execute("UPDATE worker_jobs SET lease_until = '2020-01-01T00:00:00Z' WHERE job_id = ?", (job_id,))

    tentativa_2 = store.adquirir_proximo_job(lease_seconds=60)
    assert tentativa_2["attempt"] == 2

    # Tentativa antiga não consegue concluir o job
    assert store.concluir_job(job_id, attempt=1, modelo_versao="competencias-v1", metricas={}) is False
    # Tentativa atual consegue concluir
    assert store.concluir_job(job_id, attempt=2, modelo_versao="competencias-v1", metricas={"accuracy": 0.95}) is True


def test_mensagem_invalida_levanta_erro_para_dlq(tmp_path):
    processor = TrainingProcessor(ModelRegistry(tmp_path / "models"), WorkerStore(tmp_path / "worker.db"))
    with pytest.raises(InvalidMessageError):
        processor.receber_mensagem(b'{"invalido": true}')