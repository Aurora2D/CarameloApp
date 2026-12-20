package app.caramelo

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/** Gravação de áudio (AAC em .m4a), como mensagem de voz. */
class Gravador(private val ctx: Context) {
    private var rec: MediaRecorder? = null
    private var arquivo: File? = null
    private var inicio = 0L

    val gravando get() = rec != null
    val decorridoMs get() = if (rec != null) System.currentTimeMillis() - inicio else 0

    fun comecar() {
        val f = File(File(ctx.cacheDir, "gravacoes").apply { mkdirs() }, "gravacao-${System.currentTimeMillis()}.m4a")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else @Suppress("DEPRECATION") MediaRecorder()
        r.setAudioSource(MediaRecorder.AudioSource.MIC)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        r.setAudioChannels(1)
        r.setAudioSamplingRate(44_100)
        r.setAudioEncodingBitRate(64_000)
        r.setMaxDuration(15 * 60 * 1000)
        r.setOutputFile(f.path)
        r.prepare()
        r.start()
        rec = r; arquivo = f; inicio = System.currentTimeMillis()
    }

    /** Para e devolve (arquivo, duração). Null se ficou curto demais ou deu erro. */
    fun parar(): Pair<File, Long>? {
        val r = rec ?: return null
        val dur = System.currentTimeMillis() - inicio
        rec = null
        val ok = try { r.stop(); true } catch (_: Exception) { false } finally { r.release() }
        val f = arquivo ?: return null
        if (!ok || dur < 700) { f.delete(); return null }
        return f to dur
    }

    fun cancelar() {
        val r = rec ?: return
        rec = null
        try { r.stop() } catch (_: Exception) { }
        r.release()
        arquivo?.delete()
    }
}

/** Um áudio tocando por vez, no app todo. */
object Tocador {
    data class Estado(val id: String? = null, val tocando: Boolean = false, val posicaoMs: Int = 0, val duracaoMs: Int = 0)

    private val _estado = MutableStateFlow(Estado())
    val estado: StateFlow<Estado> = _estado
    private var mp: MediaPlayer? = null
    private var laco: Job? = null
    private val escopo = CoroutineScope(Dispatchers.Main)

    fun alternar(id: String, caminho: String) {
        val atual = _estado.value
        val p = mp
        if (atual.id == id && p != null) {
            if (p.isPlaying) { p.pause(); _estado.value = atual.copy(tocando = false) }
            else { p.start(); _estado.value = atual.copy(tocando = true); acompanhar() }
            return
        }
        parar()
        val novo = MediaPlayer()
        try {
            novo.setDataSource(caminho)
            novo.prepare()
        } catch (_: Exception) { novo.release(); return }
        novo.setOnCompletionListener { parar() }
        novo.start()
        mp = novo
        _estado.value = Estado(id, true, 0, novo.duration)
        acompanhar()
    }

    fun buscar(fracao: Float) {
        val p = mp ?: return
        p.seekTo((p.duration * fracao.coerceIn(0f, 1f)).toInt())
        _estado.value = _estado.value.copy(posicaoMs = p.currentPosition)
    }

    fun parar() {
        laco?.cancel()
        mp?.let { try { it.stop() } catch (_: Exception) { }; it.release() }
        mp = null
        _estado.value = Estado()
    }

    private fun acompanhar() {
        laco?.cancel()
        laco = escopo.launch {
            while (isActive) {
                val p = mp ?: break
                _estado.value = _estado.value.copy(posicaoMs = p.currentPosition, tocando = p.isPlaying)
                delay(150)
            }
        }
    }
}
