from __future__ import annotations

from pathlib import Path

from packages.capture_schema.models import FrameTimestamp, ImuSample
from packages.colmap_pose.metrics import rotation_degrees_between, translation_distance
from packages.colmap_pose.reader import ColmapImagePose
from packages.pose_diagnostics.rotation import compare_rotation_step, integrate_gyro_rotation_deg
from packages.sensor_fusion.timeline import frame_time_ns, samples_between


def _image_basename(value: str | None) -> str:
    if not value:
        return ""
    return Path(value).name


def _frame_index_from_name(name: str) -> int | None:
    stem = Path(name).stem
    if "_" not in stem:
        return None
    try:
        return int(stem.rsplit("_", 1)[-1])
    except ValueError:
        return None


def _selected_timestamp_map(
    selected_frames: list[dict],
    frames: list[FrameTimestamp],
) -> dict[str, int]:
    frame_times = {frame.frame_index: frame_time_ns(frame) for frame in frames}
    result: dict[str, int] = {}
    for selected in selected_frames:
        image_name = _image_basename(selected.get("image"))
        timestamp = selected.get("timestamp_ns")
        if timestamp is None:
            index = selected.get("frame_index")
            if index is not None:
                timestamp = frame_times.get(int(index))
        if image_name and timestamp is not None:
            result[image_name] = int(timestamp)
    for frame in frames:
        result.setdefault(f"frame_{frame.frame_index:06d}.jpg", frame_time_ns(frame))
    return result


def _pose_time(pose: ColmapImagePose, timestamp_by_name: dict[str, int]) -> int | None:
    if pose.image_name in timestamp_by_name:
        return timestamp_by_name[pose.image_name]
    index = _frame_index_from_name(pose.image_name)
    if index is None:
        return None
    return timestamp_by_name.get(f"frame_{index:06d}.jpg")


def compare_colmap_poses_with_imu(
    poses: list[ColmapImagePose],
    selected_frames: list[dict],
    frames: list[FrameTimestamp],
    imu_samples: list[ImuSample],
) -> dict:
    timestamp_by_name = _selected_timestamp_map(selected_frames, frames)
    timed_poses = [
        (timestamp, pose)
        for pose in poses
        for timestamp in [_pose_time(pose, timestamp_by_name)]
        if timestamp is not None
    ]
    timed_poses.sort(key=lambda item: item[0])

    segments = []
    for (time_a, pose_a), (time_b, pose_b) in zip(timed_poses, timed_poses[1:]):
        start = min(time_a, time_b)
        end = max(time_a, time_b)
        dt_s = (end - start) / 1_000_000_000.0
        imu_window = samples_between(imu_samples, start, end)
        segment = compare_rotation_step(
            frame_a=pose_a.image_name,
            frame_b=pose_b.image_name,
            dt_s=round(dt_s, 6),
            colmap_rotation_deg=round(rotation_degrees_between(pose_a, pose_b), 4),
            gyro_integrated_rotation_deg=integrate_gyro_rotation_deg(imu_window),
        )
        segment["colmap_translation"] = round(translation_distance(pose_a, pose_b), 6)
        segment["imu_sample_count"] = len(imu_window)
        segments.append(segment)

    warnings = sorted(
        {
            "pose_rotation_jump_detected"
            if "pose_rotation_jump" in segment["flags"]
            else "pose_rotation_stuck_detected"
            if "pose_rotation_stuck" in segment["flags"]
            else "rotation_ratio_outlier_detected"
            for segment in segments
            for flag in segment["flags"]
            if flag in {"pose_rotation_jump", "pose_rotation_stuck", "rotation_ratio_outlier"}
        }
    )

    selected_count = len(selected_frames)
    return {
        "registered_images": len(poses),
        "selected_images": selected_count,
        "registration_rate": round(len(poses) / selected_count, 4) if selected_count else 0.0,
        "timed_registered_images": len(timed_poses),
        "segments": segments,
        "warnings": warnings,
    }
