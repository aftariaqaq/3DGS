from packages.colmap_pose.reader import read_images_text
from packages.colmap_pose.metrics import rotation_degrees_between


def test_read_images_text_parses_colmap_pose_records(tmp_path):
    images_txt = tmp_path / "images.txt"
    images_txt.write_text(
        "\n".join(
            [
                "# Image list",
                "1 1 0 0 0 0 0 0 1 frame_000000.jpg",
                "",
                "2 0.7071068 0 0 0.7071068 1 2 3 1 frame_000050.jpg",
                "",
            ]
        ),
        encoding="utf-8",
    )

    poses = read_images_text(images_txt)

    assert [pose.image_name for pose in poses] == ["frame_000000.jpg", "frame_000050.jpg"]
    assert poses[1].tvec == (1.0, 2.0, 3.0)
    assert round(rotation_degrees_between(poses[0], poses[1]), 1) == 90.0
