from __future__ import annotations

import json
import re
from pathlib import Path
from typing import Any

from app.models import JobStatus
from app.services import colmap_metrics_reader, job_store, metrics_reader, storage
from packages.capture_schema.jsonl import read_jsonl

FEATURES_RE = re.compile(r"Features:\s*(\d+)\s*\(SIFT\)", re.IGNORECASE)
SEES_RE = re.compile(r"=> Image sees\s*(\d+)\s*/\s*(\d+)\s*points", re.IGNORECASE)

PIPELINE = [
    ("video", "视频导入", JobStatus.EXTRACTING_FRAMES),
    ("selection", "关键帧筛选", JobStatus.EXTRACTING_FRAMES),
    ("features", "特征提取", JobStatus.COLMAP_FEATURES),
    ("matching", "特征匹配", JobStatus.COLMAP_MATCHING),
    ("mapping", "位姿重建", JobStatus.COLMAP_MAPPING),
    ("training", "模型训练", JobStatus.TRAINING_SPLAT),
    ("export", "导出预览", JobStatus.EXPORTING_MODEL),
]

STATUS_ORDER = {status: index for index, (_, _, status) in enumerate(PIPELINE)}


def _safe_read_json(path: Path) -> dict[str, Any]:
    if not path.exists():
        return {}
    try:
        value = json.loads(path.read_text(encoding="utf-8"))
    except Exception:
        return {}
    return value if isinstance(value, dict) else {}


def _safe_read_jsonl(path: Path) -> list[dict[str, Any]]:
    if not path.exists():
        return []
    try:
        return read_jsonl(path)
    except Exception:
        return []


def _count_images(path: Path) -> int:
    if not path.exists():
        return 0
    return sum(1 for candidate in path.iterdir() if candidate.suffix.lower() in {".jpg", ".jpeg", ".png"})


def _capture_root(job_id: str) -> Path:
    return storage.job_dir(job_id).parent.parent / "captures" / f"video_{job_id}"


def _number_stats(values: list[float]) -> dict[str, float | int | None]:
    if not values:
        return {"count": 0, "min": None, "max": None, "avg": None}
    return {
        "count": len(values),
        "min": min(values),
        "max": max(values),
        "avg": sum(values) / len(values),
    }


def _pipeline(job: dict[str, Any]) -> list[dict[str, str]]:
    status = job.get("status")
    failed = status == JobStatus.FAILED or status == JobStatus.FAILED.value
    current_status = job.get("error_stage") if failed else status
    current_index = STATUS_ORDER.get(current_status, -1)

    stages: list[dict[str, str]] = []
    for index, (key, label, stage_status) in enumerate(PIPELINE):
        if failed and current_status == stage_status:
            state = "failed"
        elif index < current_index:
            state = "completed"
        elif index == current_index:
            state = "running"
        elif status in {JobStatus.READY, JobStatus.READY.value}:
            state = "completed"
        else:
            state = "pending"
        stages.append({"key": key, "label": label, "state": state})
    return stages


def _video(job_id: str) -> dict[str, Any]:
    capture_root = _capture_root(job_id)
    metadata = _safe_read_json(capture_root / "raw" / "metadata.json")
    timestamps = _safe_read_jsonl(capture_root / "raw" / "frame_timestamps.jsonl")
    extracted = _count_images(capture_root / "normalized" / "frames")
    input_video = storage.job_input_dir(job_id) / "input.mp4"
    duration_us = metadata.get("actual_video_duration_us")
    return {
        "width": metadata.get("video_width"),
        "height": metadata.get("video_height"),
        "duration_seconds": round(float(duration_us) / 1_000_000, 3) if duration_us else None,
        "target_fps": metadata.get("target_fps"),
        "codec": metadata.get("video_codec"),
        "input_size_bytes": input_video.stat().st_size if input_video.exists() else None,
        "candidate_frames": len(timestamps),
        "extracted_frames": extracted,
        "extraction_progress": int(round((extracted / len(timestamps)) * 100)) if timestamps else 0,
    }


