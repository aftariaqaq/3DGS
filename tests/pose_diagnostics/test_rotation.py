from packages.capture_schema.models import ImuSample
from packages.pose_diagnostics.rotation import compare_rotation_step, integrate_gyro_rotation_deg


def test_integrate_gyro_rotation_deg_uses_timestamp_deltas():
    samples = [
        ImuSample(type="gyro", timestamp_ns=0, x=0.0, y=0.0, z=1.0),
        ImuSample(type="gyro", timestamp_ns=1_000_000_000, x=0.0, y=0.0, z=1.0),
    ]

    assert integrate_gyro_rotation_deg(samples) == 57.2958


def test_compare_rotation_step_marks_colmap_jump_when_gyro_is_stable():
    result = compare_rotation_step(
        frame_a="frame_000010.jpg",
        frame_b="frame_000011.jpg",
        dt_s=0.033,
        colmap_rotation_deg=12.0,
        gyro_integrated_rotation_deg=0.4,
    )

    assert result["rotation_ratio"] == 30.0
    assert "pose_rotation_jump" in result["flags"]


def test_compare_rotation_step_marks_colmap_stuck_when_gyro_moves():
    result = compare_rotation_step(
        frame_a="frame_000020.jpg",
        frame_b="frame_000021.jpg",
        dt_s=0.033,
        colmap_rotation_deg=0.2,
        gyro_integrated_rotation_deg=8.0,
    )

    assert "pose_rotation_stuck" in result["flags"]
