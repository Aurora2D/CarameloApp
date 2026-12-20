package app.caramelo

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Estados de uma mensagem minha. */
object Estado {
    const val PENDENTE = 0     // ainda no aparelho, tentando enviar
    const val ENVIADA = 1      // o servidor recebeu (✓)
    const val ENTREGUE = 2     // chegou no celular da pessoa (✓✓)
    const val FALHOU = 3       // não deu; tenta de novo quando a rede voltar
    const val LIDA = 4         // a pessoa abriu a conversa (✓✓ azul)
    const val RECEBIDA = 10    // mensagem de outra pessoa
}

object Tipo {
    const val TEXTO = "texto"
    const val FIGURINHA = "figurinha"
    const val IMAGEM = "imagem"
    const val VIDEO = "video"
    const val AUDIO = "audio"
    const val ARQUIVO = "arquivo"
    const val ACAO = "acao"
    val DE_CONVERSA = setOf(TEXTO, FIGURINHA, IMAGEM, VIDEO, AUDIO, ARQUIVO, ACAO)
}

data class Contato(
    val usuario: String,
    val nome: String,
    val cifra: ByteArray,
    val assina: ByteArray,
    val ultimaTs: Long,
    val ultimaPrevia: String,
    val naoLidas: Int,
    val chaveMudou: Boolean,
)

data class Mensagem(
    val id: String,
    val contato: String,
    val minha: Boolean,
    val tipo: String,
    /** texto, legenda ou, numa ação, o nome dela (medo, risadas…) */
    val texto: String?,
    /** caminho do anexo (imagem, vídeo, áudio, arquivo ou figurinha) dentro do app */
    val anexo: String?,
    val mime: String?,
    val nomeArquivo: String?,
    val tamanho: Long,
    /** figurinha dos pacotes antigos (v0.1): "pacote/figura". Hoje só aparece a legenda. */
    val figurinha: String?,
    val ts: Long,
    val estado: Int,
    val resposta: String? = null,
    val editada: Boolean = false,
    val apagada: Boolean = false,
    val reacaoMinha: String? = null,
    val reacaoDele: String? = null,
    val duracaoMs: Long = 0,
    val entregueEm: Long = 0,
    val lidaEm: Long = 0,
)

