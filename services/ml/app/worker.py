from __future__ import annotations

import json
import logging
import os
import time
from typing import Any, Callable

import pika

from app.ml_pipeline import ModelRegistry
from app.worker_store import WorkerStore

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
logger = logging.getLogger("skillpath.ml_worker")

EXCHANGE_NAME = "skillpath.af.training.v1"
DLX_NAME = "skillpath.af.training.dlx.v1"
REQUESTS_QUEUE = "skillpath.af.training.requests.v1"
REQUESTS_DLQ = "skillpath.af.training.requests.dlq.v1"
STATUS_QUEUE = "skillpath.af.training.status.v1"
STATUS_DLQ = "skillpath.af.training.status.dlq.v1"
ROUTING_REQUESTED = "training.requested"
ROUTING_STATUS_UPDATED = "training.status.updated"


class InvalidMessageError(ValueError):
    pass


def validar_evento_solicitacao(raw_body: bytes | str) -> dict[str, Any]:
    try:
        data = json.loads(raw_body.decode("utf-8") if isinstance(raw_body, bytes) else raw_body)
    except Exception as exc:
        raise InvalidMessageError("JSON malformado") from exc

    if not isinstance(data, dict):
        raise InvalidMessageError("Envelope deve ser objeto JSON")
    if data.get("schemaVersion") != 1 or data.get("type") != ROUTING_REQUESTED:
        raise InvalidMessageError("schemaVersion ou type incompatível")

    job_id = data.get("jobId")
    correlation_id = data.get("correlationId")
    payload = data.get("payload")
    if not isinstance(job_id, str) or not job_id.strip():
        raise InvalidMessageError("jobId ausente")
    if not isinstance(correlation_id, str) or not correlation_id.strip():
        raise InvalidMessageError("correlationId ausente")
    if not isinstance(payload, dict):
        raise InvalidMessageError("payload ausente")

    dataset_id = payload.get("datasetId")
    dataset_versao = payload.get("datasetVersao")
    if not isinstance(dataset_id, str) or not isinstance(dataset_versao, str):
        raise InvalidMessageError("datasetId/datasetVersao inválidos")

    return {
        "jobId": job_id,
        "correlationId": correlation_id,
        "datasetId": dataset_id,
        "datasetVersao": dataset_versao,
    }


class TrainingProcessor:
    def __init__(self, registry: ModelRegistry, store: WorkerStore):
        self.registry = registry
        self.store = store

    def receber_mensagem(self, raw_body: bytes | str) -> bool:
        evento = validar_evento_solicitacao(raw_body)
        return self.store.registrar_recebimento(
            job_id=evento["jobId"],
            correlation_id=evento["correlationId"],
            dataset_id=evento["datasetId"],
            dataset_versao=evento["datasetVersao"],
        )

    def processar_proximo_job(self, lease_seconds: int = 120) -> dict[str, Any] | None:
        job = self.store.adquirir_proximo_job(lease_seconds=lease_seconds)
        if job is None:
            return None

        job_id = job["job_id"]
        attempt = int(job["attempt"])
        try:
            modelo = self.registry.treinar_e_publicar(
                dataset_id=job["dataset_id"],
                dataset_versao=job["dataset_versao"],
            )
            self.store.concluir_job(
                job_id=job_id,
                attempt=attempt,
                modelo_versao=modelo.versao,
                metricas=modelo.metricas,
            )
        except ValueError as exc:
            self.store.falhar_job(
                job_id=job_id,
                attempt=attempt,
                codigo="DATASET_INVALIDO",
                mensagem=str(exc),
            )
        except Exception:
            self.store.falhar_job(
                job_id=job_id,
                attempt=attempt,
                codigo="ERRO_TREINAMENTO",
                mensagem="Falha interna durante o treinamento do modelo",
            )
        return self.store.obter_job(job_id)

    def despachar_outbox(self, publisher: Callable[[str, str, str, str], None]) -> int:
        pendentes = self.store.listar_outbox_pendente()
        enviados = 0
        for item in pendentes:
            publisher(
                item["routing_key"],
                item["event_id"],
                item["correlation_id"],
                item["payload_json"],
            )
            self.store.marcar_outbox_publicado(item["event_id"])
            enviados += 1
        return enviados


