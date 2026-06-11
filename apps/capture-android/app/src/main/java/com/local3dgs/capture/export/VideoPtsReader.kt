package com.local3dgs.capture.export

import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File

object VideoPtsReader {
    fun readPtsUs(videoFile: File): List<Long> {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(videoFile.absolutePath)
            val videoTrack = (0 until extractor.trackCount).firstOrNull { index ->
                val mime = extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)
                mime?.startsWith("video/") == true
            } ?: return emptyList()
            extractor.selectTrack(videoTrack)
            val pts = mutableListOf<Long>()
            while (true) {
                val sampleTime = extractor.sampleTime
                if (sampleTime < 0) {
                    break
                }
                pts.add(sampleTime)
                if (!extractor.advance()) {
                    break
                }
            }
            pts
        } finally {
            extractor.release()
        }
    }
}
