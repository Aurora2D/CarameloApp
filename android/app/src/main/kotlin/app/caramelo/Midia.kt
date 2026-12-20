package app.caramelo

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.ThumbnailUtils
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Size
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

/** Fotos, vídeos e arquivos: preparo para envio (sem metadados nas fotos) e abertura local. */
object Midia {
    const val LIMITE_BYTES = 16L * 1024 * 1024

    class Preparado(val bytes: ByteArray, val mime: String, val nome: String?, val tipo: String)

    fun dirAnexos(ctx: Context) = File(ctx.filesDir, "anexos").apply { mkdirs() }
    fun dirFigurinhas(ctx: Context) = File(ctx.filesDir, "figurinhas").apply { mkdirs() }

    fun nomeDe(ctx: Context, uri: Uri): String? =
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    fun tamanhoDe(ctx: Context, uri: Uri): Long =
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else -1
        } ?: -1

    /** Lê o que a pessoa escolheu. Fotos são redesenhadas em JPEG: sai sem EXIF (GPS, aparelho, data). */
    fun preparar(ctx: Context, uri: Uri, comoArquivo: Boolean = false): Preparado {
        val mime = ctx.contentResolver.getType(uri) ?: "application/octet-stream"
        val nome = nomeDe(ctx, uri)
        if (!comoArquivo && mime.startsWith("image/") && mime != "image/gif") {
            return Preparado(fotoSemMetadados(ctx, uri), "image/jpeg", null, Tipo.IMAGEM)
        }
        val tam = tamanhoDe(ctx, uri)
        if (tam > LIMITE_BYTES) throw IOException("Arquivo grande demais (máximo 16 MB nesta versão)")
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { lerAte(it, LIMITE_BYTES) } ?: throw IOException("Não consegui abrir o arquivo")
        val tipo = when {
            comoArquivo -> Tipo.ARQUIVO
            mime.startsWith("video/") -> Tipo.VIDEO
            mime.startsWith("image/") -> Tipo.IMAGEM
            else -> Tipo.ARQUIVO
        }
        return Preparado(bytes, mime, if (tipo == Tipo.ARQUIVO) nome ?: "arquivo" else null, tipo)
    }

    private fun lerAte(ins: java.io.InputStream, limite: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = ins.read(buf)
            if (n < 0) break
            total += n
            if (total > limite) throw IOException("Arquivo grande demais (máximo 16 MB nesta versão)")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    fun abrirBitmap(ctx: Context, uri: Uri, max: Int): Bitmap {
        val opc = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opc) }
        var amostra = 1
        while (opc.outWidth / (amostra * 2) >= max || opc.outHeight / (amostra * 2) >= max) amostra *= 2
        val bmp = ctx.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = amostra })
        } ?: throw IOException("Não consegui ler a imagem")
        val giro = try {
            ctx.contentResolver.openInputStream(uri)?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (_: Exception) { 0f }
        val escala = minOf(1f, max.toFloat() / maxOf(bmp.width, bmp.height))
        if (giro == 0f && escala >= 1f) return bmp
        val m = Matrix().apply { postScale(escala, escala); postRotate(giro) }
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    }

    private fun fotoSemMetadados(ctx: Context, uri: Uri): ByteArray {
        val bmp = abrirBitmap(ctx, uri, 2048)
        return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
    }

    fun extensao(mime: String?): String =
        when (mime) {
            "image/jpeg" -> "jpg"
            "image/webp" -> "webp"
            else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(mime ?: "") ?: "bin"
        }

    fun guardar(ctx: Context, id: String, mime: String?, bytes: ByteArray): File =
        File(dirAnexos(ctx), "$id.${extensao(mime)}").apply { writeBytes(bytes) }

    private val miniaturas = android.util.LruCache<String, Bitmap>(40)

    fun miniaturaImagem(caminho: String, max: Int = 900): Bitmap? = miniaturas.get("i$max$caminho") ?: try {
        val opc = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(caminho, opc)
        var amostra = 1
        while (opc.outWidth / (amostra * 2) >= max || opc.outHeight / (amostra * 2) >= max) amostra *= 2
        BitmapFactory.decodeFile(caminho, BitmapFactory.Options().apply { inSampleSize = amostra })?.also { miniaturas.put("i$max$caminho", it) }
    } catch (_: Exception) { null }

    fun miniaturaVideo(caminho: String): Bitmap? = miniaturas.get("v$caminho") ?: try {
        ThumbnailUtils.createVideoThumbnail(File(caminho), Size(640, 640), null).also { miniaturas.put("v$caminho", it) }
    } catch (_: Exception) { null }

    /** Abre o anexo em outro app. Arquivos recebidos ganham o nome original numa cópia temporária. */
    fun abrir(ctx: Context, m: Mensagem) {
        val origem = File(m.anexo ?: return)
        val arquivo = if (m.nomeArquivo != null) {
            val dir = File(ctx.cacheDir, "abertos").apply { mkdirs() }
            val seguro = m.nomeArquivo.replace(Regex("[/\\\\:*?\"<>|]"), "_").take(80)
            File(dir, seguro).also { origem.copyTo(it, overwrite = true) }
        } else origem
        val uri = FileProvider.getUriForFile(ctx, "app.caramelo.arquivos", arquivo)
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, m.mime ?: "*/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ctx.startActivity(Intent.createChooser(intent, "Abrir com").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            android.widget.Toast.makeText(ctx, "Nenhum app para abrir isso", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    fun tamanhoLegivel(b: Long): String = when {
        b >= 1024 * 1024 -> "%.1f MB".format(b / 1024.0 / 1024.0)
        b >= 1024 -> "${b / 1024} KB"
        else -> "$b B"
    }
}