def _selection(job_id: str) -> dict[str, Any]:
    capture_dir = storage.job_dir(job_id) / "capture"
    selected = _safe_read_jsonl(capture_dir / "selected_frames.jsonl")
    scores = _safe_read_jsonl(capture_dir / "frame_scores.jsonl")
    return {
        "candidate_frames": len(scores),
        "selected_frames": len(selected),
        "selection_ratio": round(len(selected) / len(scores), 4) if scores else 0,
        "blur": _number_stats([float(record["blur"]) for record in scores if "blur" in record]),
        "exposure": _number_stats([float(record["exposure"]) for record in scores if "exposure" in record]),
        "texture": _number_stats([float(record["texture"]) for record in scores if "texture" in record]),
        "duplicate": _number_stats(
            [float(record["duplicate"]) for record in scores if record.get("duplicate") is not None]
        ),
    }


def _colmap(job_id: str) -> dict[str, Any]:
    metrics = colmap_metrics_reader.read_colmap_metrics(job_id)
    features_log = (storage.job_logs_dir(job_id) / "colmap_features.log").read_text(
        encoding="utf-8", errors="replace"
    ) if (storage.job_logs_dir(job_id) / "colmap_features.log").exists() else ""
    feature_counts = [int(match.group(1)) for match in FEATURES_RE.finditer(features_log)]
    mapping_log = (storage.job_logs_dir(job_id) / "colmap_mapping.log").read_text(
        encoding="utf-8", errors="replace"
    ) if (storage.job_logs_dir(job_id) / "colmap_mapping.log").exists() else ""
    sees = [(int(match.group(1)), int(match.group(2))) for match in SEES_RE.finditer(mapping_log)]
    metrics.update(
        {
            "average_features": round(sum(feature_counts) / len(feature_counts)) if feature_counts else None,
            "max_features": max(feature_counts) if feature_counts else None,
            "last_seen_points": sees[-1][0] if sees else None,
            "last_visible_points": sees[-1][1] if sees else None,
        }
    )
    return metrics


def _training(job_id: str) -> dict[str, Any]:
    metrics = metrics_reader.read_training_metrics(job_id)
    points = metrics.get("points", [])
    trend = "waiting"
    if len(points) >= 2:
        first = float(points[-min(len(points), 20)]["loss"])
        latest = float(points[-1]["loss"])
        if latest < first * 0.98:
            trend = "decreasing"
        elif latest > first * 1.02:
            trend = "increasing"
        else:
            trend = "flat"
    metrics["loss_trend"] = trend
    return metrics


def _export(job_id: str) -> dict[str, Any]:
    export_dir = storage.job_splatfacto_export_dir(job_id)
    ply_files = sorted(export_dir.glob("*.ply")) if export_dir.exists() else []
    latest = ply_files[-1] if ply_files else None
    job = job_store.read_job(job_id)
    return {
        "ply_exists": latest is not None,
        "ply_path": str(latest) if latest else None,
        "ply_size_bytes": latest.stat().st_size if latest else None,
        "scene_id": job.get("scene_id"),
        "viewer_url": f"/scenes/{job['scene_id']}/supersplat" if job.get("scene_id") else None,
        "fallback_viewer_url": f"/scenes/{job['scene_id']}/viewer" if job.get("scene_id") else None,
    }


def _health(job: dict[str, Any], training: dict[str, Any], colmap: dict[str, Any]) -> dict[str, str]:
    if job.get("status") == JobStatus.FAILED or job.get("status") == JobStatus.FAILED.value:
        return {"state": "error", "label": "失败", "message": job.get("error_message") or "Pipeline failed"}
    if training.get("loss_trend") == "increasing":
        return {"state": "warning", "label": "Loss 上升", "message": "最近训练 loss 呈上升趋势"}
    images_total = int(colmap.get("images_total") or 0)
    selected_model = colmap.get("selected_sparse_model") or {}
    registered = int(selected_model.get("registered_images") or colmap.get("registered_images") or 0)
    if images_total and registered and registered / images_total < 0.3:
        return {"state": "warning", "label": "注册率偏低", "message": "COLMAP 注册图片比例低于 30%"}
    return {"state": "ok", "label": "健康", "message": "Pipeline metrics look normal"}


def read_console(job_id: str) -> dict[str, Any]:
    job = job_store.read_job(job_id)
    video = _video(job_id)
    selection = _selection(job_id)
    colmap = _colmap(job_id)
    training = _training(job_id)
    export = _export(job_id)
    return {
        "job": job,
        "pipeline": _pipeline(job),
        "video": video,
        "selection": selection,
        "colmap": colmap,
        "training": training,
        "export": export,
        "health": _health(job, training, colmap),
    }