class Banco(ctx: Context) : SQLiteOpenHelper(ctx, "caramelo.db", null, 2) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE contatos(
                usuario TEXT PRIMARY KEY, nome TEXT NOT NULL, cifra BLOB NOT NULL, assina BLOB NOT NULL,
                ultima_ts INTEGER NOT NULL DEFAULT 0, previa TEXT NOT NULL DEFAULT '', chave_mudou INTEGER NOT NULL DEFAULT 0)"""
        )
        db.execSQL(
            """CREATE TABLE mensagens(
                id TEXT PRIMARY KEY, contato TEXT NOT NULL, minha INTEGER NOT NULL, tipo TEXT NOT NULL,
                texto TEXT, anexo TEXT, mime TEXT, nome_arquivo TEXT, tamanho INTEGER NOT NULL DEFAULT 0,
                figurinha TEXT, ts INTEGER NOT NULL, estado INTEGER NOT NULL, lida INTEGER NOT NULL DEFAULT 0)"""
        )
        db.execSQL("CREATE INDEX msg_contato ON mensagens(contato, ts)")
        onUpgrade(db, 1, 2)
    }

    /** Só acrescenta colunas: nada do que já existe (conversas, figurinhas) é apagado. */
    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        if (old < 2) {
            for (col in listOf(
                "resposta TEXT", "editada INTEGER NOT NULL DEFAULT 0", "apagada INTEGER NOT NULL DEFAULT 0",
                "reacao_minha TEXT", "reacao_dele TEXT", "duracao INTEGER NOT NULL DEFAULT 0",
                "entregue_em INTEGER NOT NULL DEFAULT 0", "lida_em INTEGER NOT NULL DEFAULT 0",
            )) db.execSQL("ALTER TABLE mensagens ADD COLUMN $col")
            // Avisos de controle (reação, edição, apagar, lida) esperando para sair, já com a carga pronta.
            db.execSQL("CREATE TABLE controles(id TEXT PRIMARY KEY, para TEXT NOT NULL, carga TEXT NOT NULL, ts INTEGER NOT NULL)")
        }
    }

    // ---------- contatos ----------

    fun salvarContato(usuario: String, nome: String, cifra: ByteArray, assina: ByteArray) {
        val v = ContentValues().apply {
            put("usuario", usuario); put("nome", nome); put("cifra", cifra); put("assina", assina)
        }
        val db = writableDatabase
        if (db.update("contatos", v, "usuario=?", arrayOf(usuario)) == 0) db.insert("contatos", null, v)
    }

    fun renomearContato(usuario: String, nome: String) {
        writableDatabase.update("contatos", ContentValues().apply { put("nome", nome) }, "usuario=?", arrayOf(usuario))
    }

    fun marcarChaveMudou(usuario: String, mudou: Boolean) {
        writableDatabase.update("contatos", ContentValues().apply { put("chave_mudou", if (mudou) 1 else 0) }, "usuario=?", arrayOf(usuario))
    }

    fun trocarChaves(usuario: String, cifra: ByteArray, assina: ByteArray) {
        writableDatabase.update("contatos", ContentValues().apply {
            put("cifra", cifra); put("assina", assina); put("chave_mudou", 0)
        }, "usuario=?", arrayOf(usuario))
    }

    fun contato(usuario: String): Contato? = contatos("c.usuario=?", arrayOf(usuario)).firstOrNull()

    fun contatos(onde: String? = null, args: Array<String>? = null): List<Contato> {
        val sql = """SELECT c.usuario, c.nome, c.cifra, c.assina, c.ultima_ts, c.previa, c.chave_mudou,
            (SELECT COUNT(*) FROM mensagens m WHERE m.contato=c.usuario AND m.minha=0 AND m.lida=0)
            FROM contatos c ${if (onde != null) "WHERE $onde" else ""} ORDER BY c.ultima_ts DESC, c.nome"""
        return readableDatabase.rawQuery(sql, args).use { c ->
            buildList {
                while (c.moveToNext()) add(
                    Contato(c.getString(0), c.getString(1), c.getBlob(2), c.getBlob(3), c.getLong(4), c.getString(5), c.getInt(7), c.getInt(6) == 1)
                )
            }
        }
    }

    fun apagarConversa(usuario: String): List<String> {
        val anexos = readableDatabase.rawQuery("SELECT anexo FROM mensagens WHERE contato=? AND anexo IS NOT NULL", arrayOf(usuario)).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }
        writableDatabase.delete("mensagens", "contato=?", arrayOf(usuario))
        writableDatabase.update("contatos", ContentValues().apply { put("previa", "") }, "usuario=?", arrayOf(usuario))
        return anexos
    }

    // ---------- fila de controles ----------

    fun enfileirarControle(id: String, para: String, carga: String) {
        writableDatabase.insert("controles", null, ContentValues().apply {
            put("id", id); put("para", para); put("carga", carga); put("ts", System.currentTimeMillis())
        })
    }

    /** (id, para, carga) na ordem em que foram criados. */
    fun controles(): List<Triple<String, String, String>> =
        readableDatabase.rawQuery("SELECT id, para, carga FROM controles ORDER BY ts, rowid", null).use { c ->
            buildList { while (c.moveToNext()) add(Triple(c.getString(0), c.getString(1), c.getString(2))) }
        }

    fun removerControle(id: String) { writableDatabase.delete("controles", "id=?", arrayOf(id)) }

    // ---------- mensagens ----------

    fun inserir(m: Mensagem): Boolean {
        val v = ContentValues().apply {
            put("id", m.id); put("contato", m.contato); put("minha", if (m.minha) 1 else 0); put("tipo", m.tipo)
            put("texto", m.texto); put("anexo", m.anexo); put("mime", m.mime); put("nome_arquivo", m.nomeArquivo)
            put("tamanho", m.tamanho); put("figurinha", m.figurinha); put("ts", m.ts); put("estado", m.estado)
            put("lida", if (m.minha) 1 else 0); put("resposta", m.resposta); put("duracao", m.duracaoMs)
        }
        val ok = writableDatabase.insertWithOnConflict("mensagens", null, v, SQLiteDatabase.CONFLICT_IGNORE) != -1L
        if (ok) atualizarPrevia(m.contato)
        return ok
    }

    private fun atualizarPrevia(contato: String) {
        val ultima = readableDatabase.rawQuery("SELECT * FROM mensagens WHERE contato=? ORDER BY ts DESC, rowid DESC LIMIT 1", arrayOf(contato)).use { lerMensagens(it).firstOrNull() }
        writableDatabase.update("contatos", ContentValues().apply {
            put("previa", ultima?.let { previa(it) } ?: "")
            if (ultima != null) put("ultima_ts", ultima.ts)
        }, "usuario=?", arrayOf(contato))
    }

    fun mudarEstado(id: String, estado: Int) {
        // Só avança: pendente/falhou -> enviada -> entregue -> lida. "Falhou" só vale para quem ainda estava pendente.
        val antes = when (estado) {
            Estado.ENVIADA -> "0,3"
            Estado.ENTREGUE -> "0,1,3"
            Estado.LIDA -> "0,1,2,3"
            Estado.FALHOU -> "0"
            else -> "0,3"
        }
        val v = ContentValues().apply {
            put("estado", estado)
            if (estado == Estado.ENTREGUE) put("entregue_em", System.currentTimeMillis())
            if (estado == Estado.LIDA) put("lida_em", System.currentTimeMillis())
        }
        val n = writableDatabase.update("mensagens", v, "id=? AND minha=1 AND estado IN ($antes)", arrayOf(id))
        // Lida sem ter passado por "entregue": marca a entrega na mesma hora.
        if (n > 0 && estado == Estado.LIDA) writableDatabase.execSQL("UPDATE mensagens SET entregue_em=lida_em WHERE id=? AND entregue_em=0", arrayOf(id))
    }

    /** Marca como lidas e devolve os ids (para mandar o aviso de "lida" para quem enviou). */
    fun marcarLidas(contato: String): List<String> {
        val ids = readableDatabase.rawQuery("SELECT id FROM mensagens WHERE contato=? AND minha=0 AND lida=0", arrayOf(contato)).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }
        if (ids.isNotEmpty()) writableDatabase.update("mensagens", ContentValues().apply { put("lida", 1) }, "contato=? AND lida=0", arrayOf(contato))
        return ids
    }

    fun editar(id: String, texto: String) {
        writableDatabase.update("mensagens", ContentValues().apply { put("texto", texto); put("editada", 1) }, "id=? AND apagada=0", arrayOf(id))
        mensagem(id)?.let { atualizarPrevia(it.contato) }
    }

    /** Vira "mensagem apagada": some o conteúdo, fica o lugar dela na conversa. Devolve o anexo para apagar do disco. */
    fun marcarApagada(id: String): String? {
        val m = mensagem(id) ?: return null
        writableDatabase.update("mensagens", ContentValues().apply {
            put("apagada", 1); putNull("texto"); putNull("anexo"); putNull("figurinha"); putNull("nome_arquivo"); put("tamanho", 0)
            putNull("reacao_minha"); putNull("reacao_dele")
        }, "id=?", arrayOf(id))
        atualizarPrevia(m.contato)
        return m.anexo
    }

    /** Some da conversa (só neste celular). */
    fun remover(id: String): String? {
        val m = mensagem(id) ?: return null
        writableDatabase.delete("mensagens", "id=?", arrayOf(id))
        atualizarPrevia(m.contato)
        return m.anexo
    }

    fun reagir(id: String, minha: Boolean, emoji: String?) {
        writableDatabase.update("mensagens", ContentValues().apply {
            if (emoji == null) putNull(if (minha) "reacao_minha" else "reacao_dele") else put(if (minha) "reacao_minha" else "reacao_dele", emoji)
        }, "id=? AND apagada=0", arrayOf(id))
    }

    fun mensagens(contato: String): List<Mensagem> =
        readableDatabase.rawQuery("SELECT * FROM mensagens WHERE contato=? ORDER BY ts, rowid", arrayOf(contato)).use { lerMensagens(it) }

    fun midias(contato: String): List<Mensagem> =
        readableDatabase.rawQuery(
            "SELECT * FROM mensagens WHERE contato=? AND apagada=0 AND anexo IS NOT NULL AND tipo IN ('imagem','video') ORDER BY ts DESC",
            arrayOf(contato),
        ).use { lerMensagens(it) }

    fun mensagem(id: String): Mensagem? =
        readableDatabase.rawQuery("SELECT * FROM mensagens WHERE id=?", arrayOf(id)).use { lerMensagens(it).firstOrNull() }

    fun aEnviar(): List<Mensagem> =
        readableDatabase.rawQuery("SELECT * FROM mensagens WHERE minha=1 AND estado IN (0,3) AND apagada=0 ORDER BY ts", null).use { lerMensagens(it) }

    fun totalNaoLidas(): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM mensagens WHERE minha=0 AND lida=0", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    private fun lerMensagens(c: Cursor): List<Mensagem> = buildList {
        fun s(n: String) = c.getColumnIndexOrThrow(n).let { if (c.isNull(it)) null else c.getString(it) }
        fun l(n: String) = c.getLong(c.getColumnIndexOrThrow(n))
        while (c.moveToNext()) add(
            Mensagem(
                id = s("id")!!, contato = s("contato")!!, minha = l("minha") == 1L,
                tipo = s("tipo")!!, texto = s("texto"), anexo = s("anexo"), mime = s("mime"), nomeArquivo = s("nome_arquivo"),
                tamanho = l("tamanho"), figurinha = s("figurinha"), ts = l("ts"), estado = l("estado").toInt(),
                resposta = s("resposta"), editada = l("editada") == 1L, apagada = l("apagada") == 1L,
                reacaoMinha = s("reacao_minha"), reacaoDele = s("reacao_dele"), duracaoMs = l("duracao"),
                entregueEm = l("entregue_em"), lidaEm = l("lida_em"),
            )
        )
    }

    companion object {
        fun previa(m: Mensagem): String = when {
            m.apagada -> "🚫 Mensagem apagada"
            else -> when (m.tipo) {
                Tipo.TEXTO -> m.texto.orEmpty()
                Tipo.FIGURINHA -> "🐶 Figurinha"
                Tipo.IMAGEM -> "📷 Foto" + (m.texto?.takeIf { it.isNotBlank() }?.let { ": $it" } ?: "")
                Tipo.VIDEO -> "🎬 Vídeo" + (m.texto?.takeIf { it.isNotBlank() }?.let { ": $it" } ?: "")
                Tipo.AUDIO -> "🎤 Áudio"
                Tipo.ACAO -> "✨ " + (Acoes.porId(m.texto)?.nome ?: "Ação")
                else -> "📄 " + (m.nomeArquivo ?: "Arquivo")
            }
        }.let { if (m.minha) "Você: $it" else it }.take(120)
    }
}
