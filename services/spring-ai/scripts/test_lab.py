"""Verifica RF03/RF04 com Core, Spring AI e Ollama em loopback."""
import argparse
import base64
import hashlib
import hmac
import json
import os
from pathlib import Path
import secrets
import socket
import subprocess
import tempfile
import time
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen
import uuid


def free_port():
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


def http(port, path, expected=200, body=None, token=None, headers=None):
    request_headers = dict(headers or {})
    if token:
        request_headers["Authorization"] = "Bearer " + token
    if body is not None:
        request_headers["Content-Type"] = "application/json"
    payload = None if body is None else json.dumps(body).encode()
    request = Request(f"http://127.0.0.1:{port}{path}", payload, request_headers)
    try:
        with urlopen(request, timeout=175) as response:
            status, raw = response.status, response.read()
    except HTTPError as response:
        status, raw = response.code, response.read()
    if status != expected:
        raise AssertionError(f"{path}: esperado {expected}, recebido {status}: {raw.decode(errors='replace')[:420]}")
    return json.loads(raw)


def wait_for(port, endpoint, process):
    deadline = time.monotonic() + 75
    while time.monotonic() < deadline:
        if process.poll() is not None:
            raise RuntimeError(f"Serviço encerrou durante a inicialização: código {process.returncode}.")
        try:
            payload = http(port, endpoint)
            if payload:
                return payload
        except (URLError, AssertionError):
            time.sleep(0.5)
    raise TimeoutError(f"Porta {port} sem disponibilidade em {endpoint}.")


def signed_token(secret, student):
    def encode(value):
        return base64.urlsafe_b64encode(value).decode().rstrip("=")

    claims = {"iss": "skillpath-af", "aud": "skillpath-api", "sub": f"aluno-{student}",
              "alunoId": student, "exp": int(time.time()) + 900,
              "scope": "recomendacoes:read agente:plan agente:authorize"}
    head = encode(b'{"alg":"HS256","typ":"JWT"}')
    body = encode(json.dumps(claims, separators=(",", ":")).encode())
    unsigned = f"{head}.{body}"
    signature = encode(hmac.new(secret.encode(), unsigned.encode(), hashlib.sha256).digest())
    return f"{unsigned}.{signature}"


