param(
    [Parameter(Mandatory = $true)][string]$CapturePath,
    [Parameter(Mandatory = $true)][string]$JobId,
    [int]$MaxFrames = 700,
    [int64]$MinTimeDistanceNs = 100000000,
    [string]$CapturesRoot = "data\captures",
    [string]$JobsRoot = "data\jobs",
    [string]$ColmapCmd = "colmap",
    [ValidateSet(0, 1)][int]$ColmapUseGpu = 1
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

$repoRoot = Resolve-Path (Join-Path $PSScriptRoot "..\..")
$env:PYTHONPATH = $repoRoot

python -m packages.pipeline process-capture-full `
    $CapturePath `
    --captures-root (Join-Path $repoRoot $CapturesRoot) `
    --jobs-root (Join-Path $repoRoot $JobsRoot) `
    --job-id $JobId `
    --max-frames $MaxFrames `
    --min-time-distance-ns $MinTimeDistanceNs `
    --colmap-cmd $ColmapCmd `
    --colmap-use-gpu $ColmapUseGpu
