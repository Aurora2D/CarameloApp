package app.caramelo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object Cores {
    val Caramelo = Color(0xFFE8892B)
    val CarameloEscuro = Color(0xFFB8611A)
    val Marrom = Color(0xFF2A1208)
    val MarromMedio = Color(0xFF5A3420)
    val Creme = Color(0xFFFFF8EE)
    val FundoConversa = Color(0xFFF7E8D3)
    val BalaoMeu = Color(0xFFFFD9A8)
    val BalaoDele = Color.White
    val Texto = Color(0xFF2B1A10)
    val TextoSuave = Color(0xFF8A6A55)
    val Verde = Color(0xFF2E9E5B)
    val Azul = Color(0xFF2F80ED)
    val Erro = Color(0xFFD64541)
}

private val esquema = lightColorScheme(
    primary = Cores.Caramelo,
    onPrimary = Color.White,
    secondary = Cores.Marrom,
    background = Cores.Creme,
    surface = Cores.Creme,
    onSurface = Cores.Texto,
    surfaceVariant = Color(0xFFF3E2CC),
    error = Cores.Erro,
)

@Composable
fun TemaCaramelo(conteudo: @Composable () -> Unit) = MaterialTheme(colorScheme = esquema, content = conteudo)

private val coresAvatar = listOf(
    Color(0xFFE8892B), Color(0xFF2E9E5B), Color(0xFF2F80ED), Color(0xFFD64541),
    Color(0xFF9B51E0), Color(0xFF00A3A3), Color(0xFFDB5C9E), Color(0xFF8D6E3F),
)

@Composable
fun Avatar(nome: String, tamanho: Dp = 48.dp) {
    val cor = coresAvatar[(nome.hashCode() and 0x7fffffff) % coresAvatar.size]
    Box(Modifier.size(tamanho).background(cor, CircleShape), contentAlignment = Alignment.Center) {
        Text(
            nome.trim().firstOrNull()?.uppercase() ?: "?",
            color = Color.White, fontWeight = FontWeight.Bold, fontSize = (tamanho.value * 0.42f).sp,
        )
    }
}

/** Fundo da conversa com patinhas bem clarinhas. */
fun DrawScope.patinhas() {
    val cor = Color(0x14B8611A)
    val passo = 92.dp.toPx()
    var linha = 0
    var y = 30.dp.toPx()
    while (y < size.height + passo) {
        var x = if (linha % 2 == 0) 26.dp.toPx() else 26.dp.toPx() + passo / 2
        while (x < size.width + passo) {
            rotate(if ((linha + (x / passo).toInt()) % 2 == 0) -20f else 18f, Offset(x, y)) { pata(Offset(x, y), 9.dp.toPx(), cor) }
            x += passo
        }
        y += passo * 0.8f; linha++
    }
}

private fun DrawScope.pata(c: Offset, r: Float, cor: Color) {
    drawOval(cor, Offset(c.x - r, c.y - r * 0.5f), Size(r * 2, r * 1.6f))
    val dedo = r * 0.42f
    for ((dx, dy) in listOf(-1.05f to -0.95f, -0.38f to -1.55f, 0.38f to -1.55f, 1.05f to -0.95f)) {
        drawOval(cor, Offset(c.x + dx * r - dedo, c.y + dy * r - dedo * 1.2f), Size(dedo * 2, dedo * 2.4f))
    }
}

private val hora = SimpleDateFormat("HH:mm", Locale("pt", "BR"))
private val data = SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR"))

fun horaCurta(ts: Long): String = hora.format(Date(ts))

private fun mesmoDia(a: Long, b: Long): Boolean {
    val ca = Calendar.getInstance().apply { timeInMillis = a }
    val cb = Calendar.getInstance().apply { timeInMillis = b }
    return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) && ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
}

fun diaLegivel(ts: Long): String {
    val agora = System.currentTimeMillis()
    return when {
        mesmoDia(ts, agora) -> "Hoje"
        mesmoDia(ts, agora - 86_400_000) -> "Ontem"
        else -> data.format(Date(ts))
    }
}

fun quandoNaLista(ts: Long): String = if (ts == 0L) "" else if (mesmoDia(ts, System.currentTimeMillis())) horaCurta(ts) else diaLegivel(ts)

fun mesmoDiaQue(a: Long, b: Long) = mesmoDia(a, b)

/** Canvas vazio só para o fundo de patinhas. */
@Composable
fun FundoPatinhas(modifier: Modifier) = Canvas(modifier) { drawRect(Cores.FundoConversa); patinhas() }