def stop(process):
    if process.poll() is not None:
        return
    if os.name == "nt":
        result = subprocess.run(["taskkill.exe", "/PID", str(process.pid), "/T", "/F"], timeout=15,
                                stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        if result.returncode and process.poll() is None:
            result.check_returncode()
    else:
        os.killpg(process.pid, 15)
    process.wait(timeout=15)


def run(args, logs):
    ports = set()
    while len(ports) < 3:
        ports.add(free_port())
    core_port, ai_port, ollama_port = ports
    secret = secrets.token_hex(32)
    base = dict(os.environ, AF_AUTH_JWT_SECRET=secret, AF_AUTH_ISSUER="skillpath-af", SPRING_PROFILES_ACTIVE="default",
                AF_AUTH_AUDIENCE="skillpath-api", AF_IA_INTERNAL_TOKEN=secrets.token_hex(32),
                AF_IA_APPROVAL_SECRET=secrets.token_hex(32))
    processes = []

    def start(name, command, env):
        with (logs / f"{name}.log").open("wb") as log:
            platform = {"creationflags": subprocess.CREATE_NO_WINDOW} if os.name == "nt" else {"start_new_session": True}
            process = subprocess.Popen(command, env=env, cwd=logs, stdout=log,
                                       stderr=subprocess.STDOUT, **platform)
        processes.append(process)
        return process

    def start_core(name):
        return start(name, ["java", "-Xmx384m", "-jar", str(args.core), f"--server.port={core_port}",
                            "--server.address=127.0.0.1", "--af.training.dispatch.enabled=false",
                            "--b1.dispatch.enabled=false", "--spring.datasource.username=sa",
                            "--spring.datasource.password=",
                            f"--spring.datasource.url=jdbc:h2:file:{(logs / 'core').as_posix()}"], base)

    def start_ai(name):
        return start(name, ["java", "-Xmx256m", "-jar", str(args.ai)],
                     dict(base, AF_IA_BIND="127.0.0.1", AF_IA_PORT=str(ai_port),
                          AF_IA_CORE_URL=f"http://127.0.0.1:{core_port}",
                          AF_IA_DATASOURCE_URL=f"jdbc:h2:file:{(logs / 'decisoes').as_posix()}",
                          OLLAMA_BASE_URL=f"http://127.0.0.1:{ollama_port}",
                          OLLAMA_CHAT_MODEL=args.chat_model, OLLAMA_EMBEDDING_MODEL=args.embedding_model))

    def print_case(case, **fields):
        print(json.dumps({"caso": case, **fields}, ensure_ascii=True), flush=True)

    try:
        ollama = start("ollama", [str(args.ollama), "serve"],
                       dict(os.environ, OLLAMA_HOST=f"127.0.0.1:{ollama_port}", OLLAMA_MODELS=str(args.models),
                            OLLAMA_NUM_PARALLEL="1", OLLAMA_MAX_LOADED_MODELS="1", OLLAMA_NOHISTORY="1"))
        provider = wait_for(ollama_port, "/api/version", ollama)
        print_case("ollama", version=provider["version"], models=http(ollama_port, "/api/tags")["models"])
        core = start_core("core")
        ai = start_ai("spring-ai")
        wait_for(core_port, "/actuator/health", core)
        wait_for(ai_port, "/actuator/health/readiness", ai)
        with urlopen(f"http://127.0.0.1:{ai_port}/af/ia/index.html", timeout=10) as page:
            assert b"SkillPath AI" in page.read()
        print_case("pagina_individual_servida", http=200)
        student = http(core_port, "/api/alunos", 201, {"nome": "Aluno laboratorial AF", "plano": "PREMIUM"})["id"]
        course = http(core_port, "/api/cursos", 201, {"nome": "Testes Automatizados"})["id"]
        token = signed_token(secret, student)
        objective = {"alunoId": student, "objetivo": "Melhorar práticas de testes automatizados com JUnit e cenários de regressão"}
        rec = http(ai_port, "/api/af/recomendacoes", body=objective, token=token)
        print_case("recomendacao_real", resposta=rec)
        assert rec["status"] == "FUNDAMENTADO" and rec["recomendacoes"][0]["cursoId"] == course
        source = rec["recomendacoes"][0]["fontes"][0]
        source_path = "/api/af/fontes/{documentoId}/{versao}/{trechoId}".format(**source)
        verified = http(ai_port, source_path)
        assert verified["fonte"] == source and verified["curso"] == "Testes Automatizados"
        print_case("fonte_verificada", referencia=source)

        plan = http(ai_port, "/api/af/agente/planejar", 201, objective, token)
        print_case("tool_call_e_plano_real", acoes=plan["acoes"])
        action, = plan["acoes"]
        assert action["parametros"] == {"cursoId": course}
        path = f"/api/af/agente/acoes/{action['acaoId']}/autorizar"
        decision = {"decisao": "AUTORIZAR", "versao": action["versao"]}
        headers = {"Idempotency-Key": str(uuid.uuid4())}
        stop(core)
        problem = http(ai_port, path, 503, decision, token, headers)
        assert problem["code"] == "CORE_INDISPONIVEL"
        print_case("core_indisponivel_apos_decisao", http=503, code=problem["code"])
        stop(ai)
        core = start_core("core-recuperado")
        ai = start_ai("spring-ai-recuperado")
        wait_for(core_port, "/actuator/health", core)
        wait_for(ai_port, "/actuator/health/readiness", ai)
        confirmed = http(ai_port, path, 200, decision, token, headers)
        replay = http(ai_port, path, 200, decision, token, headers)
        assert replay == confirmed and confirmed["status"] == "EXECUTADA" and confirmed["resultado"]["metaId"]
        print_case("retomada_com_mesma_chave_apos_reinicios", resposta=confirmed, replay_identico=True)
        http(core_port, f"/api/alunos/{student}/concluir-curso", body={"cursoId": course, "nota": 9})
        without_evidence = http(ai_port, "/api/af/recomendacoes", body=objective, token=token)
        assert without_evidence == {"status": "SEM_EVIDENCIA", "recomendacoes": []}
        print_case("sem_evidencia_apos_conclusao", resposta=without_evidence)

        stop(ollama)
        unavailable = http(ai_port, "/api/af/recomendacoes", 503, objective, token)
        assert unavailable["code"] == "MODELO_INDISPONIVEL" and http(core_port, "/api/cursos")
        print_case("ollama_indisponivel_core_disponivel", http=503, code=unavailable["code"])
        stop(ai)
        assert http(core_port, "/api/cursos")
        print_case("spring_ai_indisponivel_core_disponivel", http=200)
    except Exception:
        for log in logs.glob("*.log"):
            print(f"{log.name}:\n" + "\n".join(log.read_text(errors="replace").splitlines()[-12:]), flush=True)
        raise
    finally:
        cleanup_failures = []
        for process in reversed(processes):
            try:
                stop(process)
            except (OSError, subprocess.SubprocessError) as exception:
                cleanup_failures.append(str(exception))
        for port in (core_port, ai_port, ollama_port):
            with socket.socket() as probe:
                probe.settimeout(1)
                if probe.connect_ex(("127.0.0.1", port)) == 0:
                    cleanup_failures.append(f"Porta temporária ainda aberta: {port}.")
        if cleanup_failures:
            raise RuntimeError(" ".join(cleanup_failures))
        print_case("recursos_encerrados", portas=[core_port, ai_port, ollama_port])


def main():
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ollama", required=True, type=Path)
    parser.add_argument("--models", required=True, type=Path)
    parser.add_argument("--chat-model", default="qwen2.5:3b")
    parser.add_argument("--embedding-model", default="bge-m3")
    parser.add_argument("--core", type=Path, default=root / "target/devops-0.0.1-SNAPSHOT.jar")
    parser.add_argument("--ai", type=Path, default=root / "services/spring-ai/target/spring-ai-1.0.0-SNAPSHOT.jar")
    args = parser.parse_args()
    for field in ("ollama", "models", "core", "ai"):
        path = getattr(args, field).resolve(strict=True)
        setattr(args, field, path)
    with tempfile.TemporaryDirectory(prefix="skillpath-af-") as directory:
        run(args, Path(directory))


if __name__ == "__main__":
    main()
