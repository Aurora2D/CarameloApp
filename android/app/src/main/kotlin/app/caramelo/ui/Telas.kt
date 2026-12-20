package app.caramelo.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.caramelo.BuildConfig
import app.caramelo.Mensageiro
import app.caramelo.R
import app.caramelo.Tela
import kotlinx.coroutines.launch

// ---------------- pedaços comuns ----------------

@Composable
fun BarraTopo(voltar: (() -> Unit)? = null, conteudo: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Cores.Marrom).statusBarsPadding().height(60.dp).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (voltar != null) {
            Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = voltar), contentAlignment = Alignment.Center) {
                Text("←", color = Color.White, fontSize = 24.sp)
            }
        } else Spacer(Modifier.width(10.dp))
        conteudo()
    }
}

@Composable
fun BotaoIcone(texto: String, cor: Color = Color.White, tamanho: Int = 22, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(texto, color = cor, fontSize = tamanho.sp)
    }
}

// ---------------- cadastro ----------------

@Composable
fun TelaCadastro(m: Mensageiro, pronto: () -> Unit) {
    var nome by remember { mutableStateOf("") }
    var usuario by remember { mutableStateOf("") }
    var servidor by remember { mutableStateOf(m.servidor.ifBlank { BuildConfig.SERVIDOR_PADRAO }) }
    var erro by remember { mutableStateOf<String?>(null) }
    var trabalhando by remember { mutableStateOf(false) }
    val escopo = rememberCoroutineScope()

    Column(
        Modifier.fillMaxSize().background(Cores.Creme).statusBarsPadding().navigationBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(12.dp))
        Image(painterResource(R.drawable.caramelo_mascote), null, Modifier.size(170.dp))
        Text("Caramelo", fontSize = 36.sp, fontWeight = FontWeight.Black, color = Cores.Marrom)
        Text("Papo seguro, sem fofoca. 🐶", fontSize = 16.sp, color = Cores.TextoSuave)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            nome, { nome = it.take(40) }, label = { Text("Seu nome") }, singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            usuario, { usuario = it.lowercase().filter { c -> c in 'a'..'z' || c in '0'..'9' || c == '_' || c == '.' }.take(20) },
            label = { Text("Seu @ no Caramelo") }, prefix = { Text("@") }, singleLine = true,
            supportingText = { Text("É assim que a galera vai te achar. 3 a 20 letras, números, _ ou .") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii), modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            servidor, { servidor = it.trim() }, label = { Text("Servidor") }, singleLine = true,
            supportingText = { Text("Endereço do carteiro do Caramelo (ex.: http://192.168.0.10:8799)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth(),
        )
        erro?.let { Text(it, color = Cores.Erro, modifier = Modifier.padding(top = 8.dp), textAlign = TextAlign.Center) }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                erro = null; trabalhando = true
                escopo.launch {
                    try { m.cadastrar(servidor, usuario, nome); pronto() }
                    catch (e: Exception) { erro = "Não deu: ${e.message ?: "sem conexão com o servidor"}" }
                    finally { trabalhando = false }
                }
            },
            enabled = !trabalhando && usuario.length >= 3 && servidor.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(26.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Cores.Caramelo),
        ) {
            if (trabalhando) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
            else Text("Bora começar!", fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(20.dp))
        Text(
            "🔒 Suas mensagens são cifradas no seu celular e só abrem no da outra pessoa. " +
                "Sem anúncio, sem rastreio, sem vender seus dados. Não pedimos número de telefone.",
            fontSize = 13.sp, color = Cores.TextoSuave, textAlign = TextAlign.Center,
        )
    }
}

// ---------------- lista de conversas ----------------

