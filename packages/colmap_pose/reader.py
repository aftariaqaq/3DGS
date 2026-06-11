from __future__ import annotations

from dataclasses import dataclass
from pathlib import Path


@dataclass(frozen=True, slots=True)
class ColmapImagePose:
    image_id: int
    image_name: str
    qvec: tuple[float, float, float, float]
    tvec: tuple[float, float, float]
    camera_id: int


def read_images_text(path: Path) -> list[ColmapImagePose]:
    poses: list[ColmapImagePose] = []
    lines = Path(path).read_text(encoding="utf-8", errors="replace").splitlines()
    for line in lines:
        stripped = line.strip()
        if not stripped or stripped.startswith("#"):
            continue
        parts = stripped.split()
        if len(parts) < 10:
            continue
        try:
            image_id = int(parts[0])
            qvec = tuple(float(value) for value in parts[1:5])
            tvec = tuple(float(value) for value in parts[5:8])
            camera_id = int(parts[8])
        except ValueError:
            continue
        image_name = " ".join(parts[9:])
        poses.append(
            ColmapImagePose(
                image_id=image_id,
                image_name=image_name,
                qvec=qvec,  # type: ignore[arg-type]
                tvec=tvec,  # type: ignore[arg-type]
                camera_id=camera_id,
            )
        )
    return poses
