package app.caramelo.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import app.caramelo.Acoes
import app.caramelo.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * As 4 Ações (Medo, Risadas, Xingar, Inferno), nas cores do Caramelo.
 * Tocam por cima da conversa; [tremor] sacode a conversa (Inferno). Ao terminar, chama [fim].
 */
@Composable
fun AnimacaoAcao(acao: String, tremor: (Float) -> Unit, fim: () -> Unit) {
    val def = Acoes.porId(acao) ?: run { fim(); return }
    val t = remember(acao) { Animatable(0f) }
    val medidor = rememberTextMeasurer()
    val mascote = ImageBitmap.imageResource(R.drawable.caramelo_mascote)
    val sementes = remember(acao) { List(30) { Particula(Random.nextFloat(), Random.nextFloat(), Random.nextFloat(), Random.nextFloat()) } }

    LaunchedEffect(acao) {
        t.snapTo(0f)
        t.animateTo(1f, tween(def.duracaoMs, easing = LinearEasing))
        tremor(0f)
        fim()
    }
    if (acao == "inferno") LaunchedEffect(acao) {
        // tremor da conversa enquanto troveja (fora do desenho, para não mexer em estado durante o draw)
        snapshotFlow { t.value }.collect { p -> tremor(if (p in 0.1f..0.7f) sin(p * 180f) * 14f * (1f - (p - 0.1f) / 0.6f) else 0f) }
    }
    Canvas(Modifier.fillMaxSize()) {
        val p = t.value
        // entra e sai suave (primeiros e últimos 8%)
        val alfa = (minOf(p / 0.08f, (1f - p) / 0.08f)).coerceIn(0f, 1f)
        when (acao) {
            "medo" -> medo(p, alfa, sementes, medidor)
            "risadas" -> chuva(p, alfa, sementes, medidor, listOf("HA", "ha", "HA HA!", "ha HA!!!"), Cores.Caramelo, mascote, null)
            "xingar" -> chuva(p, alfa, sementes, medidor, listOf("PORRA!", "CARALHO!", "MERDA!", "VAI SE FODER!", "PUTA QUE PARIU!"), Cores.Erro, null, "🤬")
            "inferno" -> inferno(p, alfa, medidor)
        }
    }
}

private class Particula(val a: Float, val b: Float, val c: Float, val d: Float)

private fun DrawScope.textoContornado(m: TextMeasurer, texto: String, centro: Offset, tamSp: Float, cor: Color, alfa: Float, giro: Float = 0f) {
    val estilo = TextStyle(fontSize = tamSp.sp, fontWeight = FontWeight.Black)
    val medida = m.measure(texto, estilo)
    val tl = Offset(centro.x - medida.size.width / 2f, centro.y - medida.size.height / 2f)
    rotate(giro, centro) {
        drawText(m, texto, tl, estilo.copy(color = Cores.Marrom.copy(alpha = alfa), drawStyle = Stroke(width = tamSp * 0.55f, join = StrokeJoin.Round)))
        drawText(m, texto, tl, estilo.copy(color = cor.copy(alpha = alfa)))
    }
}

// ---------------- Medo: fantasminhas cruzando a tela + "#Medo" ----------------

private val rotas = listOf(
    floatArrayOf(-.15f, .15f, 1.15f, .8f), floatArrayOf(1.15f, .2f, -.15f, .85f), floatArrayOf(.1f, 1.15f, .85f, -.15f),
    floatArrayOf(.9f, -.15f, .15f, 1.15f), floatArrayOf(-.15f, .85f, 1.15f, .1f), floatArrayOf(1.15f, .9f, -.15f, .1f),
    floatArrayOf(.2f, -.15f, .8f, 1.15f), floatArrayOf(.8f, 1.15f, .2f, -.15f),
)

private fun DrawScope.medo(p: Float, alfa: Float, s: List<Particula>, m: TextMeasurer) {
    drawRect(Cores.Marrom.copy(alpha = 0.35f * alfa))
    for (i in 0 until 18) {
        val r = rotas[i % rotas.size]
        val atraso = s[i].a * 0.45f
        val q = ((p - atraso) / 0.55f).coerceIn(0f, 1f)
        if (q <= 0f || q >= 1f) continue
        val meioX = (r[0] + r[2]) / 2 + (s[i].b - .5f) * .3f
        val meioY = (r[1] + r[3]) / 2 + (s[i].c - .5f) * .3f
        // curva de Bézier quadrática pela "meia" sorteada
        val x = (1 - q) * (1 - q) * r[0] + 2 * (1 - q) * q * meioX + q * q * r[2]
        val y = (1 - q) * (1 - q) * r[1] + 2 * (1 - q) * q * meioY + q * q * r[3]
        val tam = size.minDimension * (0.11f + s[i].d * 0.07f)
        fantasma(Offset(x * size.width, y * size.height + sin(q * 12f) * 10f), tam, alfa, if (r[2] < r[0]) -1f else 1f)
    }
    val pulso = 1f + 0.06f * sin(p * 2 * PI.toFloat() * 6)
    textoContornado(m, "#Medo", Offset(size.width / 2, size.height * 0.45f), 64f * pulso, Cores.Creme, alfa, giro = sin(p * 40f) * 3f)
}

