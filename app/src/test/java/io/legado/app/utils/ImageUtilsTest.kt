package io.legado.app.utils

import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.rule.ContentRule
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ImageUtils 图片头识别、data URL 跳过解密，以及单文件 JS 图片解码钩子的可选检测。
 * 书源规则把图片内联成 data URL 时字节已是成品图片，不能再套一次解密规则。
 */
class ImageUtilsTest {

    private val source = BookSource(
        bookSourceUrl = "https://example.com",
        bookSourceName = "test",
        ruleContent = ContentRule(imageDecode = "throw new Error('不应执行解密规则')"),
    )

    private val pngBytes = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )
    private val jpegBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
    private val webpBytes = "RIFF\u0010\u0000\u0000\u0000WEBPVP8 ".toByteArray(Charsets.US_ASCII)
    private val gifBytes = "GIF89a".toByteArray(Charsets.US_ASCII)
    private val svgBytes = "<?xml version=\"1.0\"?><svg xmlns=\"http://www.w3.org/2000/svg\"/>"
        .toByteArray(Charsets.UTF_8)
    private val encryptedBytes = byteArrayOf(0x60, 0x79, 0x74, 0x76, 0x3D, 0xB8.toByte(), 0x71, 0x33)

    @Test
    fun `识别常见图片格式的文件头`() {
        assertTrue(ImageUtils.isImageBytes(pngBytes))
        assertTrue(ImageUtils.isImageBytes(jpegBytes))
        assertTrue(ImageUtils.isImageBytes(webpBytes))
        assertTrue(ImageUtils.isImageBytes(gifBytes))
        assertTrue(ImageUtils.isImageBytes(svgBytes))
    }

    @Test
    fun `异或后的图片头不算图片`() {
        assertFalse(ImageUtils.isImageBytes(encryptedBytes))
        assertFalse(ImageUtils.isImageBytes(byteArrayOf(1, 2, 3, 4)))
    }

    @Test
    fun `data URL 已是成品图片时不执行解密`() {
        assertSame(pngBytes, ImageUtils.decode("data:image/png;base64,AAAA", pngBytes, false, source))
    }

    @Test
    fun `大写 DATA 前缀同样跳过解密`() {
        assertSame(jpegBytes, ImageUtils.decode("DATA:image/jpeg;base64,AAAA", jpegBytes, false, source))
    }

    @Test
    fun `data URL 流已是成品图片时不执行解密`() {
        val decoded = ImageUtils.decode("data:image/webp;base64,AAAA", webpBytes.inputStream(), false, source)
        assertArrayEquals(webpBytes, decoded?.readBytes())
    }

    @Test
    fun `单文件 JS 源声明图片解码函数时不跳过解码流程`() {
        val jsSource = BookSource(
            bookSourceUrl = "https://example.com/js",
            bookSourceName = "js-test",
            mainJs = "function imageDecode(src, result, book) { return result; }",
        )

        assertFalse(ImageUtils.skipDecode(jsSource, isCover = false))
    }

    @Test
    fun `单文件 JS 源未声明图片解码函数时可跳过解码`() {
        val jsSource = BookSource(
            bookSourceUrl = "https://example.com/js",
            bookSourceName = "js-test",
            mainJs = "function getContent() { return ''; }",
        )

        assertTrue(ImageUtils.skipDecode(jsSource, isCover = false))
    }
}
