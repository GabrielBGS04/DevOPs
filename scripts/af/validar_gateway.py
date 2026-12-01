"""Ensaio RF01–RF05 e RNF02 em um projeto Compose QA com volumes isolados."""
import argparse
from contextlib import contextmanager
from datetime import datetime, timezone
from getpass import getpass
from http.client import HTTPConnection
from http.cookies import SimpleCookie
import json
from pathlib import Path
import re
import subprocess
import time
from uuid import UUID, uuid4


def api(path, expected, body=None, *, session=None, key=None):
    headers = {"Accept": "application/json"}
    if session:
        headers["Cookie"] = "skillpath_af=" + session
    if key:
        headers["Idempotency-Key"] = key
    if body is not None:
        headers["Content-Type"] = "application/json"
    conn = HTTPConnection("127.0.0.1", 8088, timeout=175)
    try:
        conn.request("GET" if body is None else "POST", path,
                     json.dumps(body) if body is not None else None, headers)
        res = conn.getresponse()
        raw = res.read()
        if res.status != expected:
            raise AssertionError(f"{path}: HTTP {res.status}, esperado {expected}. "
                                 f"X-Request-Id={res.getheader('X-Request-Id')}.")
        data = json.loads(raw) if "json" in (res.getheader("Content-Type") or "") and raw else None
        return data, res.getheader("Set-Cookie")
    finally:
        conn.close()


def login(name):
    data, cookie = api("/api/af/sessao", 200, {"usuario": name, "senha": getpass(f"Senha de {name}: ")})
    assert cookie and "HttpOnly" in cookie and "SameSite=Strict" in cookie
    assert "token" not in data
    return data, SimpleCookie(cookie)["skillpath_af"].value


def retry(check, label, timeout=180):
    until = time.monotonic() + timeout
    while time.monotonic() < until:
        outcome = check()
        if outcome:
            return outcome
        time.sleep(2)
    raise TimeoutError(label)