private fun DrawScope.fantasma(c: Offset, tam: Float, alfa: Float, lado: Float) {
    val w = tam; val h = tam * 1.2f
    val corpo = Path().apply {
        moveTo(c.x - w / 2, c.y + h / 2)
        lineTo(c.x - w / 2, c.y - h / 2 + w / 2)
        arcTo(androidx.compose.ui.geometry.Rect(c.x - w / 2, c.y - h / 2, c.x + w / 2, c.y - h / 2 + w), 180f, 180f, false)
        lineTo(c.x + w / 2, c.y + h / 2)
        val ondas = 4
        for (k in 0 until ondas) {
            val x0 = c.x + w / 2 - w * k / ondas
            quadraticTo(x0 - w / ondas / 2, c.y + h / 2 - h * 0.14f, x0 - w / ondas, c.y + h / 2)
        }
        close()
    }
    drawPath(corpo, Color(0xFFFFF8EE).copy(alpha = 0.95f * alfa))
    drawPath(corpo, Cores.Marrom.copy(alpha = alfa), style = Stroke(width = tam * 0.06f, join = StrokeJoin.Round))
    val olhoY = c.y - h * 0.12f
    for (dx in listOf(-0.17f, 0.17f)) {
        drawOval(Cores.Marrom.copy(alpha = alfa), Offset(c.x + (dx + 0.05f * lado) * w - w * 0.07f, olhoY - w * 0.1f), Size(w * 0.14f, w * 0.2f))
    }
    drawOval(Cores.Marrom.copy(alpha = alfa), Offset(c.x + 0.05f * lado * w - w * 0.08f, c.y + h * 0.08f), Size(w * 0.16f, w * 0.2f))
}

// ---------------- Risadas e Xingar: chuva de palavras ----------------

private fun DrawScope.chuva(
    p: Float, alfa: Float, s: List<Particula>, m: TextMeasurer, palavras: List<String>, cor: Color,
    mascote: ImageBitmap?, emoji: String?,
) {
    for (i in 0 until 30) {
        val atraso = s[i].a * 0.2f
        val q = ((p - atraso) / 0.8f).coerceIn(0f, 1f)
        if (q <= 0f) continue
        val x = (0.03f + s[i].b * 0.89f) * size.width + (s[i].c - .5f) * 240f * q
        val y = -80f + q * (size.height + 160f)
        val giro = (s[i].d - .5f) * 70f * q * 2
        val tamSp = 18f + s[i].c * 19f
        if (i % 3 == 0) {
            if (mascote != null) {
                val lado = tamSp * 3.2f
                rotate(giro, Offset(x, y)) {
                    drawImage(mascote, dstOffset = androidx.compose.ui.unit.IntOffset((x - lado / 2).toInt(), (y - lado / 2).toInt()),
                        dstSize = IntSize(lado.toInt(), lado.toInt()), alpha = alfa)
                }
            } else if (emoji != null) {
                textoContornado(m, emoji, Offset(x, y), tamSp * 1.6f, Color.White, alfa, giro)
            }
        } else {
            textoContornado(m, palavras[i % palavras.size], Offset(x, y), tamSp, if (i % 2 == 0) cor else Color.White, alfa, giro)
        }
    }
}

// ---------------- Inferno: tempestade, raios e tela tremendo ----------------

private fun DrawScope.inferno(p: Float, alfa: Float, m: TextMeasurer) {
    // clarões: três raios em sequência
    val clarao = listOf(0.12f, 0.28f, 0.44f).maxOf { inicio -> (1f - abs(p - inicio) / 0.06f).coerceIn(0f, 1f) }
    drawRect(Color(0xFF1A0B05).copy(alpha = (0.55f + 0.2f * sin(p * 30f)) * alfa))
    drawRect(Color(0xFFFFF3C4).copy(alpha = 0.55f * clarao * alfa))
    for ((k, inicio) in listOf(0.12f, 0.28f, 0.44f).withIndex()) {
        val brilho = (1f - abs(p - inicio) / 0.09f).coerceIn(0f, 1f)
        if (brilho > 0f) raio(size.width * (0.12f + k * 0.30f + 0.08f), brilho * alfa, k)
    }
    val entrada = ((p - 0.14f) / 0.12f).coerceIn(0f, 1f)
    if (entrada > 0f) {
        val c = Offset(size.width / 2, size.height * 0.42f)
        scale(0.6f + 0.4f * entrada, c) {
            translate(sin(p * 90f) * 6f, 0f) {
                textoContornado(m, "BRRROOOM!", c, 52f, Color(0xFFFFD43B), alfa * entrada)
            }
        }
    }
}

private fun DrawScope.raio(x: Float, alfa: Float, semente: Int) {
    val r = Random(semente * 31 + 7)
    val caminho = Path().apply {
        var cx = x; var cy = -10f
        moveTo(cx, cy)
        while (cy < size.height * 0.62f) {
            cx += (r.nextFloat() - 0.5f) * 90f
            cy += 40f + r.nextFloat() * 50f
            lineTo(cx, cy)
        }
    }
    drawPath(caminho, Color(0xFFFFD43B).copy(alpha = 0.5f * alfa), style = Stroke(width = 22f, join = StrokeJoin.Round))
    drawPath(caminho, Color.White.copy(alpha = alfa), style = Stroke(width = 7f, join = StrokeJoin.Round))
}
