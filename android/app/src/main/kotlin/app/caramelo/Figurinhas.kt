package app.caramelo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File
import java.util.UUID

/**
 * Figurinhas: só as que a pessoa cria (de uma foto, com texto de meme) ou salva de quem mandou.
 * Ficam em files/figurinhas (a mesma pasta desde a 0.1: atualizar o app não apaga nenhuma).
 * Na conversa, viajam como imagem WebP cifrada, como qualquer anexo.
 */
object Figurinhas {

    private val fonteMeme: Typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)

    /** Texto de meme: grosso, com contorno preto, cabe na caixa (diminui e quebra linha se precisar). */
    fun textoDeMeme(c: Canvas, texto: String, caixa: RectF, cor: Int = Color.WHITE) {
        if (texto.isBlank()) return
        var tam = 78f
        val largura = caixa.width().toInt()
        var layout: StaticLayout
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = fonteMeme; letterSpacing = 0.01f }
        while (true) {
            p.textSize = tam
            layout = StaticLayout.Builder.obtain(texto, 0, texto.length, p, largura)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setLineSpacing(0f, 0.92f).setIncludePad(false).build()
            val palavraLonga = texto.split(' ').any { p.measureText(it) > largura }
            if ((layout.height <= caixa.height() && layout.lineCount <= 2 && !palavraLonga) || tam <= 28f) break
            tam -= 4f
        }
        c.save()
        c.translate(caixa.left, caixa.centerY() - layout.height / 2f)
        p.style = Paint.Style.STROKE; p.strokeWidth = tam * 0.22f; p.strokeJoin = Paint.Join.ROUND; p.color = 0xFF1E0E06.toInt()
        layout.draw(c)
        p.style = Paint.Style.FILL; p.color = cor
        layout.draw(c)
        c.restore()
    }

    // ---------------- figurinhas da pessoa ----------------

    fun minhas(ctx: Context): List<File> =
        Midia.dirFigurinhas(ctx).listFiles { f -> f.extension == "webp" }?.sortedByDescending { it.lastModified() }.orEmpty()

    /** Corta a imagem em quadrado, põe borda arredondada e o texto de meme em cima e embaixo. */
    fun renderizar(fonte: Bitmap, cima: String, baixo: String): Bitmap {
        val tam = 512
        val out = Bitmap.createBitmap(tam, tam, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val lado = minOf(fonte.width, fonte.height)
        val src = android.graphics.Rect((fonte.width - lado) / 2, (fonte.height - lado) / 2, (fonte.width + lado) / 2, (fonte.height + lado) / 2)
        val borda = 12f
        val ret = RectF(borda, borda, tam - borda, tam - borda)
        c.drawRoundRect(RectF(0f, 0f, tam.toFloat(), tam.toFloat()), 64f, 64f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        c.save()
        c.clipPath(Path().apply { addRoundRect(ret, 54f, 54f, Path.Direction.CW) })
        c.drawBitmap(fonte, src, ret, Paint(Paint.FILTER_BITMAP_FLAG))
        c.restore()
        textoDeMeme(c, cima.uppercase(), RectF(28f, 24f, 484f, 150f))
        textoDeMeme(c, baixo.uppercase(), RectF(28f, 362f, 484f, 488f))
        return out
    }

    fun salvar(ctx: Context, out: Bitmap): File {
        val f = File(Midia.dirFigurinhas(ctx), "${System.currentTimeMillis()}-${UUID.randomUUID().toString().take(6)}.webp")
        f.outputStream().use { out.compress(Bitmap.CompressFormat.WEBP_LOSSY, 82, it) }
        return f
    }

    /** Guarda nas minhas uma figurinha que alguém mandou. */
    fun guardarRecebida(ctx: Context, anexo: String): File {
        val f = File(Midia.dirFigurinhas(ctx), "${System.currentTimeMillis()}-${UUID.randomUUID().toString().take(6)}.webp")
        File(anexo).copyTo(f, overwrite = true)
        return f
    }

    fun apagarMinha(f: File) { f.delete() }
}
