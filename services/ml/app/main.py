from __future__ import annotations

import os
import uuid
from contextlib import asynccontextmanager
from typing import Any

from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse

from app.domain import ValidationErrorDetail, validar_competencias
from app.ml_pipeline import ModelRegistry


def _get_model_dir() -> str:
    return os.getenv("ML_MODEL_DIR", "./data/models")


def _get_internal_token() -> str:
    return os.getenv("ML_INTERNAL_TOKEN", "skillpath-internal-dev-token")


def _problem_response(
    status: int,
    code: str,
    title: str,
    request_id: str,
    violations: list[dict[str, str]] | None = None,
) -> JSONResponse:
    body: dict[str, Any] = {
        "status": status,
        "code": code,
        "title": title,
        "requestId": request_id,
    }
    if violations:
        body["violations"] = violations
    return JSONResponse(
        status_code=status,
        content=body,
        media_type="application/problem+json",
        headers={"X-Request-Id": request_id},
    )


def create_app(model_dir: str | None = None, internal_token: str | None = None) -> FastAPI:
    registry = ModelRegistry(model_dir or _get_model_dir())
    expected_token = internal_token if internal_token is not None else _get_internal_token()

    @asynccontextmanager
    async def lifespan(_app: FastAPI):
        # Garante modelo inicial treinado automaticamente na subida
        registry.obter_modelo_ativo(treinar_se_ausente=True)
        yield

    app = FastAPI(title="SkillPath AI - ML Service", version="1.0.0", lifespan=lifespan)
    app.state.registry = registry

    @app.get("/health")
    async def health() -> dict[str, Any]:
        modelo = registry.obter_modelo_ativo(treinar_se_ausente=True)
        return {
            "status": "UP",
            "modeloVersao": modelo.versao,
            "metricas": modelo.metricas,
        }

    @app.post("/internal/v1/classificacoes")
    async def classificar_competencias(request: Request) -> JSONResponse:
        request_id = request.headers.get("X-Request-Id") or uuid.uuid4().hex

        auth = request.headers.get("Authorization", "")
        if not auth.startswith("Bearer ") or auth[7:].strip() != expected_token:
            return _problem_response(
                status=401,
                code="CREDENCIAL_INVALIDA",
                title="Credencial técnica ausente ou inválida",
                request_id=request_id,
            )

        try:
            payload = await request.json()
        except Exception:
            return _problem_response(
                status=400,
                code="JSON_INVALIDO",
                title="Não foi possível interpretar o corpo JSON",
                request_id=request_id,
            )

        try:
            modelo = registry.obter_modelo_ativo(treinar_se_ausente=True)
            competencias = validar_competencias(payload, set(modelo.catalogo))
            resposta = registry.classificar(competencias)
        except ValidationErrorDetail as exc:
            return _problem_response(
                status=exc.status,
                code=exc.code,
                title=exc.title,
                request_id=request_id,
                violations=exc.violations,
            )
        except Exception:
            return _problem_response(
                status=503,
                code="MODELO_INDISPONIVEL",
                title="Serviço de classificação temporariamente indisponível",
                request_id=request_id,
            )

        return JSONResponse(
            status_code=200,
            content=resposta,
            headers={"X-Request-Id": request_id},
        )

    return app


app = create_app()