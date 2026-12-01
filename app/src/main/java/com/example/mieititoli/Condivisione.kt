package com.example.mieititoli

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object Condivisione {

    /** Testo per WhatsApp: gli asterischi diventano grassetto. */
    fun testo(t: Titolo): String {
        val extra = (t.anno?.let { " ($it)" } ?: "") + (if (t.autore.isNotBlank()) " di ${t.autore}" else "")
        val righe = mutableListOf(
            if (t.completato) "${t.tipo.emoji} Ho ${t.tipo.passato} *${t.nome}*$extra"
            else "${t.tipo.emoji} Nella mia lista ${t.tipo.verboWish.lowercase()}: *${t.nome}*$extra"
        )
        if (t.completato && t.voto > 0) righe += stelle(t.voto)
        if (t.nota.isNotBlank()) righe += "“${t.nota}”"
        return righe.joinToString("\n")
    }

    fun condividiTesto(context: Context, testo: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, testo)
        }
        context.startActivity(Intent.createChooser(intent, "Condividi con"))
    }

    suspend fun condividiImmagine(context: Context, immagine: Bitmap) {
        val uri: Uri = withContext(Dispatchers.IO) {
            val cartella = File(context.cacheDir, "condivisi").apply { mkdirs() }
            val file = File(cartella, "storia.png")
            file.outputStream().use { immagine.compress(Bitmap.CompressFormat.PNG, 100, it) }
            FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Condividi con"))
    }

    /** Crea l'immagine 1080×1920 per le storie (Instagram, WhatsApp, ecc.). */
    suspend fun creaStoria(context: Context, t: Titolo): Bitmap {
        val poster = t.posterUrl?.let { caricaImmagine(context, it) }
        return withContext(Dispatchers.Default) { disegna(context, t, poster) }
    }

    private suspend fun caricaImmagine(context: Context, url: String): Bitmap? = try {
        val richiesta = ImageRequest.Builder(context).data(url).allowHardware(false).build()
        (context.imageLoader.execute(richiesta) as? SuccessResult)?.drawable?.toBitmap()
    } catch (e: Exception) {
        null
    }

    private fun tonalita(immagine: Bitmap): Float {
        val pixel = Bitmap.createScaledBitmap(immagine, 1, 1, true).getPixel(0, 0)
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(pixel, hsl)
        return hsl[0]
    }

    private fun disegna(context: Context, t: Titolo, poster: Bitmap?): Bitmap {
        val w = 1080
        val h = 1920
        val u = w / 100f // un centesimo della larghezza, come nel prototipo
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        // Sfondo sfumato, con la tonalità della copertina
        val hue = poster?.let { tonalita(it) } ?: t.tipo.hue
        val alto = ColorUtils.HSLToColor(floatArrayOf(hue, 0.55f, 0.42f))
        val basso = ColorUtils.HSLToColor(floatArrayOf((hue + 40f) % 360f, 0.60f, 0.13f))
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, w * 0.18f, h.toFloat(), alto, basso, Shader.TileMode.CLAMP)
        })

        val semibold = ResourcesCompat.getFont(context, R.font.figtree_semibold) ?: Typeface.DEFAULT_BOLD
        val regular = ResourcesCompat.getFont(context, R.font.figtree_regular) ?: Typeface.DEFAULT
        val titolo = ResourcesCompat.getFont(context, R.font.bricolage_extrabold) ?: Typeface.DEFAULT_BOLD
        val margine = 8 * u
        val larghezzaTesto = (w - 2 * margine).toInt()
        val bianco = { alpha: Float -> Color.argb((alpha * 255).toInt(), 255, 255, 255) }

        var y = 10 * u
        val etichetta = if (t.completato) "Ho ${t.tipo.passato}" else "Nella mia lista ${t.tipo.verboWish.lowercase()}"
        y = scrivi(c, etichetta, semibold, 5 * u, bianco(0.85f), margine, y, larghezzaTesto, 1)

        // Copertina
        y += 7 * u
        val cw = 46 * u
        val ch = 63 * u
        val cx = (w - cw) / 2
        val rect = RectF(cx, y, cx + cw, y + ch)
        val r1 = 1.5f * u
        val r2 = 3f * u
        val forma = Path().apply {
            addRoundRect(rect, floatArrayOf(r1, r1, r2, r2, r2, r2, r1, r1), Path.Direction.CW)
        }
        c.drawPath(forma, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            setShadowLayer(9 * u, 0f, 3 * u, Color.argb(90, 0, 0, 0))
        })
        c.save()
        c.clipPath(forma)
        if (poster != null) {
            val scala = maxOf(cw / poster.width, ch / poster.height)
            val dw = poster.width * scala
            val dh = poster.height * scala
            val dest = RectF(cx + (cw - dw) / 2, y + (ch - dh) / 2, cx + (cw + dw) / 2, y + (ch + dh) / 2)
            c.drawBitmap(poster, null, dest, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        } else {
            c.drawRect(rect, Paint().apply { color = t.tipo.colore.toInt() })
            c.drawRect(cx, y, cx + cw * 0.1f, y + ch, Paint().apply { color = Color.argb(46, 0, 0, 0) })
            val lettera = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = titolo; textSize = 24 * u; color = Color.WHITE; textAlign = Paint.Align.CENTER
            }
            val fm = lettera.fontMetrics
            c.drawText(letteraIniziale(t.nome), cx + cw / 2, y + ch / 2 - (fm.ascent + fm.descent) / 2, lettera)
            val emoji = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 7 * u; textAlign = Paint.Align.RIGHT }
            c.drawText(t.tipo.emoji, cx + cw - 2 * u, y + ch - 2 * u - emoji.fontMetrics.descent, emoji)
        }
        c.restore()
        y += ch

        // Testi
        y += 7 * u
        y = scrivi(c, t.nome, titolo, 9 * u, Color.WHITE, margine, y, larghezzaTesto, 3, interlinea = 1.05f)
        val sotto = sottotitolo(t.autore, t.anno)
        if (sotto.isNotEmpty()) {
            y += 2 * u
            y = scrivi(c, sotto, regular, 4.6f * u, bianco(0.85f), margine, y, larghezzaTesto, 2)
        }
        if (t.completato && t.voto > 0) {
            y += 3 * u
            y = scrivi(c, stelle(t.voto), regular, 7 * u, Color.rgb(255, 209, 102), margine, y, larghezzaTesto, 1)
        }
        if (t.nota.isNotBlank()) {
            y += 3 * u
            scrivi(c, "“${t.nota}”", Typeface.create(regular, Typeface.ITALIC), 4.6f * u, bianco(0.9f),
                margine, y, larghezzaTesto, 4)
        }

        val piede = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = semibold; textSize = 3.6f * u; color = bianco(0.7f); textAlign = Paint.Align.CENTER
        }
        c.drawText("I miei titoli", w / 2f, h - 7 * u, piede)
        return bmp
    }

    private fun scrivi(
        c: Canvas, testo: String, font: Typeface, dimensione: Float, colore: Int,
        x: Float, y: Float, larghezza: Int, maxRighe: Int, interlinea: Float = 1.15f
    ): Float {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = font; textSize = dimensione; color = colore
        }
        val layout = StaticLayout.Builder.obtain(testo, 0, testo.length, paint, larghezza)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, interlinea)
            .setIncludePad(false)
            .setMaxLines(maxRighe)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
        c.save()
        c.translate(x, y)
        layout.draw(c)
        c.restore()
        return y + layout.height
    }
}