def validate(project, record):
    def compose(*args):
        return subprocess.check_output(["docker", "compose", "-p", project, *args],
                                       text=True, encoding="utf-8", timeout=120).strip()

    @contextmanager
    def stopped(*services):
        try:
            compose("stop", *services)
            yield
        finally:
            compose("start", *services)

    def sql(database, sql_text):
        return compose("exec", "-T", "db", "psql", "-XAt", "-v", "ON_ERROR_STOP=1",
                       "-U", "postgres", "-d", database, "-c", sql_text)

    def healthy(service):
        return compose("ps", "--format", "{{.Health}}", service) == "healthy"

    def model_count():
        return int(compose("exec", "-T", "ml", "python", "-c",
                           "from pathlib import Path; print(len(list(Path('/data/models').glob('competencias-v*.joblib'))))"))

    required = {"gateway", "db", "app", "spring-ai", "ollama", "rabbitmq", "ml", "ml-worker",
                "ia", "integracoes", "mqtt"}
    assert required.issubset(compose("ps", "--status", "running", "--services").splitlines())
    ana, a = login("ana")
    bia, b = login("bia")
    assert ana["alunoId"] != bia["alunoId"] and ana["gestao"] and not bia["gestao"]
    api("/internal/v1/alunos/1/contexto-ia", 404, session=a)
    api("/api/alunos", 401)
    api("/api/alunos", 403, session=b)

    suffix = uuid4().hex[:8]
    student, _ = api("/api/alunos", 201, {"nome": f"Colaborador QA {suffix}", "plano": "BASICO"}, session=a)
    course, _ = api("/api/cursos", 201, {"nome": f"Curso QA {suffix}"}, session=a)
    alunos, _ = api("/api/alunos", 200, session=a)
    cursos, _ = api("/api/cursos", 200, session=a)
    assert any(x["id"] == student["id"] for x in alunos) and any(x["id"] == course["id"] for x in cursos)
    event = {"eventId": str(uuid4()), "tipo": "CONCLUSAO", "dispositivoId": "skillpath-af-test",
             "alunoId": student["id"], "cursoId": course["id"], "nota": 8.5}
    for _ in range(2):
        compose("exec", "-T", "mqtt", "mosquitto_pub", "-h", "127.0.0.1", "-t", "b1/atividades",
                "-q", "1", "-m", json.dumps(event, separators=(",", ":")))
    student_path = f"/api/alunos/{student['id']}"
    retry(lambda: api(student_path, 200, session=a)[0]["historico"].get(course["nome"]) == 8.5,
          "Conclusão MQTT não chegou ao Core.")
    aluno, _ = api(student_path, 200, session=a)
    assert aluno["cursosDisponiveis"] == 3
    ranks, _ = api("/api/ranking", 200, session=a)
    assert any(item["alunoId"] == student["id"] and item["cursosConcluidos"] == 1 for item in ranks)
    notification_query = ("select count(*), count(*) filter (where entregue) from b1_notificacao_outbox "
                          "where aluno_id = " + str(int(student["id"])))
    retry(lambda: sql("devops_db", notification_query) == "1|1", "Notificação não confirmada.")
    record("rf01_b1", alunoId=student["id"], cursoId=course["id"], eventoMqtt=event["eventId"],
           bonus=3, notificacoesEntregues=1)

    path = "/api/af/competencias/classificar"
    classification = {"alunoId": ana["alunoId"], "competencias": [
        {"codigo": "JAVA", "pontuacao": 84}, {"codigo": "DOCKER", "pontuacao": 42}, {"codigo": "SQL", "pontuacao": 68}]}
    initial, _ = api(path, 200, classification, session=a)
    api(path, 403, classification, session=b)
    assert initial["modeloVersao"] and len(initial["classificacoes"]) == 3
    record("rf02", inicial=initial, bloqueioOutroTitular=403)

    objective = {"alunoId": ana["alunoId"], "objetivo": "Estruturar testes automatizados de regressão com JUnit"}
    recommendations, _ = api("/api/af/recomendacoes", 200, objective, session=a)
    assert recommendations["status"] == "FUNDAMENTADO"
    source = recommendations["recomendacoes"][0]["fontes"][0]
    source_path = f"/api/af/fontes/{source['documentoId']}/{source['versao']}/{source['trechoId']}"
    trecho, _ = api(source_path, 200)
    assert trecho["texto"]
    vector = sql("skillpath_ai", "select distinct vector_dims(embedding) from rag.af_corpus_vectors")
    assert vector == "1024"
    record("rf03", recomendacao=recommendations, fonte=trecho["fonte"], dimensoes=int(vector))

    def propose():
        plan, _ = api("/api/af/agente/planejar", 201, objective, session=a)
        assert plan["acoes"]
        return plan["acoes"][0]

    action = propose()
    decision = f"/api/af/agente/acoes/{action['acaoId']}/autorizar"
    approval = {"decisao": "AUTORIZAR", "versao": action["versao"]}
    key = str(uuid4())
    api(decision, 404, approval, session=b, key=key)
    approved, _ = api(decision, 200, approval, session=a, key=key)
    assert approved["status"] == "EXECUTADA" and approved["resultado"]["metaId"]
    refused_action = propose()
    refused, _ = api(f"/api/af/agente/acoes/{refused_action['acaoId']}/autorizar", 200,
                     {"decisao": "RECUSAR", "versao": refused_action["versao"]}, session=a, key=str(uuid4()))
    assert refused["status"] == "RECUSADA"
    compose("restart", "spring-ai")
    retry(lambda: healthy("spring-ai"), "Spring AI não ficou pronto depois de reiniciar.")
    replay, _ = api(decision, 200, approval, session=a, key=key)
    assert replay == approved
    record("rf04", proposta=action, decisao=approved, recusa=refused, replayAposReinicio=True)

    resource = "/api/af/treinamentos"
    dataset = {"datasetId": "competencias-academico", "datasetVersao": "2"}

    def assert_outbox(job_id, published):
        # ID obtido da API, convertido para UUID antes de consultar a tabela do laboratório.
        job_id = UUID(job_id)
        value = sql("devops_db", "select publicado from af_training_outbox where job_id = '" + str(job_id) + "'")
        assert value == ("t" if published else "f"), (job_id, value)

    def training_failure(services, before):
        request_key = str(uuid4())
        states = []
        previous_count = model_count()
        with stopped(*services):
            job, _ = api(resource, 202, dataset, session=a, key=request_key)
            detail = f"{resource}/{job['id']}"
            queued, _ = api(detail, 200, session=a)
            assert job["status"] == queued["status"] == "QUEUED"
            states.append("QUEUED")
            api(detail, 404, session=b)
            if services == ("rabbitmq",):
                assert_outbox(job["id"], False)
            record("rnf02_aceite_durante_falha", servicos=services, http=202, job=queued,
                   outboxPendente=services == ("rabbitmq",))
            api("/api/cursos", 200, session=a)

        def poll_job():
            current, _ = api(detail, 200, session=a)
            if current["status"] not in states:
                states.append(current["status"])
            assert current["status"] != "FAILED", current
            return current if current["status"] == "COMPLETED" else None

        completed = retry(poll_job, "Treinamento não concluiu depois da recuperação.")
        assert_outbox(job["id"], True)
        retry(lambda: healthy("ml"), "ML não ficou pronto depois de reiniciar.")
        after, _ = api(path, 200, classification, session=a)
        assert after["modeloVersao"] == completed["modeloVersao"] != before
        repeated, _ = api(resource, 200, dataset, session=a, key=request_key)
        assert repeated["id"] == job["id"] and repeated["modeloVersao"] == completed["modeloVersao"]
        jobs, _ = api(resource + "?size=50", 200, session=a)
        assert sum(item["id"] == job["id"] for item in jobs["items"]) == 1
        assert model_count() == previous_count + 1
        record("rnf02_retomada", servicos=services, estadosObservados=states, job=completed,
               replayMesmoJob=True, modeloAtivo=after["modeloVersao"], outboxPublicada=True, modelosNovos=1)
        return after["modeloVersao"]

    newer = training_failure(("ml", "ml-worker"), initial["modeloVersao"])
    training_failure(("rabbitmq",), newer)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--project", required=True, help="Nome do projeto isolado com prefixo skillpath-af-qa-")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    if not re.fullmatch(r"skillpath-af-qa-[a-z0-9_-]+", args.project):
        parser.error("Use um projeto dedicado de QA com prefixo skillpath-af-qa-.")
    args.output.parent.mkdir(parents=True, exist_ok=True)
    cases = []

    def record(case, **evidence):
        cases.append({"caso": case, "hora": datetime.now(timezone.utc).isoformat(), **evidence})
        args.output.write_text(json.dumps(cases, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        print(case, flush=True)

    validate(args.project, record)


if __name__ == "__main__":
    main()
