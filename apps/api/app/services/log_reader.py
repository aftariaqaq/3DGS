from __future__ import annotations

from typing import Any

from app.services import storage

LOG_FILES = {
    "extract_frames": "extract_frames.log",
    "colmap_features": "colmap_features.log",
    "colmap_matching": "colmap_matching.log",
    "colmap_mapping": "colmap_mapping.log",
    "nerfstudio_process": "nerfstudio-process-data.log",
    "splatfacto": "splatfacto.log",
    "splatfacto_export": "splatfacto-export.log",
}


def read_job_log(job_id: str, stage: str, max_lines: int = 240) -> dict[str, Any]:
    if stage not in LOG_FILES:
        raise ValueError(f"Unknown log stage: {stage}")

    path = storage.job_logs_dir(job_id) / LOG_FILES[stage]
    if not path.exists():
        return {"job_id": job_id, "stage": stage, "path": str(path), "exists": False, "line_count": 0, "text": ""}

    lines = path.read_text(encoding="utf-8", errors="replace").splitlines(keepends=True)
    text = "".join(lines[-max(1, max_lines) :])
    return {
        "job_id": job_id,
        "stage": stage,
        "path": str(path),
        "exists": True,
        "line_count": len(lines),
        "text": text,
    }
