package com.local3dgs.capture

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.local3dgs.capture.camera.CameraVideoRecorder
import com.local3dgs.capture.camera.CaptureSettings
import com.local3dgs.capture.camera.CaptureSettingsStore
import com.local3dgs.capture.capture.ImuCaptureSnapshot
import com.local3dgs.capture.capture.ImuCaptureSession
import com.local3dgs.capture.capture.ImuSensorRecorder
import com.local3dgs.capture.capture.LastCaptureStore
import com.local3dgs.capture.capture.RecordedVideo
import com.local3dgs.capture.export.CaptureBundleExporter
import com.local3dgs.capture.result.CaptureResultSummary
import com.local3dgs.capture.result.ResultFileStatus
import com.local3dgs.capture.ui.AspectTextureView
import com.local3dgs.capture.ui.BottomNavBar
import com.local3dgs.capture.ui.DesignTokens
import com.local3dgs.capture.ui.GhostButton
import com.local3dgs.capture.ui.MetricCard
import com.local3dgs.capture.ui.PrimaryButton
import com.local3dgs.capture.ui.RecordButton
import com.local3dgs.capture.ui.ReticleView
import com.local3dgs.capture.ui.SettingsPanel
import com.local3dgs.capture.ui.StatusChip
import com.local3dgs.capture.ui.dp
import com.local3dgs.capture.ui.roundedDrawable
import com.local3dgs.capture.telemetry.CaptureTelemetry
import java.io.File

class MainActivity : Activity() {
    private val imuSession = ImuCaptureSession()
    private val uiHandler = Handler(Looper.getMainLooper())
    private lateinit var imuRecorder: ImuSensorRecorder
    private lateinit var videoRecorder: CameraVideoRecorder
    private lateinit var settingsStore: CaptureSettingsStore
    private lateinit var lastCaptureStore: LastCaptureStore
    private lateinit var contentFrame: FrameLayout
    private lateinit var bottomNav: BottomNavBar
    private lateinit var previewView: AspectTextureView
    private lateinit var resolutionChip: StatusChip
    private lateinit var fpsChip: StatusChip
    private lateinit var stabilizationChip: StatusChip
    private lateinit var statusChip: StatusChip
    private lateinit var timestampChip: StatusChip
    private lateinit var timerText: TextView
    private lateinit var captureButton: RecordButton
    private var previewSurface: Surface? = null
    private var recordedVideo: RecordedVideo? = null
    private var restoredSnapshot: ImuCaptureSnapshot? = null
    private var currentSettings: CaptureSettings = CaptureSettings.defaults()
    private var recordingStartedNs: Long? = null
    private var selectedTab = TAB_CAPTURE
    private val captureTicker = object : Runnable {
        override fun run() {
            updateCaptureTelemetry()
            if (videoRecorder.isRecording()) {
                uiHandler.postDelayed(this, 200)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        imuRecorder = ImuSensorRecorder(this, imuSession)
        videoRecorder = CameraVideoRecorder(this)
        settingsStore = CaptureSettingsStore(this)
        lastCaptureStore = LastCaptureStore(File(cacheDir, "last_capture"))
        currentSettings = settingsStore.load()
        lastCaptureStore.load()?.let { lastCapture ->
            restoredSnapshot = lastCapture.snapshot
            recordedVideo = lastCapture.recordedVideo
        }
        setContentView(createRoot())
        showTab(TAB_CAPTURE)
    }

    override fun onResume() {
        super.onResume()
        currentSettings = settingsStore.load()
        if (::previewView.isInitialized) {
            previewView.setAspectRatio(currentSettings.width, currentSettings.height)
            previewView.surfaceTexture?.setDefaultBufferSize(currentSettings.width, currentSettings.height)
        }
    }

    override fun onStop() {
        if (imuSession.isRecording() || videoRecorder.isRecording()) {
            stopCapture()
        }
        uiHandler.removeCallbacks(captureTicker)
        super.onStop()
    }

    override fun onDestroy() {
        uiHandler.removeCallbacks(captureTicker)
        previewSurface?.release()
        previewSurface = null
        videoRecorder.release()
        super.onDestroy()
    }

    private fun createRoot(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(DesignTokens.color(DesignTokens.Colors.background))
            addView(createHeader())
            contentFrame = FrameLayout(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            }
            addView(contentFrame)
            bottomNav = BottomNavBar(this@MainActivity).apply {
                setTabs(listOf("▣\n${UiText.TAB_CAPTURE}", "☷\n${UiText.TAB_SETTINGS}", "▤\n${UiText.TAB_RESULTS}", "▦\n${UiText.TAB_DIAGNOSTICS}"))
                onTabSelected = { index -> showTab(index) }
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, dp(2), 0, 0)
                }
            }
            addView(bottomNav)
        }
    }

    private fun createHeader(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
            background = roundedDrawable(
                fillHex = "#171315",
                strokeHex = DesignTokens.Colors.outline,
                radiusDp = 0,
                context = this@MainActivity
            )
            addView(toolbarIcon("×"), LinearLayout.LayoutParams(dp(40), dp(40)))
            addView(FrameLayout(this@MainActivity), LinearLayout.LayoutParams(0, 1, 1f))
            timerText = TextView(this@MainActivity).apply {
                text = "00:00.00"
                textSize = 14f
                typeface = Typeface.MONOSPACE
                gravity = Gravity.CENTER
                setTextColor(DesignTokens.color(DesignTokens.Colors.onSurface))
                setPadding(dp(12), dp(6), dp(12), dp(6))
                background = roundedDrawable(
                    fillHex = "#CC1C1B1C",
                    strokeHex = DesignTokens.Colors.outline,
                    radiusDp = DesignTokens.Radius.buttonDp,
                    context = this@MainActivity
                )
            }
            addView(timerText, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)))
            addView(FrameLayout(this@MainActivity), LinearLayout.LayoutParams(0, 1, 1f))
            addView(toolbarIcon("☷"), LinearLayout.LayoutParams(dp(40), dp(40)))
        }
    }

    private fun toolbarIcon(label: String): TextView {
        return TextView(this).apply {
            text = label
            textSize = 28f
            gravity = Gravity.CENTER
            setTextColor(DesignTokens.color(DesignTokens.Colors.onSurface))
        }
    }

    private fun showTab(index: Int) {
        selectedTab = index
        bottomNav.select(index)
        contentFrame.removeAllViews()
        when (index) {
            TAB_CAPTURE -> contentFrame.addView(createCaptureScreen())
            TAB_SETTINGS -> contentFrame.addView(createSettingsScreen())
            TAB_RESULTS -> contentFrame.addView(createResultScreen())
            TAB_DIAGNOSTICS -> contentFrame.addView(createDiagnosticsScreen())
        }
    }

    private fun createCaptureScreen(): FrameLayout {
        return FrameLayout(this).apply {
            setBackgroundColor(DesignTokens.color(DesignTokens.Colors.background))
            previewView = AspectTextureView(this@MainActivity).apply {
                setAspectRatio(currentSettings.width, currentSettings.height)
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                        surfaceTexture.setDefaultBufferSize(currentSettings.width, currentSettings.height)
                        previewSurface = Surface(surfaceTexture).also { surface -> videoRecorder.bindPreview(surface) }
                        updateCaptureTelemetry()
                    }

                    override fun onSurfaceTextureSizeChanged(surfaceTexture: SurfaceTexture, width: Int, height: Int) = Unit

                    override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                        videoRecorder.unbindPreview()
                        previewSurface?.release()
                        previewSurface = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit
                }
            }
            addView(previewView)
            addView(createCaptureOverlay())
        }
    }

    private fun createCaptureOverlay(): View {
        return FrameLayout(this).apply {
            setPadding(dp(18), dp(16), dp(18), dp(14))
            addView(createCaptureChips(), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START))
            addView(createReticle(), FrameLayout.LayoutParams(dp(92), dp(92), Gravity.CENTER))
            addView(createCaptureBottomPanel(), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        }
    }

    private fun createCaptureBottomPanel(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(16))
            addView(createCaptureControls())
        }
    }

    private fun createCaptureChips(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                resolutionChip = StatusChip(this@MainActivity)
                fpsChip = StatusChip(this@MainActivity)
                stabilizationChip = StatusChip(this@MainActivity)
                addView(resolutionChip, chipLayoutParams())
                addView(fpsChip, chipLayoutParams())
                addView(stabilizationChip, chipLayoutParams())
            })
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                statusChip = StatusChip(this@MainActivity)
                timestampChip = StatusChip(this@MainActivity)
                addView(statusChip, chipLayoutParams())
                addView(timestampChip, chipLayoutParams())
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, dp(8), 0, 0)
            })
            post { updateCaptureTelemetry() }
        }
    }

    private fun chipLayoutParams(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(0, 0, dp(8), 0)
        }
    }

    private fun createReticle(): View {
        return ReticleView(this)
    }

    private fun createBottomCaptureActions(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            captureButton = RecordButton(this@MainActivity).apply {
                setRecording(videoRecorder.isRecording())
                contentDescription = if (videoRecorder.isRecording()) UiText.STOP_CAPTURE else UiText.START_CAPTURE
                setOnClickListener {
                    if (videoRecorder.isRecording()) stopCapture() else startCapture()
                    updateCaptureControls()
                }
            }
            addView(captureButton, LinearLayout.LayoutParams(dp(96), dp(96)))
        }
    }

    private fun createCaptureControls(): LinearLayout {
        return LinearLayout(this).apply {
            gravity = Gravity.CENTER
            addView(createBottomCaptureActions())
        }
    }

    private fun createSettingsScreen(): View {
        val settingsPanel = SettingsPanel(this, currentSettings).apply {
            onSettingsChanged = { settings -> currentSettings = settings }
        }
        return ScrollView(this).apply {
            setBackgroundColor(DesignTokens.color(DesignTokens.Colors.background))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(18), dp(20), dp(18), dp(20))
                addView(title("参数配置", "优化采集设备的性能以适应复杂的 3D 重建场景。"))
                addView(settingsPanel)
                addView(PrimaryButton(this@MainActivity).apply {
                    text = UiText.SAVE_SETTINGS
                    setOnClickListener {
                        settingsStore.save(settingsPanel.currentSettings())
                        Toast.makeText(this@MainActivity, UiText.SETTINGS_SAVED, Toast.LENGTH_SHORT).show()
                    }
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, dp(18), 0, 0)
                })
            })
        }
    }

    private fun createResultScreen(): View {
        val resultSummary = CaptureResultSummary.from(
            snapshot = activeCaptureSnapshot(),
            recordedVideo = recordedVideo,
            settings = currentSettings
        )
        return ScrollView(this).apply {
            setBackgroundColor(DesignTokens.color(DesignTokens.Colors.background))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(18), dp(20), dp(18), dp(20))
                addView(title("采集结果", if (resultSummary.hasCapture) "检查本轮采集数据，导出用于 3DGS 重建的采集包。" else "完成一次视频采集后，这里会生成可导出的重建数据包。"))
                addView(spacedResultBlock(resultStatusCard(resultSummary.hasCapture), topDp = 4))
                addView(spacedResultBlock(metricRow(
                    metric("采集时长", resultSummary.durationText, if (resultSummary.hasCapture) "视频录制时长" else "等待采集"),
                    metric("有效帧数", resultSummary.frameCountText, resultSummary.frameCountDetail)
                ), topDp = 14))
                addView(spacedResultBlock(metric("传感器样本", resultSummary.imuSampleText, "IMU · Camera2 ${resultSummary.cameraSampleText}"), topDp = 14))
                addView(spacedResultBlock(resultFileListCard(resultSummary.files), topDp = 14))
                addView(PrimaryButton(this@MainActivity).apply {
                    text = if (resultSummary.hasCapture) UiText.EXPORT_CAPTURE_BUNDLE else "导出当前传感器数据"
                    setOnClickListener { exportCaptureBundle() }
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, dp(18), 0, 0)
                })
                addView(resultActionRow(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, dp(12), 0, dp(120))
                })
            })
        }
    }

    private fun spacedResultBlock(view: View, topDp: Int): View {
        view.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(0, dp(topDp), 0, 0)
        }
        return view
    }

    private fun createDiagnosticsScreen(): View {
        val snapshot = activeCaptureSnapshot()
        val resultSummary = CaptureResultSummary.from(snapshot, recordedVideo, currentSettings)
        val videoFrames = resultSummary.videoFrameCount
        val cameraSamples = resultSummary.cameraSampleCount
        val mappedFrames = resultSummary.mappedFrameCount
        val timestampRatio = resultSummary.timestampRatio
        val warnings = diagnosticWarnings(videoFrames, cameraSamples, resultSummary.imuSampleCount)
        return ScrollView(this).apply {
            setBackgroundColor(DesignTokens.color(DesignTokens.Colors.background))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(18), dp(20), dp(18), dp(120))
                addView(title("工程诊断详情", "检查时间戳、相机元数据和 IMU 覆盖是否足够支持重建诊断。"))
                addView(spacedResultBlock(diagnosticMetricGrid(videoFrames, cameraSamples, mappedFrames, timestampRatio), topDp = 4))
                addView(spacedResultBlock(sensorIntegrityCard(resultSummary.imuSampleCount, cameraSamples, mappedFrames, resultSummary.timestampQuality), topDp = 14))
                addView(spacedResultBlock(warningListCard(warnings), topDp = 14))
            })
        }
    }

    private fun title(headline: String, subtitle: String): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@MainActivity).apply {
                text = headline
                textSize = 26f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(DesignTokens.color(DesignTokens.Colors.onSurface))
            })
            addView(TextView(this@MainActivity).apply {
                text = subtitle
                textSize = 14f
                setTextColor(DesignTokens.color(DesignTokens.Colors.onSurfaceVariant))
                setPadding(0, dp(6), 0, dp(18))
            })
        }
    }

    private fun resultStatusCard(hasCapture: Boolean): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = roundedDrawable(
                fillHex = DesignTokens.Colors.surface,
                strokeHex = DesignTokens.Colors.outline,
                context = this@MainActivity
            )
            addView(resultBadge(if (hasCapture) "✓" else "·", hasCapture))
            addView(TextView(this@MainActivity).apply {
                text = if (hasCapture) UiText.RESULT_READY else "暂无完整采集"
                textSize = 24f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(DesignTokens.color(if (recordedVideo != null) DesignTokens.Colors.success else DesignTokens.Colors.onSurface))
                setPadding(0, dp(16), 0, 0)
            })
            addView(TextView(this@MainActivity).apply {
                text = if (hasCapture) UiText.RESULT_DESCRIPTION else "可先在采集页完成录制；如果只需要调试 IMU 和时间戳，也可以直接导出当前传感器数据。"
                textSize = 15f
                gravity = Gravity.CENTER
                setTextColor(DesignTokens.color(DesignTokens.Colors.onSurfaceVariant))
                setPadding(0, dp(8), 0, 0)
                setLineSpacing(dp(3).toFloat(), 1f)
            })
        }
    }

    private fun resultBadge(text: String, success: Boolean): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 34f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(DesignTokens.color(if (success) DesignTokens.Colors.success else DesignTokens.Colors.warning))
            background = roundedDrawable(
                fillHex = if (success) "#2636D99A" else "#263C3646",
                strokeHex = if (success) "#3358F2BE" else "#55F2C94C",
                radiusDp = DesignTokens.Radius.chipDp,
                context = this@MainActivity
            )
            setPadding(0, 0, 0, dp(3))
        }.also { badge ->
            badge.layoutParams = LinearLayout.LayoutParams(dp(74), dp(74))
        }
    }

    private fun metricRow(left: View, right: View): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(0, 0, dp(8), 0)
            })
            addView(right, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(8), 0, 0, 0)
            })
        }
    }

    private fun metric(label: String, value: String, detail: String = ""): MetricCard {
        return MetricCard(this).apply {
            bind(label, value, detail)
        }
    }

    private fun diagnosticMetricGrid(videoFrames: Int, cameraSamples: Int, mappedFrames: Int, timestampRatio: Double): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(metricRow(
                metric("视频帧数", videoFrames.toString(), "frames"),
                metric("映射帧数", mappedFrames.toString(), "Camera2")
            ))
            addView(metricRow(
                metric("时间戳对齐率", "%.1f%%".format(timestampRatio), if (timestampRatio >= 95.0) "OK" else "WARN"),
                metric("相机样本", cameraSamples.toString(), "metadata samples")
            ), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, dp(14), 0, 0)
            })
        }
    }

    private fun sensorIntegrityCard(imuSamples: Int, cameraSamples: Int, mappedFrames: Int, timestampQuality: String): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = roundedDrawable(
                fillHex = DesignTokens.Colors.surface,
                strokeHex = DesignTokens.Colors.outline,
                context = this@MainActivity
            )
            addView(TextView(this@MainActivity).apply {
                text = "传感器完整性"
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(DesignTokens.color(DesignTokens.Colors.onSurface))
                setPadding(0, 0, 0, dp(10))
            })
            addView(diagnosticTableHeader())
            addView(diagnosticTableRow("◉", "主摄 (RGB)", cameraSamples, "Camera2 元数据", cameraSamples > 0))
            addView(diagnosticTableRow("◎", "IMU 惯导", imuSamples, "gyro / accel / rotation", imuSamples > 0))
            addView(diagnosticTableRow("◷", "时间戳服务", mappedFrames, timestampQuality, mappedFrames > 0))
        }
    }

    private fun diagnosticTableHeader(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(8))
            addView(tableHeaderText("组件"), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.1f))
            addView(tableHeaderText("数据流状态"), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.5f))
            addView(tableHeaderText("诊断结果"), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f))
        }
    }

    private fun tableHeaderText(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(DesignTokens.color(DesignTokens.Colors.onSurfaceVariant))
        }
    }

    private fun diagnosticTableRow(icon: String, component: String, count: Int, detail: String, ok: Boolean): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
            addView(TextView(this@MainActivity).apply {
                text = icon
                textSize = 18f
                gravity = Gravity.CENTER
                setTextColor(DesignTokens.color(DesignTokens.Colors.primarySoft))
                background = roundedDrawable(
                    fillHex = DesignTokens.Colors.surfaceHigh,
                    strokeHex = DesignTokens.Colors.outline,
                    radiusDp = DesignTokens.Radius.buttonDp,
                    context = this@MainActivity
                )
            }, LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                setMargins(0, 0, dp(10), 0)
            })
            addView(TextView(this@MainActivity).apply {
                text = component
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(DesignTokens.color(DesignTokens.Colors.onSurface))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(this@MainActivity).apply {
                text = "$count\n$detail"
                textSize = 13f
                setTextColor(DesignTokens.color(DesignTokens.Colors.onSurfaceVariant))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f))
            addView(statusPill(if (ok) "OK" else "WARN", ok))
        }
    }

    private fun statusPill(text: String, ok: Boolean): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(DesignTokens.color(if (ok) DesignTokens.Colors.primarySoft else DesignTokens.Colors.onSurface))
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = roundedDrawable(
                fillHex = if (ok) "#332D4E78" else DesignTokens.Colors.surfaceHigh,
                strokeHex = if (ok) DesignTokens.Colors.primary else DesignTokens.Colors.outlineStrong,
                radiusDp = DesignTokens.Radius.chipDp,
                context = this@MainActivity
            )
        }
    }

    private fun warningListCard(warnings: List<DiagnosticWarning>): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@MainActivity).apply {
                text = "警告列表"
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(DesignTokens.color(DesignTokens.Colors.onSurface))
                setPadding(0, 0, 0, dp(10))
            })
            warnings.forEach { warning ->
                addView(warningCard(warning), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, dp(8), 0, 0)
                })
            }
        }
    }

    private fun warningCard(warning: DiagnosticWarning): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = roundedDrawable(
                fillHex = warning.fillHex,
                strokeHex = warning.strokeHex,
                radiusDp = DesignTokens.Radius.cardDp,
                context = this@MainActivity
            )
            addView(TextView(this@MainActivity).apply {
                text = warning.icon
                textSize = 22f
                gravity = Gravity.CENTER
                setTextColor(DesignTokens.color(warning.iconHex))
            }, LinearLayout.LayoutParams(dp(42), dp(42)).apply {
                setMargins(0, 0, dp(10), 0)
            })
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(this@MainActivity).apply {
                    text = warning.title
                    textSize = 15f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(DesignTokens.color(DesignTokens.Colors.onSurface))
                })
                addView(TextView(this@MainActivity).apply {
                    text = warning.body
                    textSize = 13f
                    setTextColor(DesignTokens.color(DesignTokens.Colors.onSurfaceVariant))
                    setPadding(0, dp(5), 0, 0)
                })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun resultFileListCard(files: List<ResultFileStatus>): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = roundedDrawable(
                fillHex = DesignTokens.Colors.surface,
                strokeHex = DesignTokens.Colors.outline,
                context = this@MainActivity
            )
            addView(TextView(this@MainActivity).apply {
                text = "采集包内容"
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(DesignTokens.color(DesignTokens.Colors.onSurface))
                setPadding(0, 0, 0, dp(6))
            })
            files.forEach { file ->
                addView(resultFileRow(file))
            }
        }
    }

    private fun resultFileRow(file: ResultFileStatus): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
            addView(TextView(this@MainActivity).apply {
                text = file.icon
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(DesignTokens.color(DesignTokens.Colors.primarySoft))
                background = roundedDrawable(
                    fillHex = DesignTokens.Colors.surfaceHigh,
                    strokeHex = DesignTokens.Colors.outline,
                    radiusDp = DesignTokens.Radius.buttonDp,
                    context = this@MainActivity
                )
            }, LinearLayout.LayoutParams(dp(38), dp(38)).apply {
                setMargins(0, 0, dp(12), 0)
            })
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(this@MainActivity).apply {
                    text = file.name
                    textSize = 15f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(DesignTokens.color(DesignTokens.Colors.onSurface))
                })
                addView(TextView(this@MainActivity).apply {
                    text = file.detail
                    textSize = 12f
                    setTextColor(DesignTokens.color(DesignTokens.Colors.onSurfaceVariant))
                    setPadding(0, dp(3), 0, 0)
                })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(this@MainActivity).apply {
                text = if (file.available) "✓" else "待"
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(DesignTokens.color(if (file.available) DesignTokens.Colors.success else DesignTokens.Colors.onSurfaceVariant))
            })
        }
    }

    private fun resultActionRow(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(GhostButton(this@MainActivity).apply {
                text = "▤  查看诊断"
                setOnClickListener { showTab(TAB_DIAGNOSTICS) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(0, 0, dp(6), 0)
            })
            addView(GhostButton(this@MainActivity).apply {
                text = "↻  重新录制"
                setOnClickListener { showTab(TAB_CAPTURE) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(6), 0, 0, 0)
            })
        }
    }

    private fun startCapture() {
        if (!hasCameraPermission()) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), CAMERA_PERMISSION_REQUEST)
            Toast.makeText(this, UiText.CAMERA_PERMISSION_REQUIRED, Toast.LENGTH_SHORT).show()
            return
        }
        val recordingsDir = File(cacheDir, "recordings")
        currentSettings = settingsStore.load()
        restoredSnapshot = null
        lastCaptureStore.clear()
        recordedVideo = videoRecorder.start(recordingsDir, currentSettings)
        recordingStartedNs = SystemClock.elapsedRealtimeNanos()
        imuRecorder.start()
        uiHandler.removeCallbacks(captureTicker)
        uiHandler.post(captureTicker)
        updateCaptureControls()
        Toast.makeText(this, UiText.CAPTURE_STARTED, Toast.LENGTH_SHORT).show()
    }

    private fun stopCapture() {
        val stoppedVideo = if (videoRecorder.isRecording()) {
            videoRecorder.stop()
        } else {
            recordedVideo
        }
        if (imuSession.isRecording()) {
            imuRecorder.stop()
        }
        recordedVideo = stoppedVideo
        uiHandler.removeCallbacks(captureTicker)
        val snapshot = imuSession.snapshot()
        if (stoppedVideo != null && stoppedVideo.file.exists() && stoppedVideo.file.length() > 0) {
            restoredSnapshot = snapshot
            lastCaptureStore.save(snapshot, stoppedVideo)
        }
        updateCaptureTelemetry()
        updateCaptureControls()
        Toast.makeText(this, UiText.CAPTURE_STOPPED, Toast.LENGTH_SHORT).show()
    }

    private fun updateCaptureControls() {
        if (::captureButton.isInitialized) {
            captureButton.setRecording(videoRecorder.isRecording())
            captureButton.contentDescription = if (videoRecorder.isRecording()) UiText.STOP_CAPTURE else UiText.START_CAPTURE
        }
        if (::timerText.isInitialized) {
            timerText.text = if (videoRecorder.isRecording()) recordingTimerText() else "00:00.00"
        }
    }

    private fun recordingTimerText(): SpannableString {
        return SpannableString("● ${recordingDurationText(hundredths = true)}").apply {
            setSpan(
                ForegroundColorSpan(DesignTokens.color("#FF454A")),
                0,
                1,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
    }

    private fun updateCaptureTelemetry() {
        updateCaptureControls()
        if (
            !::resolutionChip.isInitialized ||
            !::fpsChip.isInitialized ||
            !::stabilizationChip.isInitialized ||
            !::statusChip.isInitialized ||
            !::timestampChip.isInitialized
        ) {
            return
        }
        val telemetry = CaptureTelemetry.evaluate(
            settings = currentSettings,
            isRecording = videoRecorder.isRecording(),
            nowNs = SystemClock.elapsedRealtimeNanos(),
            imuSnapshot = imuSession.snapshot(),
            cameraSamples = videoRecorder.cameraSamplesSnapshot()
        )
        resolutionChip.text = telemetry.resolutionLabel
        fpsChip.text = telemetry.fpsLabel
        stabilizationChip.text = telemetry.stabilizationLabel
        statusChip.text = telemetry.imuLabel
        timestampChip.text = telemetry.timestampLabel
    }

    private fun exportCaptureBundle() {
        try {
            val outputDir = File(cacheDir, "exports")
            val snapshot = activeCaptureSnapshot()
            val video = recordedVideo
            val zip = if (video != null && video.file.exists() && video.file.length() > 0) {
                CaptureBundleExporter().exportRecordedSessionBundle(outputDir, snapshot, video)
            } else {
                CaptureBundleExporter().exportSessionBundle(outputDir, snapshot)
            }
            shareFile(zip)
        } catch (error: Exception) {
            Toast.makeText(this, error.message ?: UiText.EXPORT_FAILED, Toast.LENGTH_LONG).show()
        }
    }

    private fun shareFile(file: File) {
        val uri: Uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, UiText.SHARE_CAPTURE_BUNDLE))
    }

    private fun activeCaptureSnapshot(): ImuCaptureSnapshot {
        return if (imuSession.isRecording()) imuSession.snapshot() else restoredSnapshot ?: imuSession.snapshot()
    }

    private fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }

    private fun recordingDurationText(): String {
        return recordingDurationText(hundredths = false)
    }

    private fun recordingDurationText(hundredths: Boolean): String {
        val snapshot = imuSession.snapshot()
        val durationNs = if (snapshot.stoppedMonotonicNs > snapshot.startedMonotonicNs) {
            snapshot.stoppedMonotonicNs - snapshot.startedMonotonicNs
        } else {
            val started = recordingStartedNs ?: return "00:00"
            SystemClock.elapsedRealtimeNanos() - started
        }
        val seconds = durationNs.coerceAtLeast(0L) / 1_000_000_000L
        return if (hundredths) {
            "%02d:%02d.%02d".format(seconds / 60, seconds % 60, (durationNs / 10_000_000L) % 100)
        } else {
            "%02d:%02d".format(seconds / 60, seconds % 60)
        }
    }

    private fun diagnosticWarnings(videoFrames: Int, cameraSamples: Int, imuSamples: Int): List<DiagnosticWarning> {
        val warnings = mutableListOf<DiagnosticWarning>()
        if (videoFrames > 0 && cameraSamples == 0) {
            warnings.add(
                DiagnosticWarning(
                    icon = "!",
                    title = "Camera2 样本缺失",
                    body = "未检测到相机元数据样本，时间戳映射会退回估算模式。",
                    fillHex = "#331F0F12",
                    strokeHex = "#885B3038",
                    iconHex = DesignTokens.Colors.error
                )
            )
        }
        if (videoFrames > 0 && cameraSamples > 0 && kotlin.math.abs(videoFrames - cameraSamples) > maxOf(videoFrames, cameraSamples) * 0.05) {
            warnings.add(
                DiagnosticWarning(
                    icon = "△",
                    title = "帧数与相机样本不一致",
                    body = "视频帧数 $videoFrames，Camera2 样本 $cameraSamples，建议检查时间同步和采样链路。",
                    fillHex = "#33231F12",
                    strokeHex = "#88745E22",
                    iconHex = DesignTokens.Colors.warning
                )
            )
        }
        if (imuSamples == 0) {
            warnings.add(
                DiagnosticWarning(
                    icon = "i",
                    title = "IMU 数据待采集",
                    body = "未检测到 IMU 样本。完成一次录制后应包含陀螺仪、加速度和旋转向量数据。",
                    fillHex = DesignTokens.Colors.surface,
                    strokeHex = DesignTokens.Colors.outline,
                    iconHex = DesignTokens.Colors.onSurfaceVariant
                )
            )
        }
        if (warnings.isEmpty()) {
            warnings.add(
                DiagnosticWarning(
                    icon = "✓",
                    title = "诊断通过",
                    body = "视频、Camera2 与 IMU 数据均已采集，当前数据可用于导出和重建前校验。",
                    fillHex = "#1E123025",
                    strokeHex = "#5545E0A8",
                    iconHex = DesignTokens.Colors.success
                )
            )
        }
        return warnings
    }

    companion object {
        private const val CAMERA_PERMISSION_REQUEST = 1001
        private const val TAB_CAPTURE = 0
        private const val TAB_SETTINGS = 1
        private const val TAB_RESULTS = 2
        private const val TAB_DIAGNOSTICS = 3
    }
}

private data class DiagnosticWarning(
    val icon: String,
    val title: String,
    val body: String,
    val fillHex: String,
    val strokeHex: String,
    val iconHex: String
)
