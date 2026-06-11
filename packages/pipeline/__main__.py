from __future__ import annotations

import argparse
from pathlib import Path

from packages.pipeline.capture_to_job import create_job_from_capture
from packages.pipeline.full_capture import process_capture_full
from packages.pipeline.prepare_capture import prepare_and_create_job, prepare_capture_for_selection, process_video_to_job


def main() -> None:
    parser = argparse.ArgumentParser(prog="python -m packages.pipeline")
    subparsers = parser.add_subparsers(dest="command", required=True)

    import_parser = subparsers.add_parser("import-capture")
    import_parser.add_argument("capture_root", type=Path)
    import_parser.add_argument("--jobs-root", type=Path, default=Path("data/jobs"))
    import_parser.add_argument("--job-id", required=True)
    import_parser.add_argument("--max-frames", type=int, default=700)

    prepare_parser = subparsers.add_parser("prepare-capture")
    prepare_parser.add_argument("capture_root", type=Path)
    prepare_parser.add_argument("--max-frames", type=int, default=700)

    process_parser = subparsers.add_parser("process-capture")
    process_parser.add_argument("capture_root", type=Path)
    process_parser.add_argument("--jobs-root", type=Path, default=Path("data/jobs"))
    process_parser.add_argument("--job-id", required=True)
    process_parser.add_argument("--max-frames", type=int, default=700)

    video_parser = subparsers.add_parser("process-video")
    video_parser.add_argument("video_path", type=Path)
    video_parser.add_argument("--captures-root", type=Path, default=Path("data/captures"))
    video_parser.add_argument("--jobs-root", type=Path, default=Path("data/jobs"))
    video_parser.add_argument("--job-id", required=True)
    video_parser.add_argument("--fps", type=int, default=30)
    video_parser.add_argument("--max-frames", type=int, default=700)
    video_parser.add_argument("--no-sensors", action="store_true", required=True)

    full_parser = subparsers.add_parser("process-capture-full")
    full_parser.add_argument("bundle_path", type=Path)
    full_parser.add_argument("--captures-root", type=Path, default=Path("data/captures"))
    full_parser.add_argument("--jobs-root", type=Path, default=Path("data/jobs"))
    full_parser.add_argument("--job-id", required=True)
    full_parser.add_argument("--max-frames", type=int, default=700)
    full_parser.add_argument("--min-time-distance-ns", type=int, default=100_000_000)
    full_parser.add_argument("--colmap-cmd", default="colmap")
    full_parser.add_argument("--colmap-use-gpu", type=int, choices=[0, 1], default=1)

    args = parser.parse_args()
    if args.command == "import-capture":
        job_root = create_job_from_capture(args.capture_root, args.jobs_root, args.job_id, args.max_frames)
        print(f"created job: {job_root}")
        print(f"report: {job_root / 'capture' / 'import_report.json'}")
    elif args.command == "prepare-capture":
        normalized_dir = prepare_capture_for_selection(args.capture_root, max_frames=args.max_frames)
        print(f"prepared capture: {normalized_dir}")
    elif args.command == "process-capture":
        job_root = prepare_and_create_job(
            args.capture_root,
            args.jobs_root,
            job_id=args.job_id,
            max_frames=args.max_frames,
        )
        print(f"created job: {job_root}")
        print(f"report: {job_root / 'capture' / 'import_report.json'}")
    elif args.command == "process-video":
        job_root = process_video_to_job(
            args.video_path,
            args.captures_root,
            args.jobs_root,
            job_id=args.job_id,
            fps=args.fps,
            max_frames=args.max_frames,
        )
        print(f"created job: {job_root}")
        print(f"report: {job_root / 'capture' / 'import_report.json'}")
    elif args.command == "process-capture-full":
        result = process_capture_full(
            args.bundle_path,
            args.captures_root,
            args.jobs_root,
            job_id=args.job_id,
            max_frames=args.max_frames,
            min_time_distance_ns=args.min_time_distance_ns,
            colmap_cmd=args.colmap_cmd,
            colmap_use_gpu=bool(args.colmap_use_gpu),
        )
        print(f"capture: {result.capture_root}")
        print(f"job: {result.job_root}")
        print(f"best colmap model: {result.best_model_dir}")
        print(f"capture report: {result.capture_report_path}")
        print(f"pose report: {result.pose_report_path}")
        print(f"full report: {result.full_report_path}")


if __name__ == "__main__":
    main()
