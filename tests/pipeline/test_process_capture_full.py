import json
from dataclasses import asdict
from pathlib import Path

from PIL import Image

from packages.capture_schema.checksums import sha256_file
from packages.capture_schema.jsonl import read_jsonl, write_jsonl
from packages.capture_schema.models import CameraSample, CaptureEvent, CaptureMetadata, ChecksumManifest, FrameTimestamp, ImuSample
from packages.pipeline.full_capture import process_capture_full


def _write_image(path: Path, pixels: list[list[int]]) -> None:
    image = Image.new("L", (len(pixels[0]), len(pixels)))
    image.putdata([value for row in pixels for value in row])
    image.save(path)


def _write_flat_bundle(bundle: Path) -> None:
    bundle.mkdir()
    metadata = CaptureMetadata(
        schema_version="1.0",
        capture_id="capture_full_001",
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
        stabilization_mode="off",
        zoom_ratio=1.0,
    )
    (bundle / "metadata.json").write_text(json.dumps(asdict(metadata)), encoding="utf-8")
    (bundle / "video.mp4").write_bytes(b"fake video")
    write_jsonl(
        bundle / "frame_timestamps.jsonl",
        [
            FrameTimestamp(frame_index=0, pts_us=0, sensor_timestamp_ns=1_000_000),
            FrameTimestamp(frame_index=1, pts_us=50_000, sensor_timestamp_ns=51_000_000),
        ],
    )
    write_jsonl(
        bundle / "camera_samples.jsonl",
        [CameraSample(sensor_timestamp_ns=1_000_000), CameraSample(sensor_timestamp_ns=51_000_000)],
    )
    write_jsonl(
        bundle / "imu_samples.jsonl",
        [
            ImuSample(type="gyro", timestamp_ns=1_000_000, x=0.0, y=0.0, z=0.01),
            ImuSample(type="gyro", timestamp_ns=51_000_000, x=0.0, y=0.0, z=0.01),
        ],
    )
    write_jsonl(bundle / "events.jsonl", [CaptureEvent(timestamp_ns=1_000_000, type="capture_started")])
    (bundle / "timestamp_diagnostics.json").write_text(
        json.dumps(
            {
                "timestamp_quality": "camera2_mapped",
                "video_frame_count": 2,
                "camera_sample_count": 2,
                "mapped_frame_count": 2,
                "unmatched_video_frames": 0,
                "unmatched_camera_samples": 0,
                "warnings": [],
            }
        ),
        encoding="utf-8",
    )
    manifest = ChecksumManifest(
        files={
            name: sha256_file(bundle / name)
            for name in [
                "video.mp4",
                "metadata.json",
                "frame_timestamps.jsonl",
                "camera_samples.jsonl",
                "imu_samples.jsonl",
                "events.jsonl",
                "timestamp_diagnostics.json",
            ]
        }
    )
    (bundle / "checksums.json").write_text(json.dumps(asdict(manifest)), encoding="utf-8")


def test_process_capture_full_imports_runs_colmap_and_writes_reports(tmp_path):
    bundle = tmp_path / "phone_bundle"
    _write_flat_bundle(bundle)

    def fake_extractor(video_path: Path, frames_dir: Path, frame_count: int) -> list[Path]:
        frames_dir.mkdir(parents=True, exist_ok=True)
        paths = [frames_dir / f"frame_{index:06d}.jpg" for index in range(frame_count)]
        _write_image(paths[0], [[0, 255, 0], [255, 128, 255], [0, 255, 0]])
        _write_image(paths[1], [[255, 0, 255], [0, 128, 0], [255, 0, 255]])
        return paths

    def fake_colmap(job_root: Path) -> Path:
        model_dir = job_root / "colmap" / "sparse" / "0"
        model_dir.mkdir(parents=True)
        (model_dir / "images.txt").write_text(
            "\n".join(
                [
                    "1 1 0 0 0 0 0 0 1 frame_000000.jpg",
                    "",
                    "2 0.7071068 0 0 0.7071068 0 0 0 1 frame_000001.jpg",
                    "",
                ]
            ),
            encoding="utf-8",
        )
        return model_dir

    result = process_capture_full(
        bundle,
        tmp_path / "captures",
        tmp_path / "jobs",
        job_id="job_full_001",
        max_frames=2,
        min_time_distance_ns=0,
        frame_extractor=fake_extractor,
        colmap_runner=fake_colmap,
    )

    assert result.job_root == tmp_path / "jobs" / "job_full_001"
    assert result.capture_root == tmp_path / "captures" / "capture_full_001"
    assert result.pose_report_path.exists()
    assert result.full_report_path.exists()
    pose_report = json.loads(result.pose_report_path.read_text(encoding="utf-8"))
    full_report = json.loads(result.full_report_path.read_text(encoding="utf-8"))
    assert pose_report["registered_images"] == 2
    assert "pose_rotation_jump_detected" in pose_report["warnings"]
    assert full_report["colmap"]["best_model"] == "0"
    assert full_report["pose_comparison"]["registered_images"] == 2
    assert len(read_jsonl(result.job_root / "capture" / "selected_frames.jsonl")) == 2
