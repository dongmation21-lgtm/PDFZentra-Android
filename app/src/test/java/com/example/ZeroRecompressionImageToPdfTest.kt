package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.model.ImageItem
import com.example.model.ImageToPdfMode
import com.example.model.ImageToPdfPageSize
import com.example.util.PdfUtils
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZeroRecompressionImageToPdfTest {

    private lateinit var context: Application

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        try {
            PDFBoxResourceLoader.init(context)
        } catch (ignored: Exception) {}
    }

    private fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(bytes).joinToString("") { "%02x".format(it) }
    }

    private fun createSampleJpeg(name: String, width: Int, height: Int, color: Int): File {
        val file = File(context.cacheDir, name)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
        }
        bitmap.recycle()
        return file
    }

    private fun createTransparentPng(name: String, width: Int, height: Int): File {
        val file = File(context.cacheDir, name)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        // Draw checkered / transparent pattern
        for (x in 0 until width) {
            for (y in 0 until height) {
                if ((x / 20 + y / 20) % 2 == 0) {
                    bitmap.setPixel(x, y, Color.argb(128, 255, 0, 0)) // Semi-transparent red
                } else {
                    bitmap.setPixel(x, y, Color.TRANSPARENT)
                }
            }
        }
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
        return file
    }

    @Test
    fun testFiveJpegImagesZeroRecompressionByteForByteMatch() {
        // 1. Create 5 distinct JPEG images with different dimensions and byte content
        val img1 = createSampleJpeg("zero_comp_1.jpg", 1200, 800, Color.RED)
        val img2 = createSampleJpeg("zero_comp_2.jpg", 800, 1200, Color.BLUE)
        val img3 = createSampleJpeg("zero_comp_3.jpg", 1600, 1000, Color.GREEN)
        val img4 = createSampleJpeg("zero_comp_4.jpg", 900, 900, Color.MAGENTA)
        val img5 = createSampleJpeg("zero_comp_5.jpg", 1400, 700, Color.YELLOW)

        val files = listOf(img1, img2, img3, img4, img5)
        val originalBytesList = files.map { it.readBytes() }
        val originalChecksums = originalBytesList.map { sha256(it) }
        val totalOriginalBytes = originalBytesList.sumOf { it.size.toLong() }

        val imageItems = files.mapIndexed { idx, file ->
            ImageItem(
                uri = Uri.fromFile(file),
                name = file.name,
                sizeBytes = file.length(),
                mimeType = "image/jpeg"
            )
        }

        val destPdf = File(context.cacheDir, "zero_recompression_result.pdf")

        // 2. Convert with ORIGINAL_NO_COMPRESSION and SAME_SIZE_AS_IMAGE
        PdfUtils.convertImagesToPdf(
            context = context,
            images = imageItems,
            destFile = destPdf,
            mode = ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
            pageSize = ImageToPdfPageSize.ORIGINAL_DIMENSIONS
        )

        assertTrue("Generated PDF should exist", destPdf.exists())
        assertTrue("PDF file size should be at least total original images size", destPdf.length() >= totalOriginalBytes)

        // 3. Inspect PDF structure and extract embedded image streams
        val doc = PDDocument.load(destPdf)
        try {
            assertEquals("PDF should contain exactly 5 pages", 5, doc.numberOfPages)

            for (i in 0 until 5) {
                val page = doc.getPage(i)
                val resources = page.resources
                val xObjectName = resources.xObjectNames.first()
                val xObject = resources.getXObject(xObjectName)
                assertTrue("XObject must be a PDImageXObject", xObject is PDImageXObject)

                val pdImage = xObject as PDImageXObject
                val extractedStreamBytes = pdImage.createInputStream().use { it.readBytes() }
                val extractedChecksum = sha256(extractedStreamBytes)

                // 4. Verify exact byte-for-byte identity of the JPEG stream
                assertEquals(
                    "Page ${i + 1} extracted stream SHA-256 must match original JPEG byte-for-byte",
                    originalChecksums[i],
                    extractedChecksum
                )
                assertEquals(
                    "Page ${i + 1} extracted stream byte length must match original JPEG length exactly",
                    originalBytesList[i].size,
                    extractedStreamBytes.size
                )

                // 5. Verify page dimensions and aspect ratio match original image
                when (i) {
                    0 -> {
                        assertEquals(1200f, page.mediaBox.width, 1f)
                        assertEquals(800f, page.mediaBox.height, 1f)
                    }
                    1 -> {
                        assertEquals(800f, page.mediaBox.width, 1f)
                        assertEquals(1200f, page.mediaBox.height, 1f)
                    }
                    2 -> {
                        assertEquals(1600f, page.mediaBox.width, 1f)
                        assertEquals(1000f, page.mediaBox.height, 1f)
                    }
                    3 -> {
                        assertEquals(900f, page.mediaBox.width, 1f)
                        assertEquals(900f, page.mediaBox.height, 1f)
                    }
                    4 -> {
                        assertEquals(1400f, page.mediaBox.width, 1f)
                        assertEquals(700f, page.mediaBox.height, 1f)
                    }
                }
            }
        } finally {
            doc.close()
            destPdf.delete()
            files.forEach { it.delete() }
        }
    }

    @Test
    fun testPngTransparencyPreservedLosslesslyWithoutJpegRecompression() {
        val pngFile = createTransparentPng("transp_sample.png", 400, 300)
        val items = listOf(
            ImageItem(
                uri = Uri.fromFile(pngFile),
                name = pngFile.name,
                sizeBytes = pngFile.length(),
                mimeType = "image/png"
            )
        )

        val destPdf = File(context.cacheDir, "transparent_png_result.pdf")

        PdfUtils.convertImagesToPdf(
            context = context,
            images = items,
            destFile = destPdf,
            mode = ImageToPdfMode.ORIGINAL_NO_COMPRESSION,
            pageSize = ImageToPdfPageSize.ORIGINAL_DIMENSIONS
        )

        assertTrue(destPdf.exists())
        val doc = PDDocument.load(destPdf)
        try {
            assertEquals(1, doc.numberOfPages)
            val page = doc.getPage(0)
            val xObjectName = page.resources.xObjectNames.first()
            val pdImage = page.resources.getXObject(xObjectName) as PDImageXObject

            // Must use FlateDecode (lossless), NOT DCTDecode (lossy JPEG)
            val cosStream = pdImage.cosObject
            val filter = cosStream.getCOSName(COSName.FILTER)
            println("PNG stream filter: $filter")
            println("PNG stream keys: " + cosStream.keySet().map { it.name })
            assertEquals("Filter must be FlateDecode for PNG in ORIGINAL_NO_COMPRESSION mode", COSName.FLATE_DECODE, filter)
            assertEquals(400, pdImage.width)
            assertEquals(300, pdImage.height)
            assertEquals(400f, page.mediaBox.width, 1f)
            assertEquals(300f, page.mediaBox.height, 1f)
        } finally {
            doc.close()
            destPdf.delete()
            pngFile.delete()
        }
    }
}
