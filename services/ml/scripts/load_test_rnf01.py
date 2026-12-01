"""Mede RF02 com usuários concorrentes e conexões HTTP persistentes por usuário."""
from __future__ import annotations

import argparse
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from getpass import getpass
from http.client import HTTPConnection, HTTPException
from http.cookies import SimpleCookie
import json
from math import ceil
import os
from pathlib import Path
import platform
import statistics
from threading import Barrier
import time
from urllib.parse import urlsplit


COMPETENCIAS = [
    {"codigo": "JAVA", "pontuacao": 84},
    {"codigo": "DOCKER", "pontuacao": 42},
    {"codigo": "SQL", "pontuacao": 68},
]
PUBLIC_PATH = "/api/af/competencias/classificar"
PRIVATE_PATH = "/internal/v1/classificacoes"


def post(connection, path, payload, headers):
    connection.request("POST", path, payload, headers)
    response = connection.getresponse()
    return response.status, response.getheader("Set-Cookie"), response.read()


def measure(args):
    origin = urlsplit(args.base_url)
    if origin.scheme != "http" or origin.hostname not in {"127.0.0.1", "localhost"}:
        raise ValueError("Use uma origem HTTP de loopback para o ensaio acadêmico.")
    if args.users < 1 or args.requests_per_user < 1:
        raise ValueError("Informe quantidades positivas.")
    path = PRIVATE_PATH if args.mode == "ml" else PUBLIC_PATH
    headers = {"Content-Type": "application/json"}
    payload = {"competencias": COMPETENCIAS}
    token = os.getenv("RNF01_TOKEN")
    warmup = HTTPConnection(origin.hostname, origin.port, timeout=10)
    try:
        if args.mode == "ml":
            if not token:
                raise ValueError("Defina RNF01_TOKEN para o diagnóstico direto de ML.")
            headers["Authorization"] = "Bearer " + token
        else:
            password = os.getenv("RNF01_PASSWORD") or getpass(f"Senha de {args.user}: ")
            status, cookie, raw = post(warmup, "/api/af/sessao",
                                       json.dumps({"usuario": args.user, "senha": password}), headers)
            if status != 200 or cookie is None:
                raise RuntimeError(f"Falha ao autenticar no laboratório (HTTP {status}).")
            session = SimpleCookie(cookie)["skillpath_af"].value
            payload["alunoId"] = json.loads(raw)["alunoId"]
            if args.mode == "core":
                headers["Authorization"] = "Bearer " + session
            else:
                headers["Cookie"] = "skillpath_af=" + session

        serialized = json.dumps(payload).encode()
        status, _, result = post(warmup, path, serialized, headers)
        if status != 200 or not json.loads(result).get("modeloVersao"):
            raise RuntimeError(f"Aquecimento falhou (HTTP {status}).")
    finally:
        warmup.close()

    started = []
    barrier = Barrier(args.users + 1, action=lambda: started.append(time.perf_counter()))

    def worker():
        conn = HTTPConnection(origin.hostname, origin.port, timeout=10)
        samples = []
        try:
            barrier.wait(timeout=60)
            for _ in range(args.requests_per_user):
                t0 = time.perf_counter()
                error = model = None
                try:
                    status, _, raw = post(conn, path, serialized, headers)
                    if status == 200:
                        model = json.loads(raw)["modeloVersao"]
                        if not model:
                            error = "MODELO_SEM_VERSAO"
                    else:
                        error = f"HTTP_{status}"
                except (OSError, HTTPException, ValueError, KeyError) as exc:
                    error = type(exc).__name__
                    conn.close()
                samples.append(((time.perf_counter() - t0) * 1000, error, model))
            return samples
        finally:
            conn.close()

    with ThreadPoolExecutor(max_workers=args.users) as executor:
        futures = [executor.submit(worker) for _ in range(args.users)]
        barrier.wait(timeout=60)
        results = [item for future in futures for item in future.result()]
        duration = time.perf_counter() - started[0]
    latencies = sorted(ms for ms, _, _ in results)
    errors = Counter(error for _, error, _ in results if error)
    models = sorted({model for _, _, model in results if model})
    count = len(results)
    good = sum(ms <= 2000 and error is None for ms, error, _ in results)

    def percentile(p):
        return round(latencies[ceil(count * p) - 1], 2)

    return {
        "executadoEm": datetime.now(timezone.utc).isoformat(),
        "alvo": args.base_url.rstrip("/") + path,
        "modo": args.mode,
        "ambienteGerador": {"sistema": platform.platform(), "python": platform.python_version(),
                            "cpusLogicas": os.cpu_count()},
        "parametros": {"usuariosSimultaneos": args.users, "requisicoesPorUsuario": args.requests_per_user,
                       "totalRequisicoes": count, "metodo": "barreira inicial, uma conexão HTTP por usuário"},
        "modelos": models,
        "resultados": {"duracaoSegundos": round(duration, 3), "throughputReqPorSegundo": round(count / duration, 2),
                       "latenciaMediaMs": round(statistics.mean(latencies), 2),
                       "p50Ms": percentile(.50), "p95Ms": percentile(.95), "p99Ms": percentile(.99),
                       "erros": sum(errors.values()), "errosPorMotivo": errors,
                       "taxaErrosPercent": round(100 * sum(errors.values()) / count, 2),
                       "taxaSucessoPercent": round(100 * (count - sum(errors.values())) / count, 2),
                       "taxaSucessoEmAte2sPercent": round(100 * good / count, 2),
                       "aprovacaoRNF01": args.mode == "gateway" and args.users == 300
                       and args.requests_per_user >= 3 and good / count >= .95 and not errors},
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-url", default="http://127.0.0.1:8088")
    parser.add_argument("--mode", choices=("gateway", "core", "ml"), default="gateway")
    parser.add_argument("--users", type=int, default=300)
    parser.add_argument("--requests-per-user", type=int, default=3)
    parser.add_argument("--user", default="ana")
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    report = json.dumps(measure(args), ensure_ascii=False, indent=2)
    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(report + "\n", encoding="utf-8")
    print(report)


if __name__ == "__main__":
    main()
