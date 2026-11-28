from __future__ import annotations

from fastapi.testclient import TestClient

from app.main import create_app
from app.ml_pipeline import ModelRegistry

TOKEN = "test-internal-token"
HEADERS = {"Authorization": f"Bearer {TOKEN}", "X-Request-Id": "req-test-123"}


def test_treinamento_metricas_e_versionamento(tmp_path):
    registry = ModelRegistry(tmp_path)
    m1 = registry.treinar_e_publicar("competencias-academico", "1")
    assert m1.versao == "competencias-v1"
    assert m1.metricas["accuracy"] >= 0.85
    assert m1.metricas["f1Macro"] >= 0.85
    assert (tmp_path / "competencias-v1.joblib").exists()
    assert (tmp_path / "active_model.json").exists()

    m2 = registry.treinar_e_publicar("competencias-academico", "2")
    assert m2.versao == "competencias-v2"
    assert registry.obter_modelo_ativo().versao == "competencias-v2"


def test_endpoint_classificacao_sucesso_e_ordem(tmp_path):
    app = create_app(model_dir=str(tmp_path), internal_token=TOKEN)
    with TestClient(app) as client:
        resp = client.post(
            "/internal/v1/classificacoes",
            headers=HEADERS,
            json={
                "competencias": [
                    {"codigo": "JAVA", "pontuacao": 92},
                    {"codigo": "DOCKER", "pontuacao": 15},
                    {"codigo": "SQL", "pontuacao": 58},
                ]
            },
        )
        assert resp.status_code == 200
        assert resp.headers["X-Request-Id"] == "req-test-123"
        data = resp.json()
        assert data["modeloVersao"] == "competencias-v1"
        assert [c["codigo"] for c in data["classificacoes"]] == ["JAVA", "DOCKER", "SQL"]
        assert data["classificacoes"][0]["nivel"] == "AVANCADO"
        assert data["classificacoes"][1]["nivel"] == "INICIANTE"
        assert data["classificacoes"][2]["nivel"] == "INTERMEDIARIO"
        for item in data["classificacoes"]:
            assert 0.0 <= item["confianca"] <= 1.0


def test_endpoint_rejeita_sem_credencial_tecnica(tmp_path):
    app = create_app(model_dir=str(tmp_path), internal_token=TOKEN)
    with TestClient(app) as client:
        resp = client.post(
            "/internal/v1/classificacoes",
            json={"competencias": [{"codigo": "JAVA", "pontuacao": 80}]},
        )
        assert resp.status_code == 401
        assert resp.headers["content-type"].startswith("application/problem+json")
        assert resp.json()["code"] == "CREDENCIAL_INVALIDA"


def test_endpoint_validacoes_contrato(tmp_path):
    app = create_app(model_dir=str(tmp_path), internal_token=TOKEN)
    with TestClient(app) as client:
        # Código desconhecido + pontuação fora do intervalo
        resp = client.post(
            "/internal/v1/classificacoes",
            headers=HEADERS,
            json={
                "competencias": [
                    {"codigo": "COBOL_INEXISTENTE", "pontuacao": 150},
                ]
            },
        )
        assert resp.status_code == 422
        body = resp.json()
        assert body["code"] == "COMPETENCIAS_INVALIDAS"
        codigos_violacao = {v["code"] for v in body["violations"]}
        assert "CODIGO_DESCONHECIDO" in codigos_violacao
        assert "FORA_DO_INTERVALO" in codigos_violacao

        # Código duplicado
        resp_dup = client.post(
            "/internal/v1/classificacoes",
            headers=HEADERS,
            json={
                "competencias": [
                    {"codigo": "JAVA", "pontuacao": 50},
                    {"codigo": "JAVA", "pontuacao": 70},
                ]
            },
        )
        assert resp_dup.status_code == 422
        assert resp_dup.json()["violations"][0]["code"] == "CODIGO_DUPLICADO"