from __future__ import annotations

import json
import shutil
import subprocess
from collections.abc import Callable
from dataclasses import dataclass
from pathlib import Path

from packages.capture_diagnostics.report import write_capture_diagnostics_report
from packages.capture_schema.importer import import_capture_bundle
from packages.capture_schema.jsonl import read_jsonl
from packages.capture_schema.models import FrameTimestamp, ImuSample
from packages.colmap_pose.reader import read_images_text
from packages.pipeline.capture_to_job import create_job_from_capture
from packages.pipeline.prepare_capture import FrameExtractor, prepare_capture_for_selection
from packages.pose_diagnostics.compare_colmap_imu import compare_colmap_poses_with_imu

ColmapRunner = Callable[[Path], Path]


@dataclass(frozen=True, slots=True)
class FullCaptureResult:
    capture_root: Path
    job_root: Path
    best_model_dir: Path
    capture_report_path: Path
    pose_report_path: Path
    full_report_path: Path


def _run(args: list[str], log_path: Path | None = None) -> None:
    if log_path is None:
        subprocess.run(args, check=True)
        return
    log_path.parent.mkdir(parents=True, exist_ok=True)
    with log_path.open("w", encoding="utf-8", newline="\n") as handle:
        handle.write(f"COMMAND: {' '.join(args)}\n")
        subprocess.run(args, check=True, stdout=handle, stderr=subprocess.STDOUT, text=True)


def _supports_colmap_option(colmap_cmd: str, command: str, option: str) -> bool:
    try:
        result = subprocess.run(
            [colmap_cmd, command, "-h"],
            check=True,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
        )
    except subprocess.CalledProcessError:
        return False
    return option in result.stdout


def _feature_max_image_size_args(colmap_cmd: str) -> list[str]:
    if _supports_colmap_option(colmap_cmd, "feature_extractor", "--FeatureExtraction.max_image_size"):
        return ["--FeatureExtraction.max_image_size", "2400"]
    return ["--SiftExtraction.max_image_size", "2400"]


def _mapper_args(
    colmap_cmd: str,
    *,
    database_path: Path,
    images_dir: Path,
    sparse_dir: Path,
    relaxed: bool = False,
) -> list[str]:
    args = [
        colmap_cmd,
        "mapper",
        "--database_path",
        str(database_path),
        "--image_path",
        str(images_dir),
        "--output_path",
        str(sparse_dir),
        "--Mapper.ba_global_max_num_iterations",
        "30",
        "--Mapper.ba_global_function_tolerance",
        "1e-5",
    ]
    if relaxed:
        args.extend(
            [
                "--Mapper.init_min_num_inliers",
                "30",
                "--Mapper.init_min_tri_angle",
                "2",
                "--Mapper.init_num_trials",
                "1000",
                "--Mapper.min_num_matches",
                "8",
                "--Mapper.abs_pose_min_num_inliers",
                "15",
                "--Mapper.ba_refine_focal_length",
                "0",
                "--Mapper.ba_refine_extra_params",
                "0",
            ]
        )
    return args


def _read_bin_count(path: Path) -> int:
    if not path.exists():
        return 0
    data = path.read_bytes()[:8]
    if len(data) < 8:
        return 0
    return int.from_bytes(data, "little", signed=False)


def _read_images_text_count(path: Path) -> int:
    if not path.exists():
        return 0
    lines = [line for line in path.read_text(encoding="utf-8", errors="replace").splitlines() if line and not line.startswith("#")]
    return (len(lines) + 1) // 2


def _read_points_text_count(path: Path) -> int:
    if not path.exists():
        return 0
    return sum(1 for line in path.read_text(encoding="utf-8", errors="replace").splitlines() if line and not line.startswith("#"))


def _model_score(model_dir: Path) -> tuple[int, int, int]:
    registered = _read_bin_count(model_dir / "images.bin") or _read_images_text_count(model_dir / "images.txt")
    points = _read_bin_count(model_dir / "points3D.bin") or _read_points_text_count(model_dir / "points3D.txt")
    try:
        model_number = int(model_dir.name)
    except ValueError:
        model_number = 10**9
    return registered, points, -model_number


def select_best_sparse_model(job_root: Path) -> Path:
    sparse_root = job_root / "colmap" / "sparse"
    models = [path for path in sparse_root.iterdir() if path.is_dir()] if sparse_root.exists() else []
    if not models:
        raise RuntimeError(f"COLMAP sparse output not found under {sparse_root}")
    return max(models, key=_model_score)


