from __future__ import annotations

import asyncio
import json
import os
import platform
import statistics
import time
from datetime import datetime, timezone
from pathlib import Path

import httpx

TARGET_URL = os.getenv("RNF01_URL", "http://127.0.0.1:8000/internal/v1/classificacoes")
TOKEN = os.getenv("RNF01_TOKEN", "skillpath-internal-dev-token")
CONCURRENCY = int(os.getenv("RNF01_USERS", "300"))
REQUESTS_PER_USER = int(os.getenv("RNF01_REQS_PER_USER", "3"))
OUTPUT_PATH = Path(os.getenv("RNF01_OUTPUT", "docs/af/gabriel/evidencias/rnf01-load-test.json"))

PAYLOAD = {
    "competencias": [
        {"codigo": "JAVA", "pontuacao": 84},
        {"codigo": "DOCKER", "pontuacao": 42},
        {"codigo": "SQL", "pontuacao": 68},
    ]
}


def percentile(values: list[float], p: float) -> float:
    if not values:
        return 0.0
    ordered = sorted(values)
    idx = min(len(ordered) - 1, max(0, int(round((p / 100.0) * (len(ordered) - 1)))))
    return ordered[idx]


async def worker(client: httpx.AsyncClient, user_idx: int, latencies: list[float], errors: list[str]) -> None:
    headers = {
        "Authorization": f"Bearer {TOKEN}",
        "Content-Type": "application/json",
    }
    for req_idx in range(REQUESTS_PER_USER):
        headers["X-Request-Id"] = f"rnf01-u{user_idx}-r{req_idx}"
        t0 = time.perf_counter()
        try:
            resp = await client.post(TARGET_URL, json=PAYLOAD, headers=headers)
            elapsed_ms = (time.perf_counter() - t0) * 1000.0
            latencies.append(elapsed_ms)
            if resp.status_code != 200:
                errors.append(f"HTTP {resp.status_code}")
        except Exception as exc:
            elapsed_ms = (time.perf_counter() - t0) * 1000.0
            latencies.append(elapsed_ms)
            errors.append(type(exc).__name__)


async def main() -> None:
    latencies: list[float] = []
    errors: list[str] = []

    limits = httpx.Limits(max_connections=CONCURRENCY + 50, max_keepalive_connections=CONCURRENCY)
    timeout = httpx.Timeout(10.0, connect=3.0)

    t_start = time.perf_counter()
    async with httpx.AsyncClient(limits=limits, timeout=timeout) as client:
        tasks = [worker(client, i, latencies, errors) for i in range(CONCURRENCY)]
        await asyncio.gather(*tasks)
    total_time_s = time.perf_counter() - t_start

    total_reqs = len(latencies)
    error_rate = (len(errors) / total_reqs * 100.0) if total_reqs else 100.0
    p50 = round(percentile(latencies, 50), 2)
    p95 = round(percentile(latencies, 95), 2)
    p99 = round(percentile(latencies, 99), 2)
    avg = round(statistics.mean(latencies), 2) if latencies else 0.0
    throughput = round(total_reqs / total_time_s, 2) if total_time_s > 0 else 0.0

    report = {
        "executadoEm": datetime.now(timezone.utc).isoformat().replace("+00:00", "Z"),
        "alvo": TARGET_URL,
        "ambiente": {
            "sistema": platform.platform(),
            "python": platform.python_version(),
            "cpus": os.cpu_count(),
        },
        "parametros": {
            "usuariosSimultaneos": CONCURRENCY,
            "requisicoesPorUsuario": REQUESTS_PER_USER,
            "totalRequisicoes": total_reqs,
        },
        "resultados": {
            "duracaoTotalSegundos": round(total_time_s, 3),
            "throughputReqPorSegundo": throughput,
            "latenciaMediaMs": avg,
            "p50Ms": p50,
            "p95Ms": p95,
            "p99Ms": p99,
            "erros": len(errors),
            "taxaErrosPercent": round(error_rate, 2),
            "rnf01AtendidoP95Ate2000ms": p95 <= 2000.0 and len(errors) == 0,
        },
    }

    OUTPUT_PATH.parent.mkdir(parents=True, exist_ok=True)
    OUTPUT_PATH.write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    print(json.dumps(report, indent=2, ensure_ascii=False))


if __name__ == "__main__":
    asyncio.run(main())