param(
    [string]$ImageName = "3dgs-runtime:rtx5090",
    [string]$TarPath = "artifacts\3dgs-runtime-rtx5090.tar",
    [string]$UbuntuMirror = "http://mirrors.aliyun.com/ubuntu",
    [string]$PipIndexUrl = "http://mirrors.aliyun.com/pypi/simple",
    [string]$PipTrustedHost = "mirrors.aliyun.com mirror.nju.edu.cn mirror.sjtu.edu.cn download.pytorch.org pypi.org files.pythonhosted.org github.com release-assets.githubusercontent.com",
    [string]$TorchIndexUrl = "http://mirror.nju.edu.cn/pytorch/whl/cu128",
    [string]$ColmapRepository = "https://github.com/colmap/colmap.git",
    [switch]$NoSave
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

$repoRoot = Resolve-Path (Join-Path $PSScriptRoot "..\..")
$dockerfile = Join-Path $repoRoot "docker\nerfstudio-splatfacto.Dockerfile"
$docker = (Get-Command "docker" -ErrorAction Stop).Source
$httpProxy = if ($env:http_proxy) { $env:http_proxy } else { $env:HTTP_PROXY }
$httpsProxy = if ($env:https_proxy) { $env:https_proxy } else { $env:HTTPS_PROXY }

& $docker build `
    --build-arg "UBUNTU_MIRROR=$UbuntuMirror" `
    --build-arg "PIP_INDEX_URL=$PipIndexUrl" `
    --build-arg "PIP_TRUSTED_HOST=$PipTrustedHost" `
    --build-arg "TORCH_INDEX_URL=$TorchIndexUrl" `
    --build-arg "COLMAP_REPOSITORY=$ColmapRepository" `
    --build-arg "HTTP_PROXY=$httpProxy" `
    --build-arg "HTTPS_PROXY=$httpsProxy" `
    --build-arg "http_proxy=$httpProxy" `
    --build-arg "https_proxy=$httpsProxy" `
    -f $dockerfile `
    -t $ImageName `
    $repoRoot
if ($LASTEXITCODE -ne 0) {
    throw "Docker build failed with exit code $LASTEXITCODE"
}

if (!$NoSave) {
    $resolvedTarPath = Join-Path $repoRoot $TarPath
    New-Item -ItemType Directory -Force -Path (Split-Path $resolvedTarPath -Parent) | Out-Null
    if (Test-Path $resolvedTarPath) {
        Remove-Item -LiteralPath $resolvedTarPath -Force
    }
    & $docker save -o $resolvedTarPath $ImageName
    if ($LASTEXITCODE -ne 0) {
        throw "Docker save failed with exit code $LASTEXITCODE"
    }
    Write-Host "Runtime image archive created:"
    Write-Host $resolvedTarPath
}
