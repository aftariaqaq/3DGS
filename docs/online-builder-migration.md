# Online Builder Migration Package

Use this package on a server that can download from Docker, Ubuntu mirrors, PyPI mirrors, PyTorch wheels, GitHub, and NVIDIA CUDA package sources. The output is the offline Docker archive used by the GPU server.

## What This Package Contains

- Project source code.
- Dockerfiles.
- Server run scripts.
- Runtime validation scripts.
- Android capture app source.
- Tests and docs.

It intentionally does not include:

- `artifacts/`
- `data/`
- `test_video/`
- Docker image tar files.
- Android build outputs.

## Build On The Online Server

Unpack under `/data/3dgs/repo`:

```bash
mkdir -p /data/3dgs
tar -xzf 3dgs-online-builder-source-*.tar.gz -C /data/3dgs
mv /data/3dgs/3DGS /data/3dgs/repo
cd /data/3dgs/repo
```

Build and save the offline runtime image:

```bash
bash scripts/server/build_runtime_image_online.sh
```

Default output:

```text
/data/3dgs/3dgs-runtime-rtx5090.tar
/data/3dgs/3dgs-runtime-rtx5090.tar.sha256
```

The script uses mirror defaults that worked on the RTX 5090 server. It preserves
host proxy variables and passes them into `docker build`, because some corporate
networks require the proxy for Docker, GitHub, and Python downloads:

```text
UBUNTU_MIRROR=http://mirrors.aliyun.com/ubuntu
PIP_INDEX_URL=http://mirrors.aliyun.com/pypi/simple
PIP_TRUSTED_HOST=mirrors.aliyun.com mirror.nju.edu.cn mirror.sjtu.edu.cn download.pytorch.org pypi.org files.pythonhosted.org github.com release-assets.githubusercontent.com
TORCH_INDEX_URL=http://mirror.nju.edu.cn/pytorch/whl/cu128
```

Override them only if the online server has a faster local mirror:

```bash
UBUNTU_MIRROR=http://your-ubuntu-mirror.example/ubuntu \
PIP_INDEX_URL=http://your-pypi-mirror.example/simple \
PIP_TRUSTED_HOST="your-pypi-mirror.example mirror.nju.edu.cn" \
TORCH_INDEX_URL=http://your-pytorch-mirror.example/whl/cu128 \
bash scripts/server/build_runtime_image_online.sh
```

If the server is behind a TLS-inspecting corporate proxy, prefer HTTP mirrors for
Ubuntu, PyPI, and PyTorch wheels. The build Dockerfile temporarily trusts the
configured package hosts during dependency installation, then removes the build
time pip and git trust configuration from the final image.

## Move To Offline GPU Server

Copy the generated files to the target offline server:

```text
/data/3dgs/3dgs-runtime-rtx5090.tar
/data/3dgs/3dgs-runtime-rtx5090.tar.sha256
```

Then on the offline server:

```bash
cd /data/3dgs
sha256sum -c 3dgs-runtime-rtx5090.tar.sha256
docker load -i 3dgs-runtime-rtx5090.tar
```

After loading, use `docs/offline-rtx5090-runbook.md` for API, training, metrics, COLMAP monitoring, and viewer validation.