def declarar_topologia(channel: pika.adapters.blocking_connection.BlockingChannel) -> None:
    channel.exchange_declare(exchange=EXCHANGE_NAME, exchange_type="topic", durable=True)
    channel.exchange_declare(exchange=DLX_NAME, exchange_type="direct", durable=True)

    channel.queue_declare(queue=REQUESTS_DLQ, durable=True)
    channel.queue_bind(queue=REQUESTS_DLQ, exchange=DLX_NAME, routing_key=REQUESTS_QUEUE)

    channel.queue_declare(queue=STATUS_DLQ, durable=True)
    channel.queue_bind(queue=STATUS_DLQ, exchange=DLX_NAME, routing_key=STATUS_QUEUE)

    channel.queue_declare(
        queue=REQUESTS_QUEUE,
        durable=True,
        arguments={
            "x-dead-letter-exchange": DLX_NAME,
            "x-dead-letter-routing-key": REQUESTS_QUEUE,
        },
    )
    channel.queue_bind(queue=REQUESTS_QUEUE, exchange=EXCHANGE_NAME, routing_key=ROUTING_REQUESTED)

    channel.queue_declare(
        queue=STATUS_QUEUE,
        durable=True,
        arguments={
            "x-dead-letter-exchange": DLX_NAME,
            "x-dead-letter-routing-key": STATUS_QUEUE,
        },
    )
    channel.queue_bind(queue=STATUS_QUEUE, exchange=EXCHANGE_NAME, routing_key=ROUTING_STATUS_UPDATED)


def executar_worker() -> None:
    amqp_url = os.getenv("RABBITMQ_URL", "amqp://guest:guest@rabbitmq:5672/")
    model_dir = os.getenv("ML_MODEL_DIR", "/data/models")
    worker_db = os.getenv("ML_WORKER_DB", os.path.join(model_dir, "worker_state.db"))

    registry = ModelRegistry(model_dir)
    store = WorkerStore(worker_db)
    processor = TrainingProcessor(registry=registry, store=store)

    while True:
        try:
            params = pika.URLParameters(amqp_url)
            connection = pika.BlockingConnection(params)
            channel = connection.channel()
            declarar_topologia(channel)
            channel.confirm_delivery()
            channel.basic_qos(prefetch_count=1)
            logger.info("ml-worker conectado ao RabbitMQ em %s", amqp_url)

            def publicar_evento(routing_key: str, event_id: str, correlation_id: str, payload_json: str) -> None:
                props = pika.BasicProperties(
                    content_type="application/json",
                    delivery_mode=2,
                    message_id=event_id,
                    correlation_id=correlation_id,
                )
                channel.basic_publish(
                    exchange=EXCHANGE_NAME,
                    routing_key=routing_key,
                    body=payload_json.encode("utf-8"),
                    properties=props,
                    mandatory=True,
                )

            while connection.is_open:
                method, _props, body = channel.basic_get(queue=REQUESTS_QUEUE, auto_ack=False)
                if method is not None:
                    try:
                        processor.receber_mensagem(body)
                        channel.basic_ack(delivery_tag=method.delivery_tag)
                    except InvalidMessageError as exc:
                        logger.warning("Mensagem inválida enviada à DLQ: %s", exc)
                        channel.basic_nack(delivery_tag=method.delivery_tag, requeue=False)

                job = processor.processar_proximo_job()
                if job is not None:
                    logger.info("Job %s processado com status %s", job["job_id"], job["status"])

                processor.despachar_outbox(publicar_evento)
                if method is None and job is None:
                    connection.process_data_events(time_limit=1.0)
                    time.sleep(0.5)
        except Exception as exc:
            logger.error("Conexão RabbitMQ interrompida (%s). Reconectando em 3s...", exc)
            time.sleep(3)


if __name__ == "__main__":
    executar_worker()