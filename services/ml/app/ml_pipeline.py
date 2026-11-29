from __future__ import annotations

import json
import os
import tempfile
import time
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

import joblib
import numpy as np
from sklearn.compose import ColumnTransformer
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import accuracy_score, f1_score
from sklearn.model_selection import train_test_split
from sklearn.pipeline import Pipeline
from sklearn.preprocessing import OneHotEncoder, StandardScaler

from app.domain import (
    CATALOGO_COMPETENCIAS,
    DATASETS_PERMITIDOS,
    NIVEIS_COMPETENCIA,
    CompetenciaInput,
)


@dataclass
class ModeloCarregado:
    versao: str
    pipeline: Pipeline
    catalogo: list[str]
    metricas: dict[str, Any]
    dataset_id: str
    dataset_versao: str
    treinado_em: str
    # Pesos extraídos do pipeline treinado para inferência de baixa latência (RNF01)
    indice_codigo: dict[str, int]
    classes: list[str]
    coef: np.ndarray
    intercept: np.ndarray
    scaler_mean: float
    scaler_scale: float


def _extrair_parametros_rapidos(pipeline: Pipeline, catalogo: list[str]) -> dict[str, Any]:
    ct: ColumnTransformer = pipeline.named_steps["preprocessamento"]
    scaler: StandardScaler = ct.named_transformers_["pontuacao"]
    clf: LogisticRegression = pipeline.named_steps["classificador"]
    return {
        "indice_codigo": {codigo: idx for idx, codigo in enumerate(catalogo)},
        "classes": [str(c) for c in clf.classes_],
        "coef": np.asarray(clf.coef_, dtype=np.float64),
        "intercept": np.asarray(clf.intercept_, dtype=np.float64),
        "scaler_mean": float(scaler.mean_[0]),
        "scaler_scale": float(scaler.scale_[0]),
    }


def gerar_dataset_sintetico(
    dataset_id: str = "competencias-academico",
    dataset_versao: str = "1",
) -> tuple[np.ndarray, np.ndarray]:
    chave = (dataset_id, dataset_versao)
    if chave not in DATASETS_PERMITIDOS:
        raise ValueError(f"Dataset não suportado: {dataset_id}@{dataset_versao}")

    cfg = DATASETS_PERMITIDOS[chave]
    rng = np.random.default_rng(cfg["seed"])
    n_por_comp = int(cfg["amostras_por_competencia"])
    ruido_std = float(cfg["ruido_std"])

    linhas_x: list[list[Any]] = []
    linhas_y: list[str] = []

    for codigo, limiares in CATALOGO_COMPETENCIAS.items():
        pontuacoes = rng.uniform(0.0, 100.0, size=n_por_comp)
        ruido = rng.normal(0.0, ruido_std, size=n_por_comp)
        efetivas = pontuacoes + ruido

        for p, ef in zip(pontuacoes, efetivas):
            if ef < limiares["corte_intermediario"]:
                rotulo = "INICIANTE"
            elif ef < limiares["corte_avancado"]:
                rotulo = "INTERMEDIARIO"
            else:
                rotulo = "AVANCADO"
            linhas_x.append([codigo, float(round(p, 4))])
            linhas_y.append(rotulo)

    return np.array(linhas_x, dtype=object), np.array(linhas_y, dtype=object)


def construir_pipeline(catalogo: list[str], seed: int) -> Pipeline:
    preprocessador = ColumnTransformer(
        transformers=[
            (
                "codigo",
                OneHotEncoder(categories=[catalogo], handle_unknown="ignore"),
                [0],
            ),
            (
                "pontuacao",
                StandardScaler(),
                [1],
            ),
        ]
    )
    classificador = LogisticRegression(
        max_iter=500,
        random_state=seed,
    )
    return Pipeline(
        steps=[
            ("preprocessamento", preprocessador),
            ("classificador", classificador),
        ]
    )


class ModelRegistry:
    """Gerencia treinamento, versionamento, persistência atômica e carregamento seguro."""

    def __init__(self, model_dir: str | Path, reload_check_interval_s: float = 1.0):
        self.model_dir = Path(model_dir)
        self.model_dir.mkdir(parents=True, exist_ok=True)
        self.pointer_file = self.model_dir / "active_model.json"
        self.reload_check_interval_s = reload_check_interval_s
        self._cache: ModeloCarregado | None = None
        self._cache_mtime: float = -1.0
        self._last_check_monotonic: float = 0.0

    def _proxima_versao(self) -> str:
        existentes = sorted(self.model_dir.glob("competencias-v*.joblib"))
        maior = 0
        for arq in existentes:
            sufixo = arq.stem.replace("competencias-v", "")
            if sufixo.isdigit():
                maior = max(maior, int(sufixo))
        return f"competencias-v{maior + 1}"

    def treinar_e_publicar(
        self,
        dataset_id: str = "competencias-academico",
        dataset_versao: str = "1",
        versao_forcada: str | None = None,
    ) -> ModeloCarregado:
        chave = (dataset_id, dataset_versao)
        if chave not in DATASETS_PERMITIDOS:
            raise ValueError(f"Dataset inválido: {dataset_id}@{dataset_versao}")

        seed = int(DATASETS_PERMITIDOS[chave]["seed"])
        catalogo = sorted(CATALOGO_COMPETENCIAS.keys())
        X, y = gerar_dataset_sintetico(dataset_id, dataset_versao)

        X_train, X_test, y_train, y_test = train_test_split(
            X, y, test_size=0.2, random_state=seed, stratify=y
        )

        pipeline = construir_pipeline(catalogo, seed=seed)
        pipeline.fit(X_train, y_train)

        y_pred = pipeline.predict(X_test)
        metricas = {
            "accuracy": round(float(accuracy_score(y_test, y_pred)), 4),
            "f1Macro": round(float(f1_score(y_test, y_pred, average="macro")), 4),
            "amostrasTreino": int(len(X_train)),
            "amostrasTeste": int(len(X_test)),
            "classes": list(NIVEIS_COMPETENCIA),
        }

        versao = versao_forcada or self._proxima_versao()
        treinado_em = datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")
        artefato_final = self.model_dir / f"{versao}.joblib"

        pacote = {
            "versao": versao,
            "pipeline": pipeline,
            "catalogo": catalogo,
            "metricas": metricas,
            "dataset_id": dataset_id,
            "dataset_versao": dataset_versao,
            "treinado_em": treinado_em,
        }

        with tempfile.NamedTemporaryFile(dir=self.model_dir, suffix=".tmp", delete=False) as tmp:
            tmp_path = Path(tmp.name)
        try:
            joblib.dump(pacote, tmp_path)
            os.replace(tmp_path, artefato_final)
        except Exception:
            if tmp_path.exists():
                tmp_path.unlink(missing_ok=True)
            raise

        meta_ponteiro = {
            "versao": versao,
            "arquivo": artefato_final.name,
            "datasetId": dataset_id,
            "datasetVersao": dataset_versao,
            "metricas": metricas,
            "treinadoEm": treinado_em,
        }
        with tempfile.NamedTemporaryFile(
            mode="w", encoding="utf-8", dir=self.model_dir, suffix=".tmp", delete=False
        ) as tmp_ptr:
            json.dump(meta_ponteiro, tmp_ptr, ensure_ascii=False, indent=2)
            tmp_ptr_path = Path(tmp_ptr.name)
        os.replace(tmp_ptr_path, self.pointer_file)

        modelo = ModeloCarregado(**pacote, **_extrair_parametros_rapidos(pipeline, catalogo))
        self._cache = modelo
        self._cache_mtime = self.pointer_file.stat().st_mtime
        self._last_check_monotonic = time.monotonic()
        return modelo

    def obter_modelo_ativo(self, treinar_se_ausente: bool = True) -> ModeloCarregado:
        agora = time.monotonic()
        if self._cache is not None and (agora - self._last_check_monotonic) < self.reload_check_interval_s:
            return self._cache

        if not self.pointer_file.exists():
            if not treinar_se_ausente:
                raise FileNotFoundError("Nenhum modelo publicado encontrado.")
            return self.treinar_e_publicar(versao_forcada="competencias-v1")

        mtime = self.pointer_file.stat().st_mtime
        self._last_check_monotonic = agora
        if self._cache is not None and mtime == self._cache_mtime:
            return self._cache

        ponteiro = json.loads(self.pointer_file.read_text(encoding="utf-8"))
        artefato = self.model_dir / ponteiro["arquivo"]
        pacote = joblib.load(artefato)
        modelo = ModeloCarregado(
            **pacote,
            **_extrair_parametros_rapidos(pacote["pipeline"], pacote["catalogo"]),
        )
        self._cache = modelo
        self._cache_mtime = mtime
        return modelo

    def classificar(self, competencias: list[CompetenciaInput]) -> dict[str, Any]:
        modelo = self.obter_modelo_ativo(treinar_se_ausente=True)
        col_pont = len(modelo.catalogo)
        coef_pont = modelo.coef[:, col_pont]

        resultados: list[dict[str, Any]] = []
        for comp in competencias:
            idx = modelo.indice_codigo[comp.codigo]
            z = (comp.pontuacao - modelo.scaler_mean) / modelo.scaler_scale
            logits = modelo.coef[:, idx] + coef_pont * z + modelo.intercept
            shifted = logits - np.max(logits)
            exps = np.exp(shifted)
            probs = exps / np.sum(exps)
            best_idx = int(np.argmax(probs))
            resultados.append(
                {
                    "codigo": comp.codigo,
                    "nivel": modelo.classes[best_idx],
                    "confianca": round(float(probs[best_idx]), 4),
                }
            )

        return {
            "modeloVersao": modelo.versao,
            "classificacoes": resultados,
        }