package app.caramelo.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import app.caramelo.Acoes
import app.caramelo.Banco
import app.caramelo.EMOJIS_REACAO
import app.caramelo.Estado
import app.caramelo.Figurinhas
import app.caramelo.Gravador
import app.caramelo.Mensageiro
import app.caramelo.Mensagem
import app.caramelo.Midia
import app.caramelo.Tela
import app.caramelo.Tipo
import app.caramelo.Tocador
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelaChat(m: Mensageiro, versao: Long, usuario: String, ir: (Tela) -> Unit, voltar: () -> Unit) {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    val contato = remember(versao) { m.banco.contato(usuario) }
    val msgs = remember(versao) { m.banco.mensagens(usuario) }
    val porId = remember(msgs) { msgs.associateBy { it.id } }
    val nomeDele = contato?.nome ?: usuario

    var texto by remember { mutableStateOf("") }
    var painel by remember { mutableStateOf(false) }
    var menuMais by remember { mutableStateOf(false) }
    var menuAcoes by remember { mutableStateOf(false) }
    var aConfirmar by remember { mutableStateOf<Pair<Uri, Boolean>?>(null) }
    var respondendo by remember { mutableStateOf<Mensagem?>(null) }
    var editando by remember { mutableStateOf<Mensagem?>(null) }
    var menuMsg by remember { mutableStateOf<Mensagem?>(null) }
    var infoMsg by remember { mutableStateOf<Mensagem?>(null) }
    var apagarMsg by remember { mutableStateOf<Mensagem?>(null) }
    var acaoTocando by remember { mutableStateOf<String?>(null) }
    var tremor by remember { mutableFloatStateOf(0f) }
    val gravador = remember { Gravador(ctx) }
    var gravando by remember { mutableStateOf(false) }
    var tempoGravacao by remember { mutableLongStateOf(0L) }
    val lista = rememberLazyListState()

    DisposableEffect(usuario) {
        m.conversaAberta = usuario
        onDispose { m.conversaAberta = null; if (gravador.gravando) gravador.cancelar(); Tocador.parar() }
    }
    LaunchedEffect(versao) { withContext(Dispatchers.IO) { m.marcarLidas(usuario) } }
    LaunchedEffect(msgs.size) { if (msgs.isNotEmpty()) lista.animateScrollToItem(msgs.size) }
    LaunchedEffect(usuario) { m.acoes.collect { (de, a) -> if (de == usuario) acaoTocando = a } }
    LaunchedEffect(gravando) { while (gravando) { tempoGravacao = gravador.decorridoMs; delay(200) } }

    // "digitando…": some sozinho quando passa o prazo
    val digitandoMapa by m.digitando.collectAsState()
    var relogio by remember { mutableIntStateOf(0) }
    val ateQuando = digitandoMapa[usuario] ?: 0L
    LaunchedEffect(ateQuando) { val falta = ateQuando - System.currentTimeMillis(); if (falta > 0) { delay(falta); relogio++ } }
    val estaDigitando = remember(ateQuando, relogio) { ateQuando > System.currentTimeMillis() }

    fun anexoCamera(ext: String): Uri {
        val dir = File(ctx.cacheDir, "camera").apply { mkdirs() }
        val f = File(dir, "camera-${System.currentTimeMillis()}.$ext")
        return FileProvider.getUriForFile(ctx, "app.caramelo.arquivos", f)
    }
    var uriCamera by remember { mutableStateOf<Uri?>(null) }
    val pegarMidia = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) aConfirmar = uri to false }
    val pegarArquivo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) aConfirmar = uri to true }
    val tirarFoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> uriCamera?.let { if (ok) aConfirmar = it to false } }
    val gravarVideo = rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo()) { ok -> uriCamera?.let { if (ok) aConfirmar = it to false } }

    fun comecarGravacao() {
        try { Tocador.parar(); gravador.comecar(); gravando = true }
        catch (_: Exception) { Toast.makeText(ctx, "Não foi possível usar o microfone.", Toast.LENGTH_SHORT).show() }
    }
    val pedirMicrofone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) comecarGravacao() else Toast.makeText(ctx, "Sem o microfone não dá para gravar áudio.", Toast.LENGTH_SHORT).show()
    }

    fun enviar() {
        val e = editando
        if (e != null) { m.editar(e.id, texto); editando = null; texto = ""; return }
        if (texto.isBlank()) return
        m.enviarTexto(usuario, texto, respondendo?.id); texto = ""; respondendo = null
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(Cores.FundoConversa).graphicsLayer { translationX = tremor }) {
            BarraTopo(voltar) {
                Row(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable { ir(Tela.Contato(usuario)) }.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(nomeDele, 40.dp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(nomeDele, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (estaDigitando) "digitando…" else "@$usuario · 🔒 cifrada de ponta a ponta",
                            color = if (estaDigitando) Color(0xFFFFD9A8) else Color(0xFFE9CDB5), fontSize = 12.sp, maxLines = 1,
                            fontStyle = if (estaDigitando) FontStyle.Italic else FontStyle.Normal,
                        )
                    }
                }
            }
            if (contato?.chaveMudou == true) {
                Text(
                    "⚠ O código de segurança de ${contato.nome} mudou (celular novo ou app reinstalado?). Toque para conferir.",
                    Modifier.fillMaxWidth().background(Color(0xFFFFE2B8)).clickable { ir(Tela.Contato(usuario)) }.padding(12.dp),
                    fontSize = 13.sp, color = Cores.Marrom,
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                FundoPatinhas(Modifier.fillMaxSize())
                LazyColumn(Modifier.fillMaxSize(), state = lista, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)) {
                    item {
                        Text(
                            "🔒 As mensagens desta conversa são cifradas de ponta a ponta. Nem o servidor do Caramelo consegue ler.",
                            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp).background(Color(0xFFFFF1C9), RoundedCornerShape(10.dp)).padding(10.dp),
                            fontSize = 12.sp, color = Cores.MarromMedio, textAlign = TextAlign.Center,
                        )
                    }
                    itemsIndexed(msgs, key = { _, it -> it.id }) { i, msg ->
                        if (i == 0 || !mesmoDiaQue(msgs[i - 1].ts, msg.ts)) {
                            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                Text(diaLegivel(msg.ts), Modifier.background(Color(0xFFFFFBF4), RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 4.dp), fontSize = 12.sp, color = Cores.TextoSuave)
                            }
                        }
                        if (msg.tipo == Tipo.ACAO && !msg.apagada) {
                            LinhaAcao(msg, nomeDele) { acaoTocando = msg.texto }
                        } else {
                            Balao(
                                msg, nomeDele, citada = msg.resposta?.let { porId[it] }, temCitacao = msg.resposta != null,
                                juntoDoAnterior = i > 0 && msgs[i - 1].minha == msg.minha && mesmoDiaQue(msgs[i - 1].ts, msg.ts) && msgs[i - 1].tipo != Tipo.ACAO,
                                tocar = {
                                    when {
                                        msg.apagada -> {}
                                        msg.minha && msg.estado == Estado.FALHOU -> m.reenviar()
                                        msg.tipo == Tipo.FIGURINHA || msg.tipo == Tipo.AUDIO -> {}
                                        msg.anexo != null -> Midia.abrir(ctx, msg)
                                    }
                                },
                                segurar = { menuMsg = msg },
                                responder = { if (!msg.apagada) { respondendo = msg; editando = null } },
                                irPara = { alvo -> val idx = msgs.indexOfFirst { it.id == alvo }; if (idx >= 0) escopo.launch { lista.animateScrollToItem(idx + 1) } },
                            )
                        }
                    }
                    if (estaDigitando) item {
                        Text("$nomeDele está digitando…", Modifier.padding(8.dp).background(Color.White, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
                            fontSize = 13.sp, color = Cores.TextoSuave, fontStyle = FontStyle.Italic)
                    }
                }
            }

            // ------------- citação / edição em andamento -------------
            val faixa = editando?.let { "✏️ Editando mensagem" to (it.texto ?: "") }
                ?: respondendo?.let { (if (it.minha) "Você" else nomeDele) to resumo(it) }
            if (faixa != null) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).background(Color.White, RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(4.dp).height(36.dp).background(Cores.Caramelo, RoundedCornerShape(2.dp)))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(faixa.first, fontWeight = FontWeight.Bold, color = Cores.CarameloEscuro, fontSize = 13.sp)
                        Text(faixa.second, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, color = Cores.TextoSuave)
                    }
                    BotaoIcone("✕", Cores.TextoSuave, 18) { respondendo = null; if (editando != null) { editando = null; texto = "" } }
                }
            }

            // ------------- barra de digitar / gravar -------------
            Row(
                Modifier.fillMaxWidth().padding(6.dp).then(if (painel) Modifier else Modifier.navigationBarsPadding().imePadding()),
                verticalAlignment = Alignment.Bottom,
            ) {
                if (gravando) {
                    Row(Modifier.weight(1f).height(50.dp).background(Color.White, RoundedCornerShape(26.dp)).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        BotaoIcone("🗑", Cores.Erro, 20) { gravador.cancelar(); gravando = false }
                        Text("🔴  " + duracao(tempoGravacao), fontSize = 16.sp, color = Cores.Texto, modifier = Modifier.weight(1f))
                        Text("gravando…", fontSize = 13.sp, color = Cores.TextoSuave, fontStyle = FontStyle.Italic)
                        Spacer(Modifier.width(8.dp))
                    }
                } else {
                    Row(Modifier.weight(1f).background(Color.White, RoundedCornerShape(26.dp)).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        BotaoIcone(if (painel) "⌨" else "😜", Cores.TextoSuave, 22) { painel = !painel }
                        TextField(
                            texto, { texto = it; if (it.isNotBlank() && editando == null) m.estouDigitando(usuario) }, Modifier.weight(1f).heightIn(min = 48.dp, max = 140.dp),
                            placeholder = { Text(if (editando != null) "Novo texto…" else "Manda aí…") },
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                            ),
                        )
                        if (editando == null) Box {
                            BotaoIcone("＋", Cores.TextoSuave, 24) { menuMais = true }
                            DropdownMenu(menuMais, { menuMais = false }) {
                                DropdownMenuItem(text = { Text("📷  Câmera: foto") }, onClick = {
                                    menuMais = false; anexoCamera("jpg").also { uriCamera = it; tirarFoto.launch(it) }
                                })
                                DropdownMenuItem(text = { Text("🎥  Câmera: vídeo") }, onClick = {
                                    menuMais = false; anexoCamera("mp4").also { uriCamera = it; gravarVideo.launch(it) }
                                })
                                DropdownMenuItem(text = { Text("🖼  Galeria") }, onClick = {
                                    menuMais = false; pegarMidia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                                })
                                DropdownMenuItem(text = { Text("📄  Documento") }, onClick = { menuMais = false; pegarArquivo.launch(arrayOf("*/*")) })
                                DropdownMenuItem(text = { Text("✨  Ações") }, onClick = { menuMais = false; menuAcoes = true })
                                DropdownMenuItem(text = { Text("🐶  Criar figurinha") }, onClick = { menuMais = false; ir(Tela.CriarFigurinha) })
                            }
                            DropdownMenu(menuAcoes, { menuAcoes = false }) {
                                for (a in Acoes.todas) DropdownMenuItem(text = { Text("${a.emoji}  ${a.nome}") }, onClick = {
                                    menuAcoes = false; m.enviarAcao(usuario, a.id); acaoTocando = a.id
                                })
                            }
                        }
                    }
                }
                Spacer(Modifier.width(6.dp))
                val modoMic = !gravando && texto.isBlank() && editando == null
                Box(
                    Modifier.size(50.dp).background(Cores.Caramelo, CircleShape).clip(CircleShape).clickable {
                        when {
                            gravando -> { gravando = false; gravador.parar()?.let { (f, d) -> m.enviarAudio(usuario, f, d, respondendo?.id); respondendo = null } }
                            modoMic -> {
                                if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) comecarGravacao()
                                else pedirMicrofone.launch(Manifest.permission.RECORD_AUDIO)
                            }
                            else -> enviar()
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) { Text(if (modoMic) "🎤" else if (editando != null) "✓" else "➤", color = Color.White, fontSize = 22.sp) }
            }
            if (painel) PainelFigurinhas(
                Modifier.navigationBarsPadding(),
                escolher = { f -> m.enviarFigurinha(usuario, f, respondendo?.id); respondendo = null },
                criar = { ir(Tela.CriarFigurinha) },
            )
        }

        acaoTocando?.let { a -> AnimacaoAcao(a, tremor = { tremor = it }) { acaoTocando = null; tremor = 0f } }
    }

    // ------------- menu da mensagem (segurar): reações + opções -------------
    menuMsg?.let { msg ->
        ModalBottomSheet(onDismissRequest = { menuMsg = null }, containerColor = Cores.Creme) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
                if (!msg.apagada && !msg.minha) {
                    LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(EMOJIS_REACAO) { e ->
                            Box(
                                Modifier.size(48.dp).clip(CircleShape)
                                    .background(if (msg.reacaoMinha == e) Color(0x33E8892B) else Color.Transparent)
                                    .clickable { m.reagir(msg.id, e); menuMsg = null },
                                contentAlignment = Alignment.Center,
                            ) { Text(e, fontSize = 28.sp) }
                        }
                    }
                    if (msg.reacaoMinha != null) OpcaoMenu("✖  Remover reação") { m.reagir(msg.id, msg.reacaoMinha); menuMsg = null }
                    HorizontalDivider(Modifier.padding(vertical = 6.dp), color = Color(0x15000000))
                }
                if (!msg.apagada) OpcaoMenu("↩  Responder") { respondendo = msg; editando = null; menuMsg = null }
                if (!msg.apagada && !msg.texto.isNullOrBlank() && msg.tipo != Tipo.ACAO) OpcaoMenu("📋  Copiar") {
                    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("mensagem", msg.texto))
                    Toast.makeText(ctx, "Copiado!", Toast.LENGTH_SHORT).show(); menuMsg = null
                }
                if (msg.minha && !msg.apagada && msg.tipo == Tipo.TEXTO) OpcaoMenu("✏️  Editar") {
                    editando = msg; respondendo = null; texto = msg.texto.orEmpty(); painel = false; menuMsg = null
                }
                if (!msg.minha && !msg.apagada && msg.tipo == Tipo.FIGURINHA && msg.anexo != null) OpcaoMenu("⭐  Salvar figurinha") {
                    Figurinhas.guardarRecebida(ctx, msg.anexo); Toast.makeText(ctx, "Salva nas suas figurinhas!", Toast.LENGTH_SHORT).show(); menuMsg = null
                }
                OpcaoMenu("ℹ️  Informações") { infoMsg = msg; menuMsg = null }
                OpcaoMenu("🗑  Apagar", Cores.Erro) { apagarMsg = msg; menuMsg = null }
            }
        }
    }

    apagarMsg?.let { msg ->
        val podeTodos = msg.minha && !msg.apagada
        AlertDialog(
            onDismissRequest = { apagarMsg = null },
            title = { Text(if (podeTodos) "Apagar mensagem?" else "Apagar para você?") },
            text = { Text(if (podeTodos) "“Para todos” apaga nos dois celulares." else "Some só deste celular.") },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    if (podeTodos) TextButton(onClick = { m.apagarParaTodos(msg.id); apagarMsg = null }) { Text("Apagar para todos", color = Cores.Erro) }
                    TextButton(onClick = { m.apagarParaMim(msg.id); apagarMsg = null }) { Text("Apagar só para mim", color = Cores.Erro) }
                    TextButton(onClick = { apagarMsg = null }) { Text("Cancelar") }
                }
            },
        )
    }

    infoMsg?.let { msg ->
        val f = remember { SimpleDateFormat("dd/MM/yyyy 'às' HH:mm:ss", Locale("pt", "BR")) }
        val atual = remember(versao) { m.banco.mensagem(msg.id) } ?: msg
        AlertDialog(
            onDismissRequest = { infoMsg = null },
            title = { Text("Informações") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (atual.minha) {
                        Text("Enviada: " + f.format(Date(atual.ts)))
                        Text("No servidor: " + if (atual.estado in listOf(Estado.ENVIADA, Estado.ENTREGUE, Estado.LIDA)) "sim ✓" else if (atual.estado == Estado.FALHOU) "ainda não (vai tentar de novo)" else "enviando…")
                        Text("Entregue: " + if (atual.entregueEm > 0) f.format(Date(atual.entregueEm)) else "—")
                        Text("Lida: " + if (atual.lidaEm > 0) f.format(Date(atual.lidaEm)) else "—")
                    } else {
                        Text("Recebida: " + f.format(Date(atual.ts)))
                    }
                    if (atual.editada) Text("Editada ✏️")
                    if (atual.tamanho > 0) Text("Tamanho: " + Midia.tamanhoLegivel(atual.tamanho))
                    Text("🔒 Cifrada de ponta a ponta", color = Cores.TextoSuave, fontSize = 13.sp)
                }
            },
            confirmButton = { TextButton(onClick = { infoMsg = null }) { Text("Fechar") } },
        )
    }

    aConfirmar?.let { (uri, comoArquivo) ->
        ConfirmarAnexo(uri, comoArquivo, cancelar = { aConfirmar = null }) { p, legenda ->
            m.enviarAnexo(usuario, p, legenda, respondendo?.id); respondendo = null; aConfirmar = null
        }
    }
}

