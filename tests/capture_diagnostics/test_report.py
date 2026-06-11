import json
from dataclasses import asdict
from pathlib import Path

from packages.capture_schema.jsonl import write_jsonl
from packages.capture_schema.models import CameraSample, CaptureMetadata, FrameTimestamp, ImuSample
from packages.capture_diagnostics.report import build_capture_diagnostics_report


def _write_metadata(raw_dir: Path) -> None:
    metadata = CaptureMetadata(
        schema_version="1.0",
        capture_id="capture_001",
        app_version="0.1.0",
        platform="android",
        device_manufacturer="Huawei",
        device_model="Phone",
        android_api_level=31,
        camera_id="0",
        lens_facing="back",
        sensor_orientation_degrees=90,
        video_width=1920,
        video_height=1080,
        target_fps=30,
        actual_video_duration_us=100_000,
        video_codec="video/avc",
        bitrate_bps=20_000_000,
        started_monotonic_ns=1_000,
        stopped_monotonic_ns=101_000_000,
        stabilization_mode="on_if_needed",
        focus_mode="continuous",
        zoom_ratio=1.0,
        ae_lock_enabled=True,
        af_lock_enabled=True,
        awb_lock_enabled=True,
    )
    (raw_dir / "metadata.json").write_text(json.dumps(asdict(metadata)), encoding="utf-8")


def test_capture_diagnostics_reports_actual_fps_camera_and_imu_risks(tmp_path):
    raw_dir = tmp_path / "capture" / "raw"
    raw_dir.mkdir(parents=True)
    _write_metadata(raw_dir)
    write_jsonl(
        raw_dir / "frame_timestamps.jsonl",
        [
            FrameTimestamp(frame_index=0, pts_us=0, sensor_timestamp_ns=1_000_000),
            FrameTimestamp(frame_index=1, pts_us=50_000, sensor_timestamp_ns=51_000_000),
            FrameTimestamp(frame_index=2, pts_us=100_000, sensor_timestamp_ns=101_000_000),
        ],
    )
    write_jsonl(
        raw_dir / "camera_samples.jsonl",
        [
            CameraSample(sensor_timestamp_ns=1_000_000, exposure_time_ns=8_000_000, iso=100, focus_distance_diopters=0.5),
            CameraSample(sensor_timestamp_ns=51_000_000, exposure_time_ns=8_000_000, iso=105, focus_distance_diopters=1.5),
            CameraSample(sensor_timestamp_ns=101_000_000, exposure_time_ns=8_000_000, iso=110, focus_distance_diopters=1.5),
        ],
    )
    write_jsonl(
        raw_dir / "imu_samples.jsonl",
        [
            ImuSample(type="gyro", timestamp_ns=1_000_000, x=0.0, y=0.0, z=0.1),
            ImuSample(type="accelerometer", timestamp_ns=900_000, x=0.0, y=0.0, z=9.8),
            ImuSample(type="gyro", timestamp_ns=101_000_000, x=0.0, y=0.0, z=0.1),
        ],
    )
    (raw_dir / "timestamp_diagnostics.json").write_text(
        json.dumps(
            {
                "timestamp_quality": "camera2_mapped",
                "video_frame_count": 3,
                "camera_sample_count": 3,
                "mapped_frame_count": 3,
                "unmatched_video_frames": 0,
                "unmatched_camera_samples": 0,
                "warnings": [],
            }
        ),
        encoding="utf-8",
    )

    report = build_capture_diagnostics_report(raw_dir)

    assert report["video"]["actual_fps_from_pts"] == 20.0
    assert "actual_fps_below_target" in report["warnings"]
    assert "focus_distance_changed" in report["warnings"]
    assert "stabilization_enabled_or_unknown" in report["warnings"]
    assert report["imu"]["global_timestamp_nondecreasing"] is False
    assert report["timestamp"]["camera2_mapping_rate"] == 1.0
