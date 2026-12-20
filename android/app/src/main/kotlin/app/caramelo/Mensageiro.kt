package app.caramelo

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Envio e recebimento.
 *
 * Envelope (o que o servidor vê): HPKE( {p: <carga JSON>, s: assinatura Ed25519, a: chave de assinatura} ).
 * A assinatura cobre "caramelo-msg|" + carga, e a carga diz para quem é: não dá para reaproveitar
 * uma mensagem assinada mandando para outra pessoa. O servidor não sabe quem mandou.
 *
 * Tipos de carga:
 *  - de conversa: texto, figurinha, imagem, video, audio, arquivo, acao (podem ter "resposta": id citado);
 *  - de controle: recibo (chegou), lido, reacao, editar, apagar, digitando (efêmero, não fica no servidor).
 *
 * Se não der para cifrar ou enviar, a mensagem fica guardada no aparelho como "falhou" e é
 * reenviada depois. Nunca existe envio sem cifra.
 */
class Mensageiro private constructor(private val ctx: Context) {

    val banco = Banco(ctx)
    private val prefs: SharedPreferences = ctx.getSharedPreferences("caramelo", Context.MODE_PRIVATE)
    val chaves: Chaves by lazy { Chaves.doAparelho(ctx) }

    private val _versao = MutableStateFlow(0L)
    /** Muda sempre que algo novo aparece no banco: as telas recarregam. */
    val versao: StateFlow<Long> = _versao
    private val _online = MutableStateFlow<Boolean?>(null)
    val online: StateFlow<Boolean?> = _online
    private val _digitando = MutableStateFlow<Map<String, Long>>(emptyMap())
    /** contato -> até quando mostrar "digitando…" */
    val digitando: StateFlow<Map<String, Long>> = _digitando
    private val _acoes = MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 8)
    /** (contato, id da ação) que acabou de chegar: a conversa aberta toca a animação. */
    val acoes: SharedFlow<Pair<String, String>> = _acoes

    private fun mudou() { _versao.value = _versao.value + 1 }

    val servidor: String get() = prefs.getString("servidor", "").orEmpty()
    val usuario: String get() = prefs.getString("usuario", "").orEmpty()
    val nome: String get() = prefs.getString("nome", "").orEmpty()
    val cadastrado: Boolean get() = prefs.getBoolean("cadastrado", false)

    private fun rede() = Rede(servidor)

    // ---------------- conta ----------------

    suspend fun cadastrar(servidor: String, usuario: String, nome: String) = withContext(Dispatchers.IO) {
        val u = usuario.trim().removePrefix("@").lowercase()
        val base = servidor.trim().trimEnd('/').let { if (it.startsWith("http")) it else "http://$it" }
        val ts = System.currentTimeMillis()
        val cifra = b64(chaves.cifraPublica)
        val assina = b64(chaves.assinaPublica)
        Rede(base).post("/v1/contas", JSONObject().apply {
            put("usuario", u); put("cifra", cifra); put("assina", assina); put("ts", ts)
            put("sig", chaves.assinar("caramelo-registro|$u|$cifra|$assina|$ts"))
        })
        prefs.edit().putString("servidor", base).putString("usuario", u).putString("nome", nome.trim().ifBlank { u })
            .putBoolean("cadastrado", true).apply()
        mudou()
    }

    fun mudarNome(novo: String) { prefs.edit().putString("nome", novo.trim().ifBlank { usuario }).apply(); mudou() }

    fun mudarServidor(novo: String) {
        prefs.edit().putString("servidor", novo.trim().trimEnd('/').let { if (it.startsWith("http")) it else "http://$it" }).apply()
        mudou()
    }

    private fun assinado(acao: String, extra: String = ""): JSONObject {
        val ts = System.currentTimeMillis()
        return JSONObject().apply {
            put("usuario", usuario); put("ts", ts); put("sig", chaves.assinar("caramelo-$acao|$usuario|$ts$extra"))
        }
    }

    // ---------------- contatos ----------------

    /** Procura o @ no servidor e guarda as chaves dele. */
    suspend fun adicionarContato(alvo: String): Contato = withContext(Dispatchers.IO) {
        val u = alvo.trim().removePrefix("@").lowercase()
        if (u == usuario) throw IOException("Esse é você! 🐶")
        banco.contato(u)?.let { return@withContext it }
        val j = rede().conta(u)
        banco.salvarContato(u, u, deB64(j.getString("cifra")), deB64(j.getString("assina")))
        mudou()
        banco.contato(u)!!
    }

    fun codigoSeguranca(c: Contato) = Chaves.codigoSeguranca(usuario, chaves.assinaPublica, c.usuario, c.assina)

    fun dispensarAvisoChave(usuario: String) { banco.marcarChaveMudou(usuario, false); mudou() }

    fun apagarConversa(usuario: String) {
        banco.apagarConversa(usuario).forEach { File(it).delete() }
        mudou()
    }

    // ---------------- enviar ----------------

    fun enviarTexto(para: String, texto: String, resposta: String? = null) =
        novaMinha(para, Tipo.TEXTO, texto = texto.trim(), resposta = resposta)

    /** Figurinha feita pela pessoa: vai a imagem junto, e quem recebe pode salvar nas dele. */
    fun enviarFigurinha(para: String, arquivo: File, resposta: String? = null) {
        val id = novoId()
        val dest = File(Midia.dirAnexos(ctx), "$id.webp").also { arquivo.copyTo(it, overwrite = true) }
        novaMinha(para, Tipo.FIGURINHA, id = id, anexo = dest.path, mime = "image/webp", tamanho = dest.length(), resposta = resposta)
    }

    fun enviarAnexo(para: String, p: Midia.Preparado, legenda: String?, resposta: String? = null) {
        val id = novoId()
        val f = Midia.guardar(ctx, id, p.mime, p.bytes)
        novaMinha(
            para, p.tipo, id = id, texto = legenda?.trim()?.ifBlank { null }, anexo = f.path, mime = p.mime,
            nomeArquivo = p.nome, tamanho = f.length(), resposta = resposta,
        )
    }

    fun enviarAudio(para: String, arquivo: File, duracaoMs: Long, resposta: String? = null) {
        val id = novoId()
        val dest = File(Midia.dirAnexos(ctx), "$id.m4a")
        arquivo.copyTo(dest, overwrite = true); arquivo.delete()
        novaMinha(para, Tipo.AUDIO, id = id, anexo = dest.path, mime = "audio/mp4", tamanho = dest.length(), duracaoMs = duracaoMs, resposta = resposta)
    }

    fun enviarAcao(para: String, acao: String) = novaMinha(para, Tipo.ACAO, texto = acao)

    fun reenviar() { escopo.launch { enviarPendentes() } }

    // ---------------- editar, apagar, reagir, lida, digitando ----------------

    fun editar(id: String, texto: String) {
        val m = banco.mensagem(id) ?: return
        if (!m.minha || m.apagada || texto.isBlank()) return
        banco.editar(id, texto.trim())
        // Se ainda nem saiu, vai já com o texto novo; senão, manda o aviso de edição.
        if (m.estado != Estado.PENDENTE && m.estado != Estado.FALHOU) controle(m.contato, "editar") { put("alvo", id); put("texto", texto.trim()) }
        mudou()
    }

    /** Para todos: some nos dois celulares. Só as minhas. */
    fun apagarParaTodos(id: String) {
        val m = banco.mensagem(id) ?: return
        if (!m.minha) return
        banco.marcarApagada(id)?.let { File(it).delete() }
        if (m.estado != Estado.PENDENTE && m.estado != Estado.FALHOU) controle(m.contato, "apagar") { put("alvo", id) }
        mudou()
    }

    fun apagarParaMim(id: String) {
        banco.remover(id)?.let { File(it).delete() }
        mudou()
    }

    /** Uma reação por pessoa por mensagem. Tocar no mesmo emoji de novo tira a reação. */
    fun reagir(id: String, emoji: String) {
        val m = banco.mensagem(id) ?: return
        if (m.apagada) return
        val novo = if (m.reacaoMinha == emoji) null else emoji
        banco.reagir(id, minha = true, emoji = novo)
        controle(m.contato, "reacao") { put("alvo", id); put("emoji", novo ?: "") }
        mudou()
    }

    /** Chamado quando a conversa está na tela. */
    fun marcarLidas(contato: String) {
        val ids = banco.marcarLidas(contato)
        if (ids.isEmpty()) return
        controle(contato, "lido") { put("ids", JSONArray(ids)) }
        Avisos.limpar(ctx)
        mudou()
    }

    @Volatile private var ultimoDigitando = 0L
    fun estouDigitando(contato: String) {
        val agora = System.currentTimeMillis()
        if (agora - ultimoDigitando < 4_000) return
        ultimoDigitando = agora
        escopo.launch {
            val c = banco.contato(contato) ?: return@launch
            try { entregar(c, carga(c.usuario, "digitando"), efemero = true) } catch (_: Exception) { }
        }
    }

    private fun novoId() = UUID.randomUUID().toString()

    private fun carga(para: String, tipo: String, id: String = novoId()) = JSONObject().apply {
        put("v", 2); put("id", id); put("de", usuario); put("nome", nome); put("para", para)
        put("ts", System.currentTimeMillis()); put("tipo", tipo)
    }

    private fun controle(para: String, tipo: String, preencher: JSONObject.() -> Unit) {
        val c = carga(para, tipo).apply(preencher)
        banco.enfileirarControle(c.getString("id"), para, c.toString())
        escopo.launch { enviarPendentes() }
    }

    private fun novaMinha(
        para: String, tipo: String, id: String = novoId(), texto: String? = null, anexo: String? = null,
        mime: String? = null, nomeArquivo: String? = null, tamanho: Long = 0, resposta: String? = null, duracaoMs: Long = 0,
    ) {
        banco.inserir(
            Mensagem(id, para, true, tipo, texto, anexo, mime, nomeArquivo, tamanho, null, System.currentTimeMillis(), Estado.PENDENTE,
                resposta = resposta, duracaoMs = duracaoMs)
        )
        mudou()
        escopo.launch { enviarPendentes() }
    }

    private val travaEnvio = Mutex()

    suspend fun enviarPendentes() = withContext(Dispatchers.IO) {
        if (!cadastrado) return@withContext
        travaEnvio.withLock {
            for (m in banco.aEnviar()) {
                val c = banco.contato(m.contato) ?: continue
                try {
                    val carga = carga(c.usuario, m.tipo, m.id).apply {
                        put("ts", m.ts)
                        m.texto?.let { put("texto", it) }
                        m.mime?.let { put("mime", it) }
                        m.nomeArquivo?.let { put("nomeArquivo", it) }
                        m.resposta?.let { put("resposta", it) }
                        if (m.duracaoMs > 0) put("duracao", m.duracaoMs)
                        m.anexo?.let { put("dados", b64(File(it).readBytes())) }
                    }
                    entregar(c, carga)
                    banco.mudarEstado(m.id, Estado.ENVIADA)
                    _online.value = true
                } catch (e: ErroServidor) {
                    banco.mudarEstado(m.id, Estado.FALHOU)
                    if (e.status >= 500) _online.value = false
                } catch (e: Exception) {
                    banco.mudarEstado(m.id, Estado.FALHOU)
                    _online.value = false
                }
                mudou()
            }
            for ((id, para, cargaTxt) in banco.controles()) {
                val c = banco.contato(para)
                if (c == null) { banco.removerControle(id); continue }
                try {
                    entregar(c, JSONObject(cargaTxt))
                    banco.removerControle(id)
                } catch (e: ErroServidor) {
                    if (e.status in 400..499 && e.status != 429) banco.removerControle(id) // recusado de vez
                    else break
                } catch (_: Exception) {
                    _online.value = false
                    break // sem rede: tenta tudo de novo depois, na mesma ordem
                }
            }
        }
    }

    private fun entregar(c: Contato, carga: JSONObject, efemero: Boolean = false) {
        val p = carga.toString()
        val externo = JSONObject().apply {
            put("p", p)
            put("s", b64(chaves.assinar("caramelo-msg|$p".toByteArray())))
            put("a", b64(chaves.assinaPublica))
        }
        val envelope = Chaves.selar(c.cifra, externo.toString().toByteArray())
        rede().post("/v1/enviar", JSONObject().apply {
            put("para", c.usuario); put("dados", b64(envelope)); if (efemero) put("efemero", true)
        }, 60_000)
    }

    // ---------------- receber ----------------

    /** O que um envelope trouxe. */
    private class Chegada(val de: String, val id: String, val nova: Boolean)

    /** Busca a caixa uma vez. Devolve quantas mensagens novas de pessoas chegaram. */
    suspend fun receber(esperar: Boolean): Int = withContext(Dispatchers.IO) {
        if (!cadastrado) return@withContext 0
        val r = rede().post("/v1/caixa", assinado("caixa").put("esperar", esperar), if (esperar) 40_000 else 20_000)
        _online.value = true
        val lista = r.optJSONArray("mensagens") ?: JSONArray()
        if (lista.length() == 0) return@withContext 0
        val ids = mutableListOf<String>()
        var novas = 0
        val recibos = mutableMapOf<String, MutableList<String>>()
        for (i in 0 until lista.length()) {
            val item = lista.getJSONObject(i)
            ids += item.getString("id")
            try {
                processar(deB64(item.getString("dados")))?.let { ch ->
                    if (ch.nova) novas++
                    recibos.getOrPut(ch.de) { mutableListOf() } += ch.id
                }
            } catch (e: Exception) {
                // Envelope que não abre ou assinatura que não confere: descartado, nunca mostrado.
                android.util.Log.w("Caramelo", "envelope descartado: ${e.message}")
            }
        }
        val idsTxt = ids.joinToString(",")
        rede().post("/v1/confirmar", assinado("confirma", "|$idsTxt").put("ids", JSONArray(ids)))
        for ((de, idsMsg) in recibos) {
            banco.contato(de)?.let { c ->
                try { entregar(c, carga(de, "recibo").put("ids", JSONArray(idsMsg))) } catch (_: Exception) { /* recibo é cortesia: se falhar, fica o ✓ */ }
            }
        }
        mudou()
        novas
    }

    /** Abre um envelope. Devolve a chegada se for mensagem de conversa (que ganha recibo de entrega). */
    private fun processar(envelope: ByteArray): Chegada? {
        val externo = JSONObject(chaves.abrir(envelope).decodeToString())
        val p = externo.getString("p")
        val sig = deB64(externo.getString("s"))
        val assina = deB64(externo.getString("a"))
        if (!Chaves.conferir(assina, "caramelo-msg|$p".toByteArray(), sig)) throw SecurityException("assinatura não confere")
        val carga = JSONObject(p)
        if (carga.getString("para") != usuario) throw SecurityException("não era para mim")
        val de = carga.getString("de")
        val nomeDe = carga.optString("nome", de).take(40).ifBlank { de }

        var c = banco.contato(de)
        if (c == null || !c.assina.contentEquals(assina)) {
            // Remetente novo ou com chave nova: o servidor tem de confirmar que essa chave é mesmo do @.
            val j = rede().conta(de)
            val assinaServ = deB64(j.getString("assina"))
            if (!assinaServ.contentEquals(assina)) throw SecurityException("chave não bate com a conta")
            if (c == null) banco.salvarContato(de, nomeDe, deB64(j.getString("cifra")), assinaServ)
            else { banco.trocarChaves(de, deB64(j.getString("cifra")), assinaServ); banco.marcarChaveMudou(de, true) }
            c = banco.contato(de)!!
        }
        if (c.nome != nomeDe) banco.renomearContato(de, nomeDe)

        /** Mensagem citada por um controle: tem de ser desta conversa. */
        fun alvo(minha: Boolean?): Mensagem? = banco.mensagem(carga.optString("alvo"))?.takeIf { it.contato == de && (minha == null || it.minha == minha) }

        when (val tipo = carga.getString("tipo")) {
            "recibo", "lido" -> {
                val ids = carga.optJSONArray("ids") ?: JSONArray()
                for (i in 0 until ids.length()) {
                    val id = ids.getString(i)
                    if (banco.mensagem(id)?.let { it.contato == de && it.minha } == true) banco.mudarEstado(id, if (tipo == "lido") Estado.LIDA else Estado.ENTREGUE)
                }
                return null
            }
            "digitando" -> {
                _digitando.value = _digitando.value + (de to System.currentTimeMillis() + 6_000)
                return null
            }
            "reacao" -> {
                alvo(null)?.let { banco.reagir(it.id, minha = false, emoji = carga.optString("emoji").ifBlank { null }?.take(16)) }
                return null
            }
            "editar" -> {
                // Só quem mandou edita (do lado de cá, a mensagem é "dele").
                alvo(minha = false)?.let { if (it.tipo == Tipo.TEXTO || it.texto != null) banco.editar(it.id, carga.optString("texto").take(20_000)) }
                return null
            }
            "apagar" -> {
                alvo(minha = false)?.let { banco.marcarApagada(it.id)?.let { a -> File(a).delete() } }
                return null
            }
            else -> {
                val id = carga.getString("id")
                if (banco.mensagem(id) != null) return Chegada(de, id, nova = false) // repetida: só confirma de novo
                val mime = carga.optString("mime").ifBlank { null }
                val anexo = carga.optString("dados").ifBlank { null }?.let { Midia.guardar(ctx, id, mime, deB64(it)) }
                val conhecido = tipo in Tipo.DE_CONVERSA
                val tipoOk = if (conhecido) tipo else Tipo.TEXTO
                banco.inserir(
                    Mensagem(
                        id = id, contato = de, minha = false, tipo = tipoOk,
                        texto = carga.optString("texto").ifBlank { null }?.take(20_000)
                            ?: if (!conhecido) "(mensagem de um tipo que esta versão não conhece: atualize o Caramelo)" else null,
                        anexo = anexo?.path, mime = mime, nomeArquivo = carga.optString("nomeArquivo").ifBlank { null }?.take(120),
                        tamanho = anexo?.length() ?: 0, figurinha = carga.optString("figurinha").ifBlank { null },
                        // Hora de chegada no aparelho (não confiamos no relógio de quem mandou para ordenar)
                        ts = System.currentTimeMillis(), estado = Estado.RECEBIDA,
                        resposta = carga.optString("resposta").ifBlank { null },
                        duracaoMs = carga.optLong("duracao", 0).coerceIn(0, 24 * 3600_000L),
                    )
                )
                _digitando.value = _digitando.value - de
                if (tipoOk == Tipo.ACAO) carga.optString("texto").let { a -> if (Acoes.porId(a) != null) _acoes.tryEmit(de to a) }
                return Chegada(de, id, nova = true)
            }
        }
    }

    // ---------------- laço enquanto o app está aberto ----------------

    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var laco: Job? = null
    @Volatile var conversaAberta: String? = null

    fun ligar() {
        if (laco?.isActive == true || !cadastrado) return
        laco = escopo.launch {
            var espera = 2_000L
            while (isActive) {
                try {
                    enviarPendentes()
                    val n = receber(esperar = true)
                    if (n > 0 && conversaAberta == null) Avisos.mostrar(ctx, banco.totalNaoLidas())
                    espera = 2_000L
                } catch (e: Exception) {
                    _online.value = false
                    delay(espera)
                    espera = (espera * 2).coerceAtMost(60_000L)
                }
            }
        }
    }

    fun desligar() { laco?.cancel(); laco = null }

    companion object {
        @Volatile private var inst: Mensageiro? = null
        fun de(ctx: Context): Mensageiro = inst ?: synchronized(this) { inst ?: Mensageiro(ctx.applicationContext).also { inst = it } }
    }
}
