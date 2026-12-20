package app.caramelo.ui

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.caramelo.Figurinhas
import app.caramelo.Mensageiro
import app.caramelo.Midia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ---------------- dados do contato + código de segurança ----------------

@Composable
fun TelaContato(m: Mensageiro, versao: Long, usuario: String, voltar: () -> Unit) {
    val c = remember(versao) { m.banco.contato(usuario) } ?: run { voltar(); return }
    var apagar by remember { mutableStateOf(false) }
    val codigo = remember(c.assina.contentHashCode()) { m.codigoSeguranca(c) }
    Column(Modifier.fillMaxSize().background(Cores.Creme)) {
        BarraTopo(voltar) { Text("Contato", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
        Column(
            Modifier.fillMaxSize().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Avatar(c.nome, 96.dp)
            Spacer(Modifier.height(10.dp))
            Text(c.nome, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Cores.Marrom)
            Text("@${c.usuario}", color = Cores.TextoSuave)
            Spacer(Modifier.height(24.dp))
            if (c.chaveMudou) {
                Text(
                    "⚠ O código de segurança mudou. Normal se a pessoa trocou de celular ou reinstalou o app. " +
                        "Se não foi isso, confira o código abaixo com ela pessoalmente.",
                    Modifier.fillMaxWidth().background(Color(0xFFFFE2B8), RoundedCornerShape(12.dp)).padding(12.dp),
                    fontSize = 14.sp, color = Cores.Marrom,
                )
                TextButton(onClick = { m.dispensarAvisoChave(c.usuario) }) { Text("Entendi, tá tudo certo") }
                Spacer(Modifier.height(12.dp))
            }
            Text("🔒 Código de segurança", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Cores.Marrom)
            Spacer(Modifier.height(10.dp))
            val blocos = codigo.split(" ")
            Column(
                Modifier.background(Color.White, RoundedCornerShape(14.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                blocos.chunked(4).forEach { linha ->
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        linha.forEach { Text(it, fontFamily = FontFamily.Monospace, fontSize = 18.sp, color = Cores.Texto) }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Se esses números forem iguais no celular de ${c.nome}, a conversa de vocês está protegida e ninguém está no meio.",
                fontSize = 13.sp, color = Cores.TextoSuave, textAlign = TextAlign.Center,
            )
            val midias = remember(versao) { m.banco.midias(c.usuario) }
            if (midias.isNotEmpty()) {
                Spacer(Modifier.height(28.dp))
                Text("🖼 Mídia (${midias.size})", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Cores.Marrom, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                midias.take(60).chunked(3).forEach { linha ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        linha.forEach { msg -> MiniaturaGaleria(msg, Modifier.weight(1f)) }
                        repeat(3 - linha.size) { Spacer(Modifier.weight(1f)) }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
            Spacer(Modifier.height(32.dp))
            OutlinedButton(onClick = { apagar = true }, border = BorderStroke(1.dp, Cores.Erro)) {
                Text("Apagar conversa", color = Cores.Erro)
            }
        }
    }
    if (apagar) AlertDialog(
        onDismissRequest = { apagar = false },
        title = { Text("Apagar a conversa?") },
        text = { Text("As mensagens somem só deste celular.") },
        confirmButton = { TextButton(onClick = { m.apagarConversa(c.usuario); apagar = false; voltar() }) { Text("Apagar", color = Cores.Erro) } },
        dismissButton = { TextButton(onClick = { apagar = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun MiniaturaGaleria(msg: app.caramelo.Mensagem, modifier: Modifier) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, msg.anexo) {
        value = msg.anexo?.let { withContext(Dispatchers.IO) { if (msg.tipo == app.caramelo.Tipo.VIDEO) Midia.miniaturaVideo(it) else Midia.miniaturaImagem(it, 400) } }
    }
    Box(modifier.aspectRatio(1f).background(Color(0x22000000), RoundedCornerShape(6.dp)).clip(RoundedCornerShape(6.dp)).clickable { Midia.abrir(ctx, msg) }, contentAlignment = Alignment.Center) {
        bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop) }
        if (msg.tipo == app.caramelo.Tipo.VIDEO) Text("▶", color = Color.White, fontSize = 22.sp)
    }
}

// ---------------- fábrica de figurinhas ----------------

@Composable
fun TelaCriarFigurinha(voltar: () -> Unit) {
    val ctx = LocalContext.current
    var uri by remember { mutableStateOf<Uri?>(null) }
    var cima by remember { mutableStateOf("") }
    var baixo by remember { mutableStateOf("") }
    val pegar = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) uri = it }
    val fonte by produceState<Bitmap?>(null, uri) {
        value = uri?.let { u -> withContext(Dispatchers.IO) { runCatching { Midia.abrirBitmap(ctx, u, 1024) }.getOrNull() } }
    }
    val previa by produceState<Bitmap?>(null, fonte, cima, baixo) {
        value = fonte?.let { f -> withContext(Dispatchers.Default) { Figurinhas.renderizar(f, cima, baixo) } }
    }

    Column(Modifier.fillMaxSize().background(Cores.Creme)) {
        BarraTopo(voltar) { Text("Criar figurinha", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
        Column(
            Modifier.fillMaxSize().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(260.dp).background(Color(0x14E8892B), RoundedCornerShape(24.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val p = previa
                if (p != null) Image(p.asImageBitmap(), null, Modifier.fillMaxSize().padding(8.dp))
                else Text("Escolha uma foto e\nvire meme! 😂", textAlign = TextAlign.Center, color = Cores.TextoSuave, fontSize = 16.sp)
            }
            Spacer(Modifier.height(14.dp))
            OutlinedButton(onClick = { pegar.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Text(if (uri == null) "🖼  Escolher foto" else "🖼  Trocar foto")
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(cima, { cima = it.take(40) }, label = { Text("Texto de cima") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(baixo, { baixo = it.take(40) }, label = { Text("Texto de baixo") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(16.dp))
            Button(
                enabled = previa != null,
                onClick = {
                    Figurinhas.salvar(ctx, previa!!)
                    Toast.makeText(ctx, "Figurinha salva em ⭐ Minhas!", Toast.LENGTH_SHORT).show()
                    voltar()
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(25.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Cores.Caramelo),
            ) { Text("Salvar figurinha", fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(10.dp))
            Text("Ela fica em ⭐ Minhas, no painel de figurinhas da conversa.", fontSize = 12.sp, color = Cores.TextoSuave)
        }
    }
}
