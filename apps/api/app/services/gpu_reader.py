from __future__ import annotations

import subprocess
from typing import Any


QUERY = "index,name,memory.used,memory.total,utilization.gpu,temperature.gpu"


def _int(value: str) -> int:
    return int(value.strip())


def read_gpu_status() -> dict[str, Any]:
    try:
        completed = subprocess.run(
            [
                "nvidia-smi",
                f"--query-gpu={QUERY}",
                "--format=csv,noheader,nounits",
            ],
            check=True,
            capture_output=True,
            text=True,
            timeout=8,
        )
    except FileNotFoundError as exc:
        return {"available": False, "gpus": [], "error": str(exc)}
    except (subprocess.CalledProcessError, subprocess.TimeoutExpired) as exc:
        return {"available": False, "gpus": [], "error": str(exc)}

    gpus = []
    for line in completed.stdout.splitlines():
        if not line.strip():
            continue
        parts = [part.strip() for part in line.split(",")]
        if len(parts) != 6:
            continue
        index, name, memory_used, memory_total, utilization, temperature = parts
        gpus.append(
            {
                "index": _int(index),
                "name": name,
                "memory_used_mb": _int(memory_used),
                "memory_total_mb": _int(memory_total),
                "utilization_gpu_percent": _int(utilization),
                "temperature_c": _int(temperature),
            }
        )
    return {"available": True, "gpus": gpus, "error": None}
