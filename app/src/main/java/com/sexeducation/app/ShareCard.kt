package com.sexeducation.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import coil.imageLoader
import coil.request.ImageRequest
import java.io.File
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Renders a post as a beautiful branded share card (PNG) that can be sent to
 * WhatsApp / Telegram / anywhere. Layout: teal gradient header with heart and
 * channel name, optional post photo, the post text, a date chip, and a dark
 * footer with the channel link.
 */
object ShareCard {

    private const val WIDTH = 1080

    suspend fun render(context: Context, post: Post): File {
        val photo = post.media.firstOrNull { !it.isVideo }?.let { loadBitmap(context, it.url) }

        val regular = font(context, R.font.inter_regular)
        val medium = font(context, R.font.inter_medium)
        val semibold = font(context, R.font.inter_semibold)

        val plainText = post.textHtml?.let { TelegramParser.toPlainText(it) }.orEmpty()

        // --- measure text block ---
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = regular
            textSize = 46f
            color = Color.parseColor("#171D1B")
        }
        val textWidth = WIDTH - PADDING * 2
        var textLayout: StaticLayout? = null
        if (plainText.isNotBlank()) {
            textLayout = StaticLayout.Builder
                .obtain(plainText, 0, plainText.length, textPaint, textWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(14f, 1f)
                .setIncludePad(true)
                .build()
            // Cap at ~16 lines; ellipsis handled by simply capping lines drawn.
        }
        val textHeight = textLayout?.let { minOf(it.height, MAX_TEXT_HEIGHT) } ?: 0

        val headerHeight = 250
        val footerHeight = 150
        val photoHeight = if (photo != null) 810 else 0
        val chipHeight = 110
        val textAreaHeight = if (textHeight > 0) textHeight + 80 else 0

        val height = headerHeight + photoHeight + textAreaHeight + chipHeight + footerHeight

        val bitmap = createBitmap(WIDTH, height)
        val canvas = Canvas(bitmap)

        // --- background ---
        canvas.drawColor(Color.WHITE)

        // --- header gradient ---
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, WIDTH.toFloat(), headerHeight.toFloat(),
                Color.parseColor("#00897B"), Color.parseColor("#004D42"),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), headerHeight.toFloat(), headerPaint)

        // heart icon
        val heart = vectorToBitmap(context, R.drawable.ic_stat_heart, 96, Color.WHITE)
        canvas.drawBitmap(heart, PADDING.toFloat(), 72f, null)

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = semibold
            textSize = 64f
            color = Color.WHITE
        }
        canvas.drawText("Sex Education", (PADDING + 96 + 28).toFloat(), 128f, titlePaint)

        val handlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = medium
            textSize = 40f
            color = Color.parseColor("#CCFFFFFF")
        }
        canvas.drawText("@${ChannelConfig.CHANNEL_USERNAME}", (PADDING + 96 + 28).toFloat(), 190f, handlePaint)

        var y = headerHeight

        // --- photo (center crop) ---
        if (photo != null) {
            val scale = maxOf(
                WIDTH.toFloat() / photo.width,
                photoHeight.toFloat() / photo.height
            )
            val w = (photo.width * scale).toInt()
            val h = (photo.height * scale).toInt()
            val src = Bitmap.createScaledBitmap(photo, w, h, true)
            val left = (w - WIDTH) / 2
            val top = maxOf(0, (h - photoHeight) / 2)
            val crop = Bitmap.createBitmap(src, left, top, minOf(WIDTH, w), minOf(photoHeight, h))
            canvas.drawBitmap(crop, 0f, y.toFloat(), null)
            y += photoHeight
        }

        // --- text ---
        if (textLayout != null) {
            val save = canvas.save()
            canvas.translate(PADDING.toFloat(), (y + 40).toFloat())
            canvas.clipRect(0f, 0f, textWidth.toFloat(), textHeight.toFloat())
            textLayout.draw(canvas)
            canvas.restoreToCount(save)
            y += textAreaHeight
        }

        // --- date / views chip ---
        val chipText = buildString {
            post.dateIso?.let {
                runCatching {
                    append(
                        OffsetDateTime.parse(it).atZoneSameInstant(ZoneId.systemDefault())
                            .format(DateTimeFormatter.ofPattern("d MMM yyyy · HH:mm"))
                    )
                }
            }
            if (!post.views.isNullOrBlank()) {
                if (isNotEmpty()) append("   ·   ")
                append(post.views)
                append(" views")
            }
            if (isEmpty()) append("Telegram channel post")
        }
        val chipPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = medium
            textSize = 36f
            color = Color.parseColor("#2D1500")
        }
        val chipBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFDCC2") }
        val chipWidth = chipPaint.measureText(chipText) + 72f
        val chipTop = y + 10f
        canvas.drawRoundRect(PADDING.toFloat(), chipTop, PADDING + chipWidth, chipTop + 84f, 42f, 42f, chipBgPaint)
        canvas.drawText(chipText, (PADDING + 36).toFloat(), chipTop + 56f, chipPaint)
        y += chipHeight

        // --- footer ---
        val footerPaint = Paint().apply { color = Color.parseColor("#0E1513") }
        canvas.drawRect(0f, (height - footerHeight).toFloat(), WIDTH.toFloat(), height.toFloat(), footerPaint)
        val footerTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = medium
            textSize = 38f
            color = Color.parseColor("#80D5C6")
        }
        val footerText = "t.me/${ChannelConfig.CHANNEL_USERNAME}"
        val tw = footerTextPaint.measureText(footerText)
        canvas.drawText(footerText, (WIDTH - tw - PADDING).toFloat(), (height - 60).toFloat(), footerTextPaint)

        val smallHeart = vectorToBitmap(context, R.drawable.ic_stat_heart, 56, Color.parseColor("#80D5C6"))
        canvas.drawBitmap(smallHeart, PADDING.toFloat(), (height - footerHeight / 2 - 28).toFloat(), null)

        // --- save to cache ---
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, "post_${post.id}.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file
    }

    private suspend fun loadBitmap(context: Context, url: String): Bitmap? = try {
        val result = context.imageLoader.execute(
            ImageRequest.Builder(context).data(url).allowHardware(false).build()
        )
        (result.drawable as? BitmapDrawable)?.bitmap
    } catch (e: Exception) {
        null
    }

    private fun font(context: Context, resId: Int): Typeface? =
        ResourcesCompat.getFont(context, resId)

    private fun vectorToBitmap(context: Context, drawableRes: Int, sizePx: Int, tint: Int): Bitmap {
        val drawable: Drawable = androidx.core.content.ContextCompat.getDrawable(context, drawableRes)!!
        drawable.setTint(tint)
        drawable.setBounds(0, 0, sizePx, sizePx)
        val bitmap = createBitmap(sizePx, sizePx)
        val canvas = Canvas(bitmap)
        drawable.draw(canvas)
        return bitmap
    }

    private const val PADDING = 80
    private const val MAX_TEXT_HEIGHT = 960
}
