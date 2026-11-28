from __future__ import annotations

import math
import re
from dataclasses import dataclass
from typing import Any

CODIGO_REGEX = re.compile(r"^[A-Z0-9_]{1,64}$")

NIVEIS_COMPETENCIA = ("INICIANTE", "INTERMEDIARIO", "AVANCADO")

# Catálogo oficial da versão atual do modelo (com limiar acadêmico de dificuldade)
CATALOGO_COMPETENCIAS: dict[str, dict[str, float]] = {
    "JAVA": {"corte_intermediario": 45.0, "corte_avancado": 76.0},
    "PYTHON": {"corte_intermediario": 42.0, "corte_avancado": 74.0},
    "SPRING_BOOT": {"corte_intermediario": 48.0, "corte_avancado": 78.0},
    "DEVOPS": {"corte_intermediario": 46.0, "corte_avancado": 77.0},
    "DOCKER": {"corte_intermediario": 40.0, "corte_avancado": 72.0},
    "KUBERNETES": {"corte_intermediario": 50.0, "corte_avancado": 80.0},
    "SQL": {"corte_intermediario": 40.0, "corte_avancado": 72.0},
    "TESTES_AUTOMATIZADOS": {"corte_intermediario": 44.0, "corte_avancado": 75.0},
    "ARQUITETURA": {"corte_intermediario": 50.0, "corte_avancado": 80.0},
    "MACHINE_LEARNING": {"corte_intermediario": 48.0, "corte_avancado": 79.0},
    "RABBITMQ": {"corte_intermediario": 45.0, "corte_avancado": 76.0},
    "SEGURANCA": {"corte_intermediario": 47.0, "corte_avancado": 78.0},
}

DATASETS_PERMITIDOS: dict[tuple[str, str], dict[str, Any]] = {
    ("competencias-academico", "1"): {
        "seed": 42,
        "amostras_por_competencia": 180,
        "ruido_std": 3.5,
    },
    ("competencias-academico", "2"): {
        "seed": 2026,
        "amostras_por_competencia": 240,
        "ruido_std": 2.8,
    },
}


@dataclass(frozen=True)
class CompetenciaInput:
    codigo: str
    pontuacao: float


class ValidationErrorDetail(Exception):
    def __init__(self, code: str, title: str, violations: list[dict[str, str]], status: int = 422):
        super().__init__(title)
        self.code = code
        self.title = title
        self.violations = violations
        self.status = status


def validar_competencias(payload: Any, catalogo_ativo: set[str]) -> list[CompetenciaInput]:
    if not isinstance(payload, dict) or "competencias" not in payload:
        raise ValidationErrorDetail(
            code="PAYLOAD_INVALIDO",
            title="Corpo da requisição inválido",
            violations=[{"field": "competencias", "code": "OBRIGATORIO"}],
            status=400,
        )

    itens = payload["competencias"]
    if not isinstance(itens, list) or len(itens) < 1 or len(itens) > 50:
        raise ValidationErrorDetail(
            code="COMPETENCIAS_INVALIDAS",
            title="Informe entre 1 e 50 competências",
            violations=[{"field": "competencias", "code": "TAMANHO_INVALIDO"}],
            status=422,
        )

    violations: list[dict[str, str]] = []
    vistos: set[str] = set()
    resultado: list[CompetenciaInput] = []

    for idx, item in enumerate(itens):
        if not isinstance(item, dict):
            violations.append({"field": f"competencias[{idx}]", "code": "OBJETO_INVALIDO"})
            continue

        codigo = item.get("codigo")
        pontuacao = item.get("pontuacao")

        codigo_ok = True
        if not isinstance(codigo, str) or not CODIGO_REGEX.match(codigo):
            violations.append({"field": f"competencias[{idx}].codigo", "code": "FORMATO_INVALIDO"})
            codigo_ok = False
        elif codigo in vistos:
            violations.append({"field": f"competencias[{idx}].codigo", "code": "CODIGO_DUPLICADO"})
            codigo_ok = False
        elif codigo not in catalogo_ativo:
            violations.append({"field": f"competencias[{idx}].codigo", "code": "CODIGO_DESCONHECIDO"})
            codigo_ok = False
        else:
            vistos.add(codigo)

        pontuacao_ok = True
        if isinstance(pontuacao, bool) or not isinstance(pontuacao, (int, float)):
            violations.append({"field": f"competencias[{idx}].pontuacao", "code": "TIPO_INVALIDO"})
            pontuacao_ok = False
        elif not math.isfinite(float(pontuacao)) or float(pontuacao) < 0.0 or float(pontuacao) > 100.0:
            violations.append({"field": f"competencias[{idx}].pontuacao", "code": "FORA_DO_INTERVALO"})
            pontuacao_ok = False

        if codigo_ok and pontuacao_ok:
            resultado.append(CompetenciaInput(codigo=codigo, pontuacao=float(pontuacao)))

    if violations:
        raise ValidationErrorDetail(
            code="COMPETENCIAS_INVALIDAS",
            title="Verifique os valores das competências",
            violations=violations,
            status=422,
        )

    return resultado