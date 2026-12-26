package cn.maple.maple_event_helper.vision

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The returned frame is borrowed until the next read on the capture thread. */
class CaptureBuffer {
    private var pixels = IntArray(0)

    fun read(w: Int, h: Int, rowBytes: Int, bytes: ByteBuffer): Frame {
        val stride = rowBytes / 4
        require(w > 0 && h > 0 && rowBytes % 4 == 0 && stride >= w)
        val words = bytes.duplicate().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
        // Android may omit padding after the last visible row.
        val size = (h-1)*stride + w
        require(words.remaining() >= size) { "屏幕画面不完整，请重新共享屏幕" }
        if (pixels.size != size) pixels=IntArray(size)
        words.get(pixels,0,size)
        return Frame(w,h,pixels,stride,true)
    }
}
