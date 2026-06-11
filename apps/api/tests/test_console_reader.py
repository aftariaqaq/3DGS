import json
from pathlib import Path

from app.models import JobStatus
from app.services import colmap_metrics_reader, console_reader, job_store, metrics_reader, storage


def configure_tmp_storage(monkeypatch, tmp_path: Path) -> None:
    monkeypatch.setattr(storage, "JOBS_DIR", tmp_path / "jobs")
    monkeypatch.setattr(storage, "SCENES_DIR", tmp_path / "scenes")
    monkeypatch.setattr(job_store.storage, "JOBS_DIR", tmp_path / "jobs")
    monkeypatch.setattr(metrics_reader.storage, "JOBS_DIR", tmp_path / "jobs")
    monkeypatch.setattr(colmap_metrics_reader.storage, "JOBS_DIR", tmp_path / "jobs")
    monkeypatch.setattr(console_reader.storage, "JOBS_DIR", tmp_path / "jobs")
    monkeypatch.setattr(console_reader.storage, "SCENES_DIR", tmp_path / "scenes")


def test_console_reader_combines_pipeline_stage_metrics(monkeypatch, tmp_path):
    configure_tmp_storage(monkeypatch, tmp_path)
    storage.ensure_job_dirs("job_001")
    job_store.create_job("job_001", fps=8, max_frames=1200, iterations=15000)
    job_store.update_status("job_001", JobStatus.TRAINING_SPLAT, stage="Splatfacto training")

    capture_root = tmp_path / "captures" / "video_job_001"
    raw_dir = capture_root / "raw"
    normalized_dir = capture_root / "normalized"
    frames_dir = normalized_dir / "frames"
    raw_dir.mkdir(parents=True)
    frames_dir.mkdir(parents=True)
    (raw_dir / "metadata.json").write_text(
        json.dumps({"video_width": 2160, "video_height": 3840, "actual_video_duration_us": 120_000_000}),
        encoding="utf-8",
    )
    (raw_dir / "frame_timestamps.jsonl").write_text('{"frame_index":0}\n{"frame_index":1}\n', encoding="utf-8")
    (frames_dir / "frame_000000.jpg").write_text("image", encoding="utf-8")
    (frames_dir / "frame_000001.jpg").write_text("image", encoding="utf-8")

    capture_dir = storage.job_dir("job_001") / "capture"
    capture_dir.mkdir()
    (capture_dir / "selected_frames.jsonl").write_text(
        '{"frame_index":0,"score":0.9}\n{"frame_index":1,"score":0.8}\n',
        encoding="utf-8",
    )
    (capture_dir / "frame_scores.jsonl").write_text(
        '{"frame_index":0,"selected":true,"blur":10,"exposure":0.5,"texture":0.8,"duplicate":0.1}\n'
        '{"frame_index":1,"selected":true,"blur":11,"exposure":0.6,"texture":0.7,"duplicate":0.2}\n',
        encoding="utf-8",
    )
    (storage.job_images_dir("job_001") / "frame_000000.jpg").write_text("image", encoding="utf-8")
    (storage.job_images_dir("job_001") / "frame_000001.jpg").write_text("image", encoding="utf-8")
    (storage.job_logs_dir("job_001") / "colmap_features.log").write_text(
        "Processed file [2/2]\nFeatures:        100 (SIFT)\nFeatures:        200 (SIFT)\n",
        encoding="utf-8",
    )
    (storage.job_logs_dir("job_001") / "colmap_mapping.log").write_text(
        "Registering image #1 (num_reg_frames=2)\n=> Image sees 50 / 70 points\nPoints: 1234\n",
        encoding="utf-8",
    )
    (storage.job_logs_dir("job_001") / "splatfacto-metrics.jsonl").write_text(
        '{"step":100,"loss":0.5,"progress":10}\n{"step":200,"loss":0.25,"progress":20}\n',
        encoding="utf-8",
    )
    (storage.job_splatfacto_export_dir("job_001") / "splat.ply").write_text("ply", encoding="utf-8")

    payload = console_reader.read_console("job_001")

    assert payload["job"]["status"] == "TRAINING_SPLAT"
    assert payload["video"]["candidate_frames"] == 2
    assert payload["selection"]["selected_frames"] == 2
    assert payload["colmap"]["feature_progress"]["percent"] == 100
    assert payload["colmap"]["average_features"] == 150
    assert payload["colmap"]["registered_images"] == 2
    assert payload["colmap"]["sparse_points"] == 1234
    assert payload["training"]["latest_loss"] == 0.25
    assert payload["training"]["loss_trend"] == "decreasing"
    assert payload["export"]["ply_exists"] is True
    assert payload["export"]["viewer_url"] is None
    assert payload["export"]["fallback_viewer_url"] is None
    assert any(stage["key"] == "training" and stage["state"] == "running" for stage in payload["pipeline"])
