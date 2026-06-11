from __future__ import annotations

import json
import statistics
from collections import Counter
from pathlib import Path
from typing import Any

from packages.capture_schema.jsonl import read_jsonl
from packages.capture_schema.models import CameraSample, CaptureMetadata, FrameTimestamp, ImuSample


def _load_json(path: Path) -> dict[str, Any]:
    if not path.exists():
        return {}
    value = json.loads(path.read_text(encoding="utf-8"))
    if not isinstance(value, dict):
        raise ValueError(f"{path} must contain a JSON object")
    return value


def _metadata(raw_dir: Path) -> CaptureMetadata:
    return CaptureMetadata(**_load_json(raw_dir / "metadata.json"))


def _frames(raw_dir: Path) -> list[FrameTimestamp]:
    return [FrameTimestamp(**record) for record in read_jsonl(raw_dir / "frame_timestamps.jsonl")]


def _camera_samples(raw_dir: Path) -> list[CameraSample]:
    return [CameraSample(**record) for record in read_jsonl(raw_dir / "camera_samples.jsonl")]


def _imu_samples(raw_dir: Path) -> list[ImuSample]:
    return [ImuSample(**record) for record in read_jsonl(raw_dir / "imu_samples.jsonl")]


def _interval_stats(values: list[int], scale: float = 1.0) -> dict[str, float | None]:
    if len(values) < 2:
        return {"min": None, "median": None, "max": None}
    diffs = [(b - a) / scale for a, b in zip(values, values[1:])]
    return {"min": min(diffs), "median": statistics.median(diffs), "max": max(diffs)}


def _actual_fps(times: list[int], ticks_per_second: int) -> float | None:
    if len(times) < 2 or times[-1] <= times[0]:
        return None
    return round((len(times) - 1) * ticks_per_second / (times[-1] - times[0]), 4)


def _unique_non_none(values: list[Any]) -> set[Any]:
    normalized = []
    for value in values:
        if value is None:
            continue
        if isinstance(value, list):
            normalized.append(tuple(value))
        else:
            normalized.append(value)
    return set(normalized)


def _timestamp_report(frames: list[FrameTimestamp], camera_samples: list[CameraSample], raw_diagnostics: dict[str, Any]) -> dict[str, Any]:
    mapped = raw_diagnostics.get("mapped_frame_count")
    frame_count = len(frames)
    if mapped is None:
        mapped = sum(1 for frame in frames if frame.sensor_timestamp_ns is not None)
    return {
        "timestamp_quality": raw_diagnostics.get("timestamp_quality", "unknown"),
        "frame_count": frame_count,
        "camera_sample_count": len(camera_samples),
        "mapped_frame_count": mapped,
        "camera2_mapping_rate": round(mapped / frame_count, 4) if frame_count else 0.0,
        "unmatched_video_frames": raw_diagnostics.get("unmatched_video_frames"),
        "unmatched_camera_samples": raw_diagnostics.get("unmatched_camera_samples"),
        "warnings": raw_diagnostics.get("warnings", []),
    }


def _video_report(metadata: CaptureMetadata, frames: list[FrameTimestamp]) -> dict[str, Any]:
    pts = [frame.pts_us for frame in frames]
    sensor_times = [frame.sensor_timestamp_ns for frame in frames if frame.sensor_timestamp_ns is not None]
    return {
        "target_fps": metadata.target_fps,
        "actual_fps_from_pts": _actual_fps(pts, 1_000_000),
        "actual_fps_from_sensor_timestamps": _actual_fps(sensor_times, 1_000_000_000),
        "pts_interval_us": _interval_stats(pts),
        "sensor_interval_ms": _interval_stats(sensor_times, 1_000_000.0),
        "duration_us": metadata.actual_video_duration_us,
        "resolution": {"width": metadata.video_width, "height": metadata.video_height},
        "codec": metadata.video_codec,
        "bitrate_bps": metadata.bitrate_bps,
    }


def _camera_report(metadata: CaptureMetadata, camera_samples: list[CameraSample]) -> dict[str, Any]:
    focus_values = [sample.focus_distance_diopters for sample in camera_samples]
    exposure_values = [sample.exposure_time_ns for sample in camera_samples]
    iso_values = [sample.iso for sample in camera_samples]
    zoom_values = [sample.zoom_ratio for sample in camera_samples]
    crop_values = [sample.scaler_crop_region for sample in camera_samples]
    return {
        "sample_count": len(camera_samples),
        "focus_distance_unique_count": len(_unique_non_none(focus_values)),
        "exposure_time_unique_count": len(_unique_non_none(exposure_values)),
        "iso_unique_count": len(_unique_non_none(iso_values)),
        "zoom_ratio_unique_count": len(_unique_non_none(zoom_values)),
        "scaler_crop_region_unique_count": len(_unique_non_none(crop_values)),
        "stabilization_mode": metadata.stabilization_mode,
        "lens_intrinsics_available": metadata.lens_intrinsics is not None,
        "lens_distortion_available": metadata.lens_distortion is not None,
        "ae_lock_enabled": metadata.ae_lock_enabled,
        "af_lock_enabled": metadata.af_lock_enabled,
        "awb_lock_enabled": metadata.awb_lock_enabled,
    }


