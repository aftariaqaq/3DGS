from pathlib import Path

from fastapi.testclient import TestClient

from app.main import app
from app.models import JobStatus
from app.services import (
    colmap_metrics_reader,
    console_reader,
    job_store,
    log_reader,
    metrics_reader,
    storage,
)


def configure_tmp_storage(monkeypatch, tmp_path: Path) -> None:
    monkeypatch.setattr(storage, "JOBS_DIR", tmp_path / "jobs")
    monkeypatch.setattr(storage, "SCENES_DIR", tmp_path / "scenes")
    monkeypatch.setattr(job_store.storage, "JOBS_DIR", tmp_path / "jobs")
    monkeypatch.setattr(metrics_reader.storage, "JOBS_DIR", tmp_path / "jobs")
    monkeypatch.setattr(colmap_metrics_reader.storage, "JOBS_DIR", tmp_path / "jobs")
    monkeypatch.setattr(console_reader.storage, "JOBS_DIR", tmp_path / "jobs")
    monkeypatch.setattr(log_reader.storage, "JOBS_DIR", tmp_path / "jobs")


def test_console_endpoint_returns_unified_job_payload(monkeypatch, tmp_path):
    configure_tmp_storage(monkeypatch, tmp_path)
    storage.ensure_job_dirs("job_001")
    job_store.create_job("job_001", fps=8, max_frames=1200, iterations=15000)
    job_store.update_status("job_001", JobStatus.COLMAP_FEATURES, stage="COLMAP feature extraction")
    (storage.job_logs_dir("job_001") / "colmap_features.log").write_text("Processed file [1/2]\n", encoding="utf-8")

    response = TestClient(app).get("/api/jobs/job_001/console")

    assert response.status_code == 200
    payload = response.json()
    assert payload["job"]["id"] == "job_001"
    assert payload["job"]["fps"] == 8
    assert payload["pipeline"][2] == {"key": "features", "label": "特征提取", "state": "running"}
    assert payload["colmap"]["feature_progress"] == {"current": 1, "total": 2, "percent": 50}


def test_console_view_is_self_contained_and_polling_unified_endpoints():
    response = TestClient(app).get("/jobs/job_001/console")

    assert response.status_code == 200
    assert "3D重建统一控制台" in response.text
    assert "/api/jobs/job_001/console" in response.text
    assert "/api/jobs/job_001/logs" in response.text
    assert "/api/system/gpu" in response.text
    assert "cdn.tailwindcss.com" not in response.text
    assert "fonts.googleapis.com" not in response.text


def test_log_endpoint_returns_stage_log(monkeypatch, tmp_path):
    configure_tmp_storage(monkeypatch, tmp_path)
    storage.ensure_job_dirs("job_001")
    (storage.job_logs_dir("job_001") / "colmap_features.log").write_text("Processed file [3/10]\n", encoding="utf-8")

    response = TestClient(app).get("/api/jobs/job_001/logs?stage=colmap_features")

    assert response.status_code == 200
    assert response.json()["stage"] == "colmap_features"
    assert response.json()["text"] == "Processed file [3/10]\n"


def test_log_endpoint_rejects_unknown_stage(monkeypatch, tmp_path):
    configure_tmp_storage(monkeypatch, tmp_path)
    storage.ensure_job_dirs("job_001")

    response = TestClient(app).get("/api/jobs/job_001/logs?stage=../../job.json")

    assert response.status_code == 400


def test_gpu_endpoint_returns_stable_payload_when_nvidia_smi_is_missing(monkeypatch):
    def raise_missing(*args, **kwargs):
        raise FileNotFoundError("nvidia-smi")

    from app.services import gpu_reader

    monkeypatch.setattr(gpu_reader.subprocess, "run", raise_missing)

    response = TestClient(app).get("/api/system/gpu")

    assert response.status_code == 200
    assert response.json() == {"available": False, "gpus": [], "error": "nvidia-smi"}
