package app.caramelo

/** Ações: animações de tela cheia que tocam nos dois celulares. */
object Acoes {
    class Acao(val id: String, val nome: String, val emoji: String, val duracaoMs: Int)

    val todas = listOf(
        Acao("medo", "Medo", "👻", 6000),
        Acao("risadas", "Risadas", "😂", 6000),
        Acao("xingar", "Xingar", "🤬", 6000),
        Acao("inferno", "Inferno", "⛈️", 4000),
    )

    fun porId(id: String?) = todas.firstOrNull { it.id == id }
}

/** Reações: 20 emojis do sistema. */
val EMOJIS_REACAO = listOf(
    "😂", "❤️", "😍", "😉", "😊", "🙏", "💕", "😭", "😘", "👍",
    "😅", "👏", "🥰", "🔥", "😁", "😎", "🤔", "😢", "😮", "🎉",
)
