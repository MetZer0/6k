package com.fft.upscale

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var chooseButton: Button
    private lateinit var processButton: Button
    private lateinit var scaleInput: EditText
    private lateinit var selectedImageText: TextView
    private lateinit var statusText: TextView
    private lateinit var progressBar: ProgressBar
    private var selectedImage: Uri? = null
    private var pendingOutput: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createContentView()
    }

    override fun onDestroy() {
        worker.shutdownNow()
        pendingOutput?.delete()
        super.onDestroy()
    }

    @Deprecated("Uses the system document picker for compatibility with Android 8+")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQUEST_PICK_IMAGE -> {
                if (resultCode == RESULT_OK) {
                    selectedImage = data?.data
                    selectedImageText.text =
                        selectedImage?.lastPathSegment ?: "เลือกรูปแล้ว"
                    processButton.isEnabled = selectedImage != null
                    statusText.text = "รูปจะถูกประมวลผลในเครื่อง ไม่ส่งขึ้นอินเทอร์เน็ต"
                }
            }

            REQUEST_SAVE_IMAGE -> finishSave(resultCode, data?.data)
        }
    }

    private fun createContentView() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(20))
            setBackgroundColor(COLOR_BACKGROUND)
        }
        val scrollView = ScrollView(this).apply {
            addView(content)
        }

        content.addView(textView("ขยายความละเอียดรูป", 26f, true, COLOR_LIME))
        content.addView(
            textView(
                "ขยายภาพออฟไลน์ด้วย Lanczos กำหนดด้านยาวได้สูงสุด 6144 พิกเซล (6K) " +
                    "โดยรักษาสัดส่วนภาพ แต่ไม่สร้างรายละเอียดใหม่แบบ AI",
                15f
            ),
            marginParams(top = 8, bottom = 20)
        )

        chooseButton = Button(this).apply {
            text = "เลือกรูป"
            backgroundTintList = ColorStateList.valueOf(COLOR_PURPLE)
            setTextColor(Color.WHITE)
            setOnClickListener { chooseImage() }
        }
        content.addView(chooseButton, matchWidth())

        selectedImageText = textView("ยังไม่ได้เลือกรูป", 14f).apply {
            background = panelBackground()
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        content.addView(selectedImageText, marginParams(top = 8, bottom = 20))

        content.addView(
            textView("ด้านยาวเป้าหมาย (พิกเซล, สูงสุด 6144 / 6K)", 15f, true)
        )
        scaleInput = EditText(this).apply {
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(TargetResolution.MAX_LONG_EDGE.toString())
            setTextColor(COLOR_TEXT)
            setHintTextColor(COLOR_MUTED)
            backgroundTintList = ColorStateList.valueOf(COLOR_PURPLE_LIGHT)
            contentDescription = "ความยาวด้านเป้าหมาย หน่วยพิกเซล สูงสุด 6144"
        }
        content.addView(
            scaleInput,
            LinearLayout.LayoutParams(matchParentWidth(), dp(56)).apply {
                topMargin = dp(6)
                bottomMargin = dp(20)
            }
        )

        processButton = Button(this).apply {
            text = "ขยายและบันทึก"
            backgroundTintList = ColorStateList.valueOf(COLOR_LIME)
            setTextColor(COLOR_BACKGROUND)
            isEnabled = false
            setOnClickListener { startUpscaling() }
        }
        content.addView(processButton, matchWidth())

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(COLOR_LIME)
            visibility = View.GONE
        }
        content.addView(progressBar, marginParams(top = 20))

        statusText = textView(
            "ไฟล์ขนาดใหญ่อาจใช้หน่วยความจำมาก แอปจะประเมินก่อนเริ่มและแจ้งเตือนหากเสี่ยงเกินทรัพยากรที่เหลือ",
            14f
        ).apply {
            background = panelBackground()
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        content.addView(statusText, marginParams(top = 12))

        setContentView(scrollView)
    }

    private fun chooseImage() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivityForResult(intent, REQUEST_PICK_IMAGE)
    }

    private fun startUpscaling() {
        val uri = selectedImage ?: return
        val targetLongEdge = scaleInput.text.toString().trim().toIntOrNull()
        if (targetLongEdge == null || targetLongEdge !in 1..TargetResolution.MAX_LONG_EDGE) {
            statusText.text = "ใส่ด้านยาวเป้าหมายเป็นพิกเซล ตั้งแต่ 1 ถึง 6144 (6K)"
            return
        }

        (getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.hideSoftInputFromWindow(scaleInput.windowToken, 0)
        processButton.isEnabled = false
        chooseButton.isEnabled = false
        progressBar.progress = 0
        progressBar.visibility = View.VISIBLE
        statusText.text = "กำลังตรวจขนาดภาพและหน่วยความจำ..."

        worker.execute {
            var source: Bitmap? = null
            var output: Bitmap? = null
            var temporaryFile: File? = null
            try {
                val bounds = readBounds(uri)
                val orientation = readExifOrientation(uri)
                val swapsDimensions = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
                    orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
                    orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
                    orientation == ExifInterface.ORIENTATION_TRANSVERSE
                val sourceWidth = if (swapsDimensions) bounds.second else bounds.first
                val sourceHeight = if (swapsDimensions) bounds.first else bounds.second
                val outputDimensions = TargetResolution.calculate(
                    sourceWidth,
                    sourceHeight,
                    targetLongEdge
                )
                val outputWidth = outputDimensions.width
                val outputHeight = outputDimensions.height

                checkMemoryBudget(sourceWidth, sourceHeight, outputWidth, outputHeight)
                postStatus("กำลังอ่านรูป ${bounds.first} × ${bounds.second}...")
                source = decodeImage(uri)
                source = applyExifOrientation(source!!, orientation)

                output = LanczosUpscaler.upscale(
                    source!!,
                    outputWidth,
                    outputHeight
                ) { progress ->
                    mainHandler.post {
                        if (!isFinishing) {
                            progressBar.progress = progress
                            statusText.text = "กำลังขยายภาพ $progress%"
                        }
                    }
                }

                source?.recycle()
                source = null
                val encodedFile =
                    File.createTempFile("upscaled-${UUID.randomUUID()}-", ".png", cacheDir)
                temporaryFile = encodedFile
                FileOutputStream(encodedFile).use { stream ->
                    if (!output!!.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                        throw IOException("บันทึกไฟล์ PNG ชั่วคราวไม่สำเร็จ")
                    }
                }

                val resultFile = encodedFile
                temporaryFile = null
                mainHandler.post {
                    if (isFinishing) {
                        resultFile.delete()
                    } else {
                        pendingOutput?.delete()
                        pendingOutput = resultFile
                        progressBar.visibility = View.GONE
                        processButton.isEnabled = true
                        chooseButton.isEnabled = true
                        statusText.text =
                            "เสร็จแล้ว ${outputWidth} × ${outputHeight} พิกเซล — เลือกตำแหน่งบันทึก"
                        requestSaveLocation()
                    }
                }
            } catch (error: OutOfMemoryError) {
                temporaryFile?.delete()
                postFailure("หน่วยความจำไม่พอสำหรับภาพนี้ ลองลดสเกลหรือใช้รูปต้นฉบับที่เล็กลง")
            } catch (error: Exception) {
                temporaryFile?.delete()
                postFailure(error.message ?: "ประมวลผลภาพไม่สำเร็จ")
            } finally {
                source?.recycle()
                output?.recycle()
            }
        }
    }

    private fun readBounds(uri: Uri): Pair<Int, Int> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, options)
        } ?: throw IOException("เปิดไฟล์รูปไม่ได้")
        if (options.outWidth <= 0 || options.outHeight <= 0) {
            throw IOException("อ่านขนาดไฟล์รูปไม่ได้")
        }
        return options.outWidth to options.outHeight
    }

    private fun readExifOrientation(uri: Uri): Int =
        contentResolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } ?: ExifInterface.ORIENTATION_NORMAL

    private fun decodeImage(uri: Uri): Bitmap {
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        return contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, options)
        } ?: throw IOException("ถอดรหัสรูปไม่ได้")
    }

    private fun applyExifOrientation(source: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return source
        }

        val oriented = Bitmap.createBitmap(
            source,
            0,
            0,
            source.width,
            source.height,
            matrix,
            true
        )
        if (oriented !== source) source.recycle()
        return oriented
    }

    private fun checkMemoryBudget(
        sourceWidth: Int,
        sourceHeight: Int,
        outputWidth: Int,
        outputHeight: Int
    ) {
        val sourcePixels = sourceWidth.toLong() * sourceHeight
        val outputPixels = outputWidth.toLong() * outputHeight
        val workingBytes = saturatingAdd(
            4L * sourceWidth,
            saturatingAdd(saturatingMultiply(outputWidth.toLong(), 256L), 4L * 1024 * 1024)
        )
        val estimatedBytes = saturatingAdd(
            saturatingAdd(saturatingMultiply(sourcePixels, 8L), saturatingMultiply(outputPixels, 4L)),
            saturatingAdd(workingBytes, 64L * 1024 * 1024)
        )
        val memoryInfo = ActivityManager.MemoryInfo()
        (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager)
            .getMemoryInfo(memoryInfo)
        val safeSystemBudget = (memoryInfo.availMem.toDouble() * 0.65).toLong()
        val runtime = Runtime.getRuntime()
        val usedHeap = runtime.totalMemory() - runtime.freeMemory()
        val availableHeap = (runtime.maxMemory() - usedHeap).coerceAtLeast(0L)
        val safeHeapBudget = (availableHeap.toDouble() * 0.65).toLong()

        if (estimatedBytes > safeSystemBudget || workingBytes > safeHeapBudget) {
            throw IllegalStateException(
                "รูปนี้ต้องใช้หน่วยความจำประมาณ ${formatBytes(estimatedBytes)} " +
                    "แต่ทรัพยากรที่ปลอดภัยไม่พอ ลองลดสเกลหรือเลือกภาพเล็กลง"
            )
        }
    }

    private fun saturatingMultiply(left: Long, right: Long): Long =
        if (left > Long.MAX_VALUE / right) Long.MAX_VALUE else left * right

    private fun saturatingAdd(left: Long, right: Long): Long =
        if (Long.MAX_VALUE - left < right) Long.MAX_VALUE else left + right

    private fun formatBytes(bytes: Long): String =
        String.format("%.0f MB", bytes.toDouble() / (1024.0 * 1024.0))

    private fun requestSaveLocation() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/png"
            putExtra(Intent.EXTRA_TITLE, "upscaled.png")
        }
        startActivityForResult(intent, REQUEST_SAVE_IMAGE)
    }

    private fun finishSave(resultCode: Int, uri: Uri?) {
        val file = pendingOutput
        pendingOutput = null
        if (file == null) return
        if (resultCode != RESULT_OK || uri == null) {
            file.delete()
            statusText.text = "ยกเลิกการบันทึก"
            return
        }

        processButton.isEnabled = false
        worker.execute {
            try {
                contentResolver.openOutputStream(uri)?.use { destination ->
                    file.inputStream().use { source -> source.copyTo(destination) }
                } ?: throw IOException("เปิดตำแหน่งบันทึกไม่ได้")
                file.delete()
                mainHandler.post {
                    processButton.isEnabled = true
                    statusText.text = "บันทึกรูปเรียบร้อยแล้ว"
                }
            } catch (error: Exception) {
                file.delete()
                mainHandler.post {
                    processButton.isEnabled = true
                    statusText.text = "บันทึกไม่สำเร็จ: ${error.message ?: "เกิดข้อผิดพลาด"}"
                }
            }
        }
    }

    private fun postStatus(message: String) {
        mainHandler.post {
            if (!isFinishing) statusText.text = message
        }
    }

    private fun postFailure(message: String) {
        mainHandler.post {
            if (!isFinishing) {
                processButton.isEnabled = true
                chooseButton.isEnabled = true
                progressBar.visibility = View.GONE
                statusText.text = message
            }
        }
    }

    private fun textView(
        text: String,
        size: Float,
        bold: Boolean = false,
        color: Int = COLOR_TEXT
    ) =
        TextView(this).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = Gravity.START
        }

    private fun panelBackground() = GradientDrawable().apply {
        setColor(COLOR_SURFACE)
        cornerRadius = dp(14).toFloat()
        setStroke(dp(1), COLOR_PURPLE_LIGHT)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).roundToInt()

    private fun matchWidth() =
        LinearLayout.LayoutParams(matchParentWidth(), LinearLayout.LayoutParams.WRAP_CONTENT)

    private fun marginParams(top: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(top)
            bottomMargin = dp(bottom)
        }

    private fun matchParentWidth(): Int = LinearLayout.LayoutParams.MATCH_PARENT

    companion object {
        private const val REQUEST_PICK_IMAGE = 1
        private const val REQUEST_SAVE_IMAGE = 2
        private val COLOR_BACKGROUND = 0xff120b20.toInt()
        private val COLOR_SURFACE = 0xff201532.toInt()
        private val COLOR_PURPLE = 0xff8b45e8.toInt()
        private val COLOR_PURPLE_LIGHT = 0xffb875ff.toInt()
        private val COLOR_LIME = 0xffc7ff3d.toInt()
        private val COLOR_TEXT = 0xfff4efff.toInt()
        private val COLOR_MUTED = 0xffc8bddb.toInt()
    }
}
