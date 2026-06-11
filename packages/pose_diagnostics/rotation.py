from __future__ import annotations

import math

from packages.capture_schema.models import ImuSample


def integrate_gyro_rotation_deg(samples: list[ImuSample]) -> float:
    gyro_samples = sorted((sample for sample in samples if sample.type == "gyro"), key=lambda sample: sample.timestamp_ns)
    if len(gyro_samples) < 2:
        return 0.0

    rotation_rad = 0.0
    for previous, current in zip(gyro_samples, gyro_samples[1:]):
        dt_s = max(0.0, (current.timestamp_ns - previous.timestamp_ns) / 1_000_000_000.0)
        angular_speed = math.sqrt(previous.x**2 + previous.y**2 + previous.z**2)
        rotation_rad += angular_speed * dt_s
    return round(math.degrees(rotation_rad), 4)


def _rotation_ratio(colmap_rotation_deg: float, gyro_rotation_deg: float) -> float:
    if gyro_rotation_deg <= 1e-6:
        return float("inf") if colmap_rotation_deg > 0 else 0.0
    return round(colmap_rotation_deg / gyro_rotation_deg, 4)


def compare_rotation_step(
    *,
    frame_a: str,
    frame_b: str,
    dt_s: float,
    colmap_rotation_deg: float,
    gyro_integrated_rotation_deg: float,
) -> dict:
    flags: list[str] = []
    ratio = _rotation_ratio(colmap_rotation_deg, gyro_integrated_rotation_deg)

    if gyro_integrated_rotation_deg < 1.0 and colmap_rotation_deg > 8.0:
        flags.append("pose_rotation_jump")
    if gyro_integrated_rotation_deg > 5.0 and colmap_rotation_deg < 0.5:
        flags.append("pose_rotation_stuck")
    if ratio != float("inf") and (ratio > 5.0 or ratio < 0.2) and gyro_integrated_rotation_deg > 1.0:
        flags.append("rotation_ratio_outlier")

    return {
        "frame_a": frame_a,
        "frame_b": frame_b,
        "dt_s": dt_s,
        "colmap_rotation_deg": colmap_rotation_deg,
        "gyro_integrated_rotation_deg": gyro_integrated_rotation_deg,
        "rotation_ratio": ratio,
        "flags": flags,
    }
