# Unified Job Console Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a single `/jobs/{job_id}/console` page that monitors every 3DGS pipeline stage from video import through viewer export.

**Architecture:** Add focused reader services for console aggregation, stage logs, and optional GPU status, then expose them through small FastAPI endpoints. Reuse the existing inline HTML route pattern, adapting the Stitch design into self-contained CSS/JS with no CDN dependencies.

**Tech Stack:** FastAPI, Python file/log readers, TensorBoard EventAccumulator, vanilla HTML/CSS/JS polling.

---

### Task 1: Console Data API

**Files:**
- Create: `apps/api/app/services/console_reader.py`
- Test: `apps/api/tests/test_console_reader.py`

- [ ] Write failing tests for job summary, extraction counts, selected frame counts, COLMAP metrics, training metrics, export info, and health badges.
- [ ] Implement `read_console(job_id)` by composing `job_store`, `metrics_reader`, `colmap_metrics_reader`, capture JSONL/file counts, export files, and scene metadata.
- [ ] Return stable keys: `job`, `pipeline`, `video`, `selection`, `colmap`, `training`, `export`, `health`.
- [ ] Run targeted tests.

### Task 2: Logs And GPU API

**Files:**
- Create: `apps/api/app/services/log_reader.py`
- Create: `apps/api/app/services/gpu_reader.py`
- Test: `apps/api/tests/test_console_routes.py`

- [ ] Write tests for safe log-stage lookup and tail truncation.
- [ ] Implement `/api/jobs/{job_id}/logs?stage=...` with allowlisted stage names.
- [ ] Implement `/api/system/gpu` using `nvidia-smi` when available and returning an empty list when unavailable.
- [ ] Run targeted route tests.

### Task 3: Unified Console Page

**Files:**
- Modify: `apps/api/app/routes/jobs.py`
- Test: `apps/api/tests/test_console_routes.py`

- [ ] Add `/api/jobs/{job_id}/console`, `/api/jobs/{job_id}/logs`, `/api/system/gpu`, and `/jobs/{job_id}/console`.
- [ ] Adapt Stitch layout into self-contained HTML/CSS/JS: no Tailwind CDN, no Google Fonts, no Material Symbols dependency.
- [ ] Poll console data every 2 seconds, logs every 3 seconds, GPU every 5 seconds.
- [ ] Preserve old `metrics-view` and `colmap-view`.
- [ ] Run API test suite.

### Task 4: Docs

**Files:**
- Modify: `docs/offline-rtx5090-runbook.md`

- [ ] Document `/jobs/test1/console` as the primary monitoring page.
- [ ] List stage parameters and recommended display forms.
- [ ] Run final tests and script syntax checks.
