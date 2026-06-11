from packages.capture_schema.models import FrameTimestamp, ImuSample
from packages.colmap_pose.reader import ColmapImagePose
from packages.pose_diagnostics.compare_colmap_imu import compare_colmap_poses_with_imu


def test_compare_colmap_poses_with_imu_flags_pose_jump():
    poses = [
        ColmapImagePose(image_id=1, image_name="frame_000000.jpg", qvec=(1.0, 0.0, 0.0, 0.0), tvec=(0.0, 0.0, 0.0), camera_id=1),
        ColmapImagePose(image_id=2, image_name="frame_000001.jpg", qvec=(0.7071068, 0.0, 0.0, 0.7071068), tvec=(0.0, 0.0, 0.0), camera_id=1),
    ]
    selected_frames = [
        {"frame_index": 0, "timestamp_ns": 1_000_000, "image": "images/frame_000000.jpg"},
        {"frame_index": 1, "timestamp_ns": 51_000_000, "image": "images/frame_000001.jpg"},
    ]
    frames = [
        FrameTimestamp(frame_index=0, pts_us=0, sensor_timestamp_ns=1_000_000),
        FrameTimestamp(frame_index=1, pts_us=50_000, sensor_timestamp_ns=51_000_000),
    ]
    imu_samples = [
        ImuSample(type="gyro", timestamp_ns=1_000_000, x=0.0, y=0.0, z=0.01),
        ImuSample(type="gyro", timestamp_ns=51_000_000, x=0.0, y=0.0, z=0.01),
    ]

    report = compare_colmap_poses_with_imu(poses, selected_frames, frames, imu_samples)

    assert report["registered_images"] == 2
    assert report["selected_images"] == 2
    assert report["segments"][0]["frame_a"] == "frame_000000.jpg"
    assert "pose_rotation_jump" in report["segments"][0]["flags"]
    assert "pose_rotation_jump_detected" in report["warnings"]