@Composable
private fun OpcaoMenu(texto: String, cor: Color = Cores.Texto, onClick: () -> Unit) {
    Text(texto, Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp), fontSize = 16.sp, color = cor)
}

private fun resumo(m: Mensagem): String = Banco.previa(m.copy(minha = false))

fun duracao(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }

@Composable
private fun LinhaAcao(msg: Mensagem, nomeDele: String, rever: () -> Unit) {
    val a = Acoes.porId(msg.texto)
    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        Text(
            "${a?.emoji ?: "✨"}  ${if (msg.minha) "Você mandou" else "$nomeDele mandou"} ${a?.nome ?: "uma ação"} · ${horaCurta(msg.ts)}  ▶",
            Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFFFFE9C9)).clickable(enabled = a != null, onClick = rever).padding(horizontal = 14.dp, vertical = 7.dp),
            fontSize = 13.sp, color = Cores.MarromMedio, fontWeight = FontWeight.SemiBold,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Balao(
    msg: Mensagem, nomeDele: String, citada: Mensagem?, temCitacao: Boolean, juntoDoAnterior: Boolean,
    tocar: () -> Unit, segurar: () -> Unit, responder: () -> Unit, irPara: (String) -> Unit,
) {
    val escopo = rememberCoroutineScope()
    val arrasto = remember(msg.id) { Animatable(0f) }
    val limite = with(LocalDensity.current) { 56.dp.toPx() }
    val alinhamento = if (msg.minha) Alignment.CenterEnd else Alignment.CenterStart
    val temReacao = msg.reacaoMinha != null || msg.reacaoDele != null

    Box(
        Modifier.fillMaxWidth().padding(top = if (juntoDoAnterior) 2.dp else 6.dp, bottom = if (temReacao) 14.dp else 0.dp)
            .pointerInput(msg.id) {
                // Arrastar para a esquerda = responder
                detectHorizontalDragGestures(
                    onDragEnd = { if (arrasto.value <= -limite) responder(); escopo.launch { arrasto.animateTo(0f) } },
                    onDragCancel = { escopo.launch { arrasto.animateTo(0f) } },
                ) { ch, d -> ch.consume(); escopo.launch { arrasto.snapTo((arrasto.value + d).coerceIn(-limite * 1.3f, 0f)) } }
            },
        contentAlignment = alinhamento,
    ) {
        if (arrasto.value < -8f) Text("↩", Modifier.align(Alignment.CenterEnd).padding(end = 8.dp), fontSize = 22.sp,
            color = Cores.CarameloEscuro.copy(alpha = (-arrasto.value / limite).coerceIn(0f, 1f)))
        Column(Modifier.offset { IntOffset(arrasto.value.roundToInt(), 0) }, horizontalAlignment = if (msg.minha) Alignment.End else Alignment.Start) {
            val clique = Modifier.combinedClickable(onClick = tocar, onLongClick = segurar)
            if (msg.tipo == Tipo.FIGURINHA && !msg.apagada) {
                if (temCitacao) Citacao(citada, nomeDele, Modifier.widthIn(max = 220.dp).background(Color(0xE6FFFBF4), RoundedCornerShape(10.dp)).padding(4.dp), irPara)
                Box {
                    FigurinhaDaMensagem(msg, Modifier.size(160.dp).then(clique))
                    Reacoes(msg, Modifier.align(Alignment.BottomStart).offset(y = 12.dp))
                }
                Text(rodape(msg), fontSize = 11.sp, color = Cores.TextoSuave,
                    modifier = Modifier.background(Color(0xCCFFFBF4), RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 1.dp))
            } else {
                val forma = RoundedCornerShape(
                    topStart = if (!msg.minha && !juntoDoAnterior) 2.dp else 14.dp,
                    topEnd = if (msg.minha && !juntoDoAnterior) 2.dp else 14.dp, bottomStart = 14.dp, bottomEnd = 14.dp,
                )
                Box {
                    Column(
                        Modifier.widthIn(max = 300.dp).width(IntrinsicSize.Max).background(if (msg.minha) Cores.BalaoMeu else Cores.BalaoDele, forma)
                            .clip(forma).then(clique).padding(4.dp),
                    ) {
                        if (msg.apagada) {
                            Text(
                                if (msg.minha) "🚫 Você apagou esta mensagem" else "🚫 Mensagem apagada",
                                Modifier.padding(horizontal = 6.dp, vertical = 4.dp), fontStyle = FontStyle.Italic, color = Cores.TextoSuave,
                            )
                        } else {
                            if (temCitacao) Citacao(citada, nomeDele, Modifier.fillMaxWidth().background(Color(0x12000000), RoundedCornerShape(8.dp)), irPara)
                            when (msg.tipo) {
                                Tipo.IMAGEM -> Miniatura(msg) { Midia.miniaturaImagem(it) }
                                Tipo.VIDEO -> Box(contentAlignment = Alignment.Center) {
                                    Miniatura(msg) { Midia.miniaturaVideo(it) }
                                    Box(Modifier.size(54.dp).background(Color(0x99000000), CircleShape), contentAlignment = Alignment.Center) {
                                        Text("▶", color = Color.White, fontSize = 24.sp)
                                    }
                                }
                                Tipo.AUDIO -> Audio(msg)
                                Tipo.ARQUIVO -> Row(
                                    Modifier.background(Color(0x14000000), RoundedCornerShape(10.dp)).padding(10.dp).widthIn(min = 180.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("📄", fontSize = 30.sp)
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text(msg.nomeArquivo ?: "arquivo", fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(Midia.tamanhoLegivel(msg.tamanho) + " · toque para abrir", fontSize = 12.sp, color = Cores.TextoSuave)
                                    }
                                }
                                Tipo.FIGURINHA -> Text(msg.texto ?: "🐶 Figurinha", Modifier.padding(6.dp), fontWeight = FontWeight.Bold)
                            }
                        }
                        val legenda = msg.texto?.takeIf { !msg.apagada && msg.tipo != Tipo.ARQUIVO && msg.tipo != Tipo.FIGURINHA && msg.tipo != Tipo.AUDIO }
                        Row(Modifier.padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.Bottom) {
                            if (legenda != null) Text(legenda, fontSize = 16.sp, color = Cores.Texto, modifier = Modifier.weight(1f, fill = false))
                            else Spacer(Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            if (msg.editada && !msg.apagada) Text("editada ", fontSize = 11.sp, color = Cores.TextoSuave, fontStyle = FontStyle.Italic)
                            Text(rodape(msg), fontSize = 11.sp, color = when (msg.estado) { Estado.FALHOU -> Cores.Erro; Estado.LIDA -> Cores.Azul; else -> Cores.TextoSuave })
                        }
                        if (msg.minha && msg.estado == Estado.FALHOU && !msg.apagada) {
                            Text("Não foi ainda. Toque para tentar de novo", fontSize = 11.sp, color = Cores.Erro, modifier = Modifier.padding(horizontal = 6.dp))
                        }
                    }
                    Reacoes(msg, Modifier.align(if (msg.minha) Alignment.BottomStart else Alignment.BottomEnd).offset(y = 14.dp))
                }
            }
        }
    }
}

@Composable
private fun Reacoes(msg: Mensagem, modifier: Modifier) {
    val r = listOfNotNull(msg.reacaoDele, msg.reacaoMinha).distinct()
    if (r.isEmpty() || msg.apagada) return
    Text(
        r.joinToString("") + if (msg.reacaoDele != null && msg.reacaoMinha != null && r.size == 1) " 2" else "",
        modifier.padding(horizontal = 6.dp).background(Color.White, RoundedCornerShape(12.dp)).border(1.dp, Color(0x15000000), RoundedCornerShape(12.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp),
        fontSize = 15.sp,
    )
}

@Composable
private fun Citacao(citada: Mensagem?, nomeDele: String, modifier: Modifier, irPara: (String) -> Unit) {
    Row(modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = citada != null) { citada?.let { irPara(it.id) } }.height(IntrinsicSize.Min).padding(end = 8.dp)) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(Cores.Caramelo))
        Column(Modifier.padding(start = 8.dp, top = 4.dp, bottom = 4.dp)) {
            if (citada == null) Text("Mensagem anterior indisponível", fontSize = 13.sp, color = Cores.TextoSuave, fontStyle = FontStyle.Italic)
            else {
                Text(if (citada.minha) "Você" else nomeDele, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Cores.CarameloEscuro)
                Text(resumo(citada), fontSize = 13.sp, color = Cores.TextoSuave, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Audio(msg: Mensagem) {
    val estado by Tocador.estado.collectAsState()
    val meu = estado.id == msg.id
    val total = if (meu && estado.duracaoMs > 0) estado.duracaoMs.toLong() else msg.duracaoMs
    val fracao = if (meu && total > 0) estado.posicaoMs / total.toFloat() else 0f
    Row(Modifier.width(250.dp).padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(42.dp).background(Cores.Caramelo, CircleShape).clip(CircleShape).clickable { msg.anexo?.let { Tocador.alternar(msg.id, it) } },
            contentAlignment = Alignment.Center,
        ) { Text(if (meu && estado.tocando) "⏸" else "▶", color = Color.White, fontSize = 18.sp) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Box(
                Modifier.fillMaxWidth().height(22.dp).pointerInput(msg.id) {
                    detectTapGestures { pos -> if (meu) Tocador.buscar(pos.x / size.width) }
                },
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(Modifier.fillMaxWidth().height(4.dp).background(Color(0x26000000), RoundedCornerShape(2.dp)))
                Box(Modifier.fillMaxWidth(fracao.coerceIn(0f, 1f)).height(4.dp).background(Cores.CarameloEscuro, RoundedCornerShape(2.dp)))
            }
            Text(
                if (meu) duracao(estado.posicaoMs.toLong()) + " / " + duracao(total) else "🎤 " + duracao(total),
                fontSize = 12.sp, color = Cores.TextoSuave,
            )
        }
    }
}

private fun rodape(msg: Mensagem): String {
    val h = horaCurta(msg.ts)
    if (!msg.minha || msg.apagada) return h
    return h + " " + when (msg.estado) {
        Estado.PENDENTE -> "🕓"
        Estado.ENVIADA -> "✓"
        Estado.ENTREGUE, Estado.LIDA -> "✓✓"
        Estado.FALHOU -> "⚠"
        else -> ""
    }
}

@Composable
private fun Miniatura(msg: Mensagem, carregar: (String) -> android.graphics.Bitmap?) {
    val bmp by produceState<android.graphics.Bitmap?>(null, msg.anexo) {
        value = msg.anexo?.let { withContext(Dispatchers.IO) { carregar(it) } }
    }
    val b = bmp
    if (b != null) {
        Image(
            b.asImageBitmap(), null,
            Modifier.width(250.dp).aspectRatio((b.width.toFloat() / b.height).coerceIn(0.6f, 1.8f)).clip(RoundedCornerShape(10.dp)),
            contentScale = ContentScale.Crop,
        )
    } else {
        Box(Modifier.size(250.dp, 180.dp).background(Color(0x22000000), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
            Text(if (msg.tipo == Tipo.VIDEO) "🎬" else "🖼", fontSize = 40.sp)
        }
    }
}

@Composable
fun FigurinhaDaMensagem(msg: Mensagem, modifier: Modifier) {
    val bmp by produceState<android.graphics.Bitmap?>(null, msg.id, msg.anexo) {
        value = msg.anexo?.let { withContext(Dispatchers.IO) { Midia.miniaturaImagem(it, 512) } }
    }
    val b = bmp
    if (b != null) Image(b.asImageBitmap(), msg.texto, modifier)
    else Box(modifier, contentAlignment = Alignment.Center) {
        // Figurinha dos pacotes antigos (0.1), que saíram do app: fica a legenda.
        Text(msg.texto ?: "🐶", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Cores.Marrom, textAlign = TextAlign.Center)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PainelFigurinhas(modifier: Modifier, escolher: (File) -> Unit, criar: () -> Unit) {
    val ctx = LocalContext.current
    var recarga by remember { mutableIntStateOf(0) }
    val minhas = remember(recarga) { Figurinhas.minhas(ctx) }
    var apagar by remember { mutableStateOf<File?>(null) }
    Column(modifier.fillMaxWidth().height(300.dp).background(Color(0xFFFFFBF4))) {
        Text("⭐ Minhas figurinhas", Modifier.padding(horizontal = 14.dp, vertical = 8.dp), color = Cores.MarromMedio, fontWeight = FontWeight.SemiBold)
        LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxSize(), contentPadding = PaddingValues(6.dp)) {
            item {
                Box(
                    Modifier.aspectRatio(1f).padding(6.dp).background(Color(0x14E8892B), RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).clickable(onClick = criar),
                    contentAlignment = Alignment.Center,
                ) { Text("＋\nCriar", textAlign = TextAlign.Center, color = Cores.CarameloEscuro, fontWeight = FontWeight.Bold) }
            }
            items(minhas, key = { it.path }) { f ->
                val bmp by produceState<android.graphics.Bitmap?>(null, f.path) { value = withContext(Dispatchers.IO) { Midia.miniaturaImagem(f.path, 256) } }
                Box(Modifier.aspectRatio(1f).padding(4.dp).combinedClickable(onClick = { escolher(f) }, onLongClick = { apagar = f })) {
                    bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize()) }
                }
            }
        }
        if (minhas.isEmpty()) Text(
            "Crie a sua de uma foto, ou segure uma figurinha que alguém mandou para salvar.",
            Modifier.padding(16.dp), color = Cores.TextoSuave, fontSize = 13.sp, textAlign = TextAlign.Center,
        )
    }
    apagar?.let { f ->
        AlertDialog(
            onDismissRequest = { apagar = null },
            title = { Text("Apagar esta figurinha?") },
            text = { Text("Some das suas figurinhas (quem já recebeu continua com ela).") },
            confirmButton = { TextButton(onClick = { Figurinhas.apagarMinha(f); apagar = null; recarga++ }) { Text("Apagar", color = Cores.Erro) } },
            dismissButton = { TextButton(onClick = { apagar = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun ConfirmarAnexo(uri: Uri, comoArquivo: Boolean, cancelar: () -> Unit, enviar: (Midia.Preparado, String?) -> Unit) {
    val ctx = LocalContext.current
    var legenda by remember { mutableStateOf("") }
    val preparado by produceState<Result<Midia.Preparado>?>(null, uri) {
        value = withContext(Dispatchers.IO) { runCatching { Midia.preparar(ctx, uri, comoArquivo) } }
    }
    val previa by produceState<android.graphics.Bitmap?>(null, preparado) {
        val p = preparado?.getOrNull()
        value = if (p?.tipo == Tipo.IMAGEM) withContext(Dispatchers.IO) { runCatching { Midia.abrirBitmap(ctx, uri, 800) }.getOrNull() } else null
    }
    AlertDialog(
        onDismissRequest = cancelar,
        title = { Text("Enviar?") },
        text = {
            Column {
                when (val r = preparado) {
                    null -> Text("Preparando… (fotos perdem os metadados, tipo localização)")
                    else -> r.fold(
                        onSuccess = { p ->
                            previa?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(max = 260.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Fit) }
                                ?: Text(
                                    when (p.tipo) { Tipo.VIDEO -> "🎬 Vídeo"; Tipo.IMAGEM -> "🖼 Imagem"; else -> "📄 ${p.nome}" } + " · " + Midia.tamanhoLegivel(p.bytes.size.toLong()),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            if (p.tipo != Tipo.ARQUIVO) {
                                Spacer(Modifier.height(10.dp))
                                OutlinedTextField(legenda, { legenda = it }, label = { Text("Legenda (opcional)") })
                            }
                        },
                        onFailure = { Text(it.message ?: "Não consegui preparar esse arquivo", color = Cores.Erro) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = preparado?.isSuccess == true, onClick = { enviar(preparado!!.getOrThrow(), legenda) }) { Text("Enviar 🔒") }
        },
        dismissButton = { TextButton(onClick = cancelar) { Text("Cancelar") } },
    )
}