@Composable
fun TelaConversas(m: Mensageiro, versao: Long, ir: (Tela) -> Unit) {
    val contatos = remember(versao) { m.banco.contatos() }
    val online by m.online.collectAsState()
    var novo by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Cores.Creme)) {
        Column(Modifier.fillMaxSize()) {
            BarraTopo {
                Image(painterResource(R.drawable.caramelo_mascote), null, Modifier.size(38.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("Caramelo", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
                    Text(
                        when (online) { false -> "sem conexão… tentando de novo"; null -> "conectando…"; else -> "@${m.usuario}" },
                        color = if (online == false) Color(0xFFFFB38A) else Color(0xFFE9CDB5), fontSize = 12.sp,
                    )
                }
                BotaoIcone("⚙") { ir(Tela.Ajustes) }
            }
            if (contatos.isEmpty()) {
                Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Image(painterResource(R.drawable.caramelo_mascote), null, Modifier.size(140.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("Ninguém por aqui ainda…", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Cores.Marrom)
                    Text(
                        "Toque no + e chame alguém pelo @. Seu @ é @${m.usuario}: manda pra galera!",
                        color = Cores.TextoSuave, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp),
                    )
                }
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
                    items(contatos, key = { it.usuario }) { c ->
                        Row(
                            Modifier.fillMaxWidth().clickable { ir(Tela.Chat(c.usuario)) }.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Avatar(c.nome, 52.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(c.nome, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Text(quandoNaLista(c.ultimaTs), fontSize = 12.sp, color = if (c.naoLidas > 0) Cores.CarameloEscuro else Cores.TextoSuave)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        if (c.chaveMudou) "⚠ código de segurança mudou" else c.ultimaPrevia.ifBlank { "@${c.usuario}" },
                                        color = if (c.chaveMudou) Cores.Erro else Cores.TextoSuave, fontSize = 14.sp, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                                    )
                                    if (c.naoLidas > 0) {
                                        Box(Modifier.padding(start = 6.dp).size(22.dp).background(Cores.Caramelo, CircleShape), contentAlignment = Alignment.Center) {
                                            Text(if (c.naoLidas > 99) "99+" else "${c.naoLidas}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                        HorizontalDivider(Modifier.padding(start = 80.dp), color = Color(0x11000000))
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = { novo = true }, containerColor = Cores.Caramelo, contentColor = Color.White,
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp),
        ) { Text("+", fontSize = 30.sp) }
    }

    if (novo) NovaConversa(m, fechar = { novo = false }) { ir(Tela.Chat(it)) }
}

@Composable
private fun NovaConversa(m: Mensageiro, fechar: () -> Unit, abrir: (String) -> Unit) {
    var alvo by remember { mutableStateOf("") }
    var erro by remember { mutableStateOf<String?>(null) }
    var buscando by remember { mutableStateOf(false) }
    val escopo = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text("Nova conversa") },
        text = {
            Column {
                OutlinedTextField(
                    alvo, { alvo = it.lowercase().removePrefix("@").filter { c -> c in 'a'..'z' || c in '0'..'9' || c == '_' || c == '.' }.take(20) },
                    label = { Text("@ da pessoa") }, prefix = { Text("@") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                )
                erro?.let { Text(it, color = Cores.Erro, modifier = Modifier.padding(top = 6.dp)) }
            }
        },
        confirmButton = {
            TextButton(enabled = alvo.length >= 3 && !buscando, onClick = {
                buscando = true; erro = null
                escopo.launch {
                    try { val c = m.adicionarContato(alvo); fechar(); abrir(c.usuario) }
                    catch (e: Exception) { erro = e.message ?: "Não achei ninguém" }
                    finally { buscando = false }
                }
            }) { Text(if (buscando) "Procurando…" else "Chamar") }
        },
        dismissButton = { TextButton(onClick = fechar) { Text("Cancelar") } },
    )
}

// ---------------- ajustes ----------------

@Composable
fun TelaAjustes(m: Mensageiro, voltar: () -> Unit) {
    var nome by remember { mutableStateOf(m.nome) }
    var servidor by remember { mutableStateOf(m.servidor) }
    var salvo by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Cores.Creme)) {
        BarraTopo(voltar) { Text("Ajustes", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
        Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(m.nome, 64.dp)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(m.nome, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("@${m.usuario}", color = Cores.TextoSuave)
                }
            }
            Spacer(Modifier.height(20.dp))
            OutlinedTextField(nome, { nome = it.take(40); salvo = false }, label = { Text("Seu nome (a galera vê)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(servidor, { servidor = it.trim(); salvo = false }, label = { Text("Servidor") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { m.mudarNome(nome); m.mudarServidor(servidor); m.desligar(); m.ligar(); salvo = true },
                colors = ButtonDefaults.buttonColors(containerColor = Cores.Caramelo),
            ) { Text(if (salvo) "Salvo! ✓" else "Salvar") }
            Spacer(Modifier.height(28.dp))
            Text("Privacidade", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Cores.Marrom)
            Spacer(Modifier.height(6.dp))
            Text(
                "• Mensagens, fotos, vídeos, arquivos e figurinhas são cifrados no seu celular (HPKE X25519 + AES-256-GCM, " +
                    "biblioteca Tink) e assinados (Ed25519). O servidor só repassa envelopes fechados.\n" +
                    "• O servidor guarda só seu @ e suas chaves públicas. Mensagens esperando entrega ficam lá cifradas, " +
                    "no máximo 30 dias, e somem assim que chegam.\n" +
                    "• Fotos saem sem metadados (localização, modelo do celular).\n" +
                    "• Notificações não mostram nome nem trecho da conversa.\n" +
                    "• Sem anúncios, sem rastreio, sem análise de uso.\n" +
                    "• Compare o código de segurança com seus contatos (toque no nome dentro da conversa).",
                fontSize = 14.sp, color = Cores.Texto, lineHeight = 20.sp,
            )
            Spacer(Modifier.height(20.dp))
            Text("Caramelo ${BuildConfig.VERSION_NAME} · versão de testes", fontSize = 12.sp, color = Cores.TextoSuave)
        }
    }
}