def default_colmap_runner(job_root: Path, *, colmap_cmd: str = "colmap", use_gpu: bool = True) -> Path:
    colmap_dir = job_root / "colmap"
    images_dir = job_root / "images"
    logs_dir = job_root / "logs"
    sparse_dir = colmap_dir / "sparse"
    sparse_dir.mkdir(parents=True, exist_ok=True)
    database_path = colmap_dir / "database.db"

    _run(
        [
            colmap_cmd,
            "feature_extractor",
            "--database_path",
            str(database_path),
            "--image_path",
            str(images_dir),
            "--ImageReader.camera_model",
            "SIMPLE_RADIAL",
            "--ImageReader.single_camera",
            "1",
            "--FeatureExtraction.use_gpu",
            "1" if use_gpu else "0",
            "--FeatureExtraction.gpu_index",
            "0",
        ]
        + _feature_max_image_size_args(colmap_cmd),
        logs_dir / "colmap_features.log",
    )
    _run(
        [
            colmap_cmd,
            "sequential_matcher",
            "--database_path",
            str(database_path),
            "--FeatureMatching.use_gpu",
            "1" if use_gpu else "0",
            "--FeatureMatching.gpu_index",
            "0",
            "--SequentialMatching.overlap",
            "20",
            "--SequentialMatching.quadratic_overlap",
            "1",
        ],
        logs_dir / "colmap_matching.log",
    )
    try:
        _run(
            _mapper_args(colmap_cmd, database_path=database_path, images_dir=images_dir, sparse_dir=sparse_dir),
            logs_dir / "colmap_mapping.log",
        )
    except subprocess.CalledProcessError:
        _run(
            [
                colmap_cmd,
                "exhaustive_matcher",
                "--database_path",
                str(database_path),
                "--FeatureMatching.use_gpu",
                "1" if use_gpu else "0",
                "--FeatureMatching.gpu_index",
                "0",
            ],
            logs_dir / "colmap_exhaustive_matching_fallback.log",
        )
        if sparse_dir.exists():
            shutil.rmtree(sparse_dir)
        sparse_dir.mkdir(parents=True, exist_ok=True)
        _run(
            _mapper_args(
                colmap_cmd,
                database_path=database_path,
                images_dir=images_dir,
                sparse_dir=sparse_dir,
                relaxed=True,
            ),
            logs_dir / "colmap_mapping_relaxed_fallback.log",
        )
    return select_best_sparse_model(job_root)


def _ensure_images_txt(model_dir: Path, output_dir: Path, *, colmap_cmd: str = "colmap") -> Path:
    if (model_dir / "images.txt").exists():
        return model_dir / "images.txt"
    output_dir.mkdir(parents=True, exist_ok=True)
    _run(
        [
            colmap_cmd,
            "model_converter",
            "--input_path",
            str(model_dir),
            "--output_path",
            str(output_dir),
            "--output_type",
            "TXT",
        ],
        output_dir.parent / "colmap_model_converter.log",
    )
    images_txt = output_dir / "images.txt"
    if not images_txt.exists():
        raise RuntimeError(f"COLMAP model converter did not create {images_txt}")
    return images_txt


def _coerce_frames(records: list[dict]) -> list[FrameTimestamp]:
    return [FrameTimestamp(**record) for record in records]


def _coerce_imu(records: list[dict]) -> list[ImuSample]:
    return [ImuSample(**record) for record in records]


def _write_json(path: Path, payload: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(payload, indent=2, ensure_ascii=True, sort_keys=True), encoding="utf-8")


def _copy_report_to_job(capture_root: Path, job_root: Path) -> Path:
    source = capture_root / "reports" / "diagnostics_report.json"
    destination = job_root / "capture" / "diagnostics_report.json"
    if source.exists():
        shutil.copy2(source, destination)
    return destination


def process_capture_full(
    bundle_path: Path,
    captures_root: Path,
    jobs_root: Path,
    *,
    job_id: str,
    max_frames: int,
    min_time_distance_ns: int = 100_000_000,
    frame_extractor: FrameExtractor | None = None,
    colmap_runner: ColmapRunner | None = None,
    colmap_cmd: str = "colmap",
    colmap_use_gpu: bool = True,
) -> FullCaptureResult:
    import_report = import_capture_bundle(Path(bundle_path), Path(captures_root))
    capture_root = Path(import_report.capture_root)
    normalized_dir = prepare_capture_for_selection(
        capture_root,
        max_frames=max_frames,
        min_time_distance_ns=min_time_distance_ns,
        frame_extractor=frame_extractor,
    )
    capture_report_path = capture_root / "reports" / "diagnostics_report.json"
    capture_report = write_capture_diagnostics_report(
        capture_root / "raw",
        capture_report_path,
        normalized_dir=normalized_dir,
    )
    job_root = create_job_from_capture(capture_root, Path(jobs_root), job_id=job_id, max_frames=max_frames)
    _copy_report_to_job(capture_root, job_root)

    runner = colmap_runner or (
        lambda root: default_colmap_runner(root, colmap_cmd=colmap_cmd, use_gpu=colmap_use_gpu)
    )
    best_model_dir = runner(job_root)
    if not best_model_dir.exists():
        raise RuntimeError(f"COLMAP runner returned missing model directory: {best_model_dir}")

    images_txt = _ensure_images_txt(best_model_dir, job_root / "capture" / "colmap_text", colmap_cmd=colmap_cmd)
    poses = read_images_text(images_txt)
    selected_frames = read_jsonl(job_root / "capture" / "selected_frames.jsonl")
    frames = _coerce_frames(read_jsonl(capture_root / "raw" / "frame_timestamps.jsonl"))
    imu_samples = _coerce_imu(read_jsonl(capture_root / "raw" / "imu_samples.jsonl"))
    pose_report = compare_colmap_poses_with_imu(poses, selected_frames, frames, imu_samples)
    pose_report["best_model"] = best_model_dir.name
    pose_report_path = job_root / "capture" / "pose_comparison_report.json"
    _write_json(pose_report_path, pose_report)

    full_report = {
        "capture": capture_report,
        "colmap": {
            "best_model": best_model_dir.name,
            "best_model_path": str(best_model_dir),
            "registered_images": pose_report["registered_images"],
            "selected_images": pose_report["selected_images"],
            "registration_rate": pose_report["registration_rate"],
        },
        "pose_comparison": pose_report,
        "warnings": sorted(set(capture_report.get("warnings", []) + pose_report.get("warnings", []))),
    }
    full_report_path = job_root / "capture" / "full_diagnostics_report.json"
    _write_json(full_report_path, full_report)

    return FullCaptureResult(
        capture_root=capture_root,
        job_root=job_root,
        best_model_dir=best_model_dir,
        capture_report_path=capture_report_path,
        pose_report_path=pose_report_path,
        full_report_path=full_report_path,
    )