def _imu_report(frames: list[FrameTimestamp], imu_samples: list[ImuSample]) -> dict[str, Any]:
    timestamps = [sample.timestamp_ns for sample in imu_samples]
    frame_times = [frame.sensor_timestamp_ns for frame in frames if frame.sensor_timestamp_ns is not None]
    counts = Counter(sample.type for sample in imu_samples)
    per_type = {}
    for sensor_type in sorted(counts):
        samples = sorted((sample for sample in imu_samples if sample.type == sensor_type), key=lambda item: item.timestamp_ns)
        times = [sample.timestamp_ns for sample in samples]
        per_type[sensor_type] = {
            "count": len(samples),
            "timestamp_nondecreasing": all(a <= b for a, b in zip(times, times[1:])),
            "sample_rate_hz": _actual_fps(times, 1_000_000_000),
        }
    coverage = "missing"
    if timestamps and frame_times:
        coverage = "covered" if min(timestamps) <= min(frame_times) and max(timestamps) >= max(frame_times) else "not_covered"
    return {
        "sample_count": len(imu_samples),
        "global_timestamp_nondecreasing": all(a <= b for a, b in zip(timestamps, timestamps[1:])),
        "coverage": coverage,
        "per_type": per_type,
        "rotation_vector_available": any(sample.type == "rotation_vector" for sample in imu_samples),
        "game_rotation_vector_available": any(sample.type == "game_rotation_vector" for sample in imu_samples),
    }


def _frame_quality_report(normalized_dir: Path | None) -> dict[str, Any]:
    if normalized_dir is None:
        return {}
    decisions_path = normalized_dir / "frame_decisions.jsonl"
    windows_path = normalized_dir / "sensor_windows.jsonl"
    if not decisions_path.exists():
        return {}
    decisions = read_jsonl(decisions_path)
    windows = read_jsonl(windows_path) if windows_path.exists() else []
    return {
        "decision_count": len(decisions),
        "selected_count": sum(1 for decision in decisions if decision.get("selected") is True),
        "reason_counts": dict(Counter(reason for decision in decisions for reason in decision.get("reasons", []))),
        "sensor_flag_counts": dict(Counter(flag for window in windows for flag in window.get("flags", []))),
    }


def _warnings(metadata: CaptureMetadata, video: dict[str, Any], camera: dict[str, Any], imu: dict[str, Any], timestamp: dict[str, Any]) -> list[str]:
    warnings: list[str] = []
    actual_fps = video.get("actual_fps_from_pts")
    if isinstance(actual_fps, float) and actual_fps < metadata.target_fps * 0.9:
        warnings.append("actual_fps_below_target")
    if timestamp.get("camera2_mapping_rate", 0.0) < 0.95:
        warnings.append("low_camera2_mapping_rate")
    if camera.get("focus_distance_unique_count", 0) > 1:
        warnings.append("focus_distance_changed")
    if camera.get("exposure_time_unique_count", 0) > 1:
        warnings.append("exposure_time_changed")
    if camera.get("zoom_ratio_unique_count", 0) > 1 or camera.get("scaler_crop_region_unique_count", 0) > 1:
        warnings.append("zoom_or_crop_changed")
    stabilization = (metadata.stabilization_mode or "").lower()
    if stabilization not in {"off", "none", "disabled"}:
        warnings.append("stabilization_enabled_or_unknown")
    if not camera.get("lens_intrinsics_available"):
        warnings.append("lens_intrinsics_missing")
    if not camera.get("lens_distortion_available"):
        warnings.append("lens_distortion_missing")
    if imu.get("coverage") != "covered":
        warnings.append("imu_does_not_cover_frames")
    if imu.get("global_timestamp_nondecreasing") is False:
        warnings.append("imu_mixed_stream_not_globally_sorted")
    return sorted(set(warnings))


def build_capture_diagnostics_report(raw_dir: Path, normalized_dir: Path | None = None) -> dict[str, Any]:
    raw_dir = Path(raw_dir)
    metadata = _metadata(raw_dir)
    frames = _frames(raw_dir)
    camera_samples = _camera_samples(raw_dir)
    imu_samples = _imu_samples(raw_dir)
    raw_timestamp_diagnostics = _load_json(raw_dir / "timestamp_diagnostics.json")

    timestamp = _timestamp_report(frames, camera_samples, raw_timestamp_diagnostics)
    video = _video_report(metadata, frames)
    camera = _camera_report(metadata, camera_samples)
    imu = _imu_report(frames, imu_samples)
    frame_quality = _frame_quality_report(normalized_dir)
    warnings = _warnings(metadata, video, camera, imu, timestamp)

    return {
        "capture_id": metadata.capture_id,
        "summary": {
            "frame_count": len(frames),
            "camera_sample_count": len(camera_samples),
            "imu_sample_count": len(imu_samples),
            "warning_count": len(warnings),
        },
        "timestamp": timestamp,
        "video": video,
        "camera": camera,
        "imu": imu,
        "frame_quality": frame_quality,
        "warnings": warnings,
        "recommendations": _recommendations(warnings),
    }


def _recommendations(warnings: list[str]) -> list[str]:
    recommendations: list[str] = []
    if "actual_fps_below_target" in warnings:
        recommendations.append("lower target resolution/bitrate or inspect device camera FPS support")
    if "stabilization_enabled_or_unknown" in warnings:
        recommendations.append("disable video stabilization when possible")
    if "focus_distance_changed" in warnings:
        recommendations.append("use center focus lock before recording long reconstruction clips")
    if "imu_mixed_stream_not_globally_sorted" in warnings:
        recommendations.append("sort IMU samples by timestamp before fusion")
    return recommendations


def write_capture_diagnostics_report(raw_dir: Path, report_path: Path, normalized_dir: Path | None = None) -> dict[str, Any]:
    report = build_capture_diagnostics_report(raw_dir, normalized_dir=normalized_dir)
    report_path.parent.mkdir(parents=True, exist_ok=True)
    report_path.write_text(json.dumps(report, indent=2, ensure_ascii=True, sort_keys=True), encoding="utf-8")
    return report
