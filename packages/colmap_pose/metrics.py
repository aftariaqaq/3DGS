from __future__ import annotations

import math

from packages.colmap_pose.reader import ColmapImagePose


def _normalize(qvec: tuple[float, float, float, float]) -> tuple[float, float, float, float]:
    norm = math.sqrt(sum(value * value for value in qvec))
    if norm <= 0:
        return (1.0, 0.0, 0.0, 0.0)
    return tuple(value / norm for value in qvec)  # type: ignore[return-value]


def rotation_degrees_between(a: ColmapImagePose, b: ColmapImagePose) -> float:
    qa = _normalize(a.qvec)
    qb = _normalize(b.qvec)
    dot = abs(sum(left * right for left, right in zip(qa, qb)))
    dot = max(-1.0, min(1.0, dot))
    return math.degrees(2.0 * math.acos(dot))


def translation_distance(a: ColmapImagePose, b: ColmapImagePose) -> float:
    return math.sqrt(sum((left - right) ** 2 for left, right in zip(a.tvec, b.tvec)))
