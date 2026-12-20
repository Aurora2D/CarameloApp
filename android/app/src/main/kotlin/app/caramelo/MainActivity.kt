package app.caramelo

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import app.caramelo.ui.TelaAjustes
import app.caramelo.ui.TelaCadastro
import app.caramelo.ui.TelaChat
import app.caramelo.ui.TelaContato
import app.caramelo.ui.TelaConversas
import app.caramelo.ui.TelaCriarFigurinha
import app.caramelo.ui.TemaCaramelo

sealed interface Tela {
    data object Conversas : Tela
    data class Chat(val usuario: String) : Tela
    data class Contato(val usuario: String) : Tela
    data object CriarFigurinha : Tela
    data object Ajustes : Tela
}

class MainActivity : ComponentActivity() {

    private val pedirAvisos = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val m = Mensageiro.de(this)
        setContent { TemaCaramelo { App(m) } }
    }

    override fun onStart() {
        super.onStart()
        Avisos.emPrimeiroPlano = true
        Avisos.limpar(this)
        Mensageiro.de(this).ligar()
    }

    override fun onStop() {
        super.onStop()
        Avisos.emPrimeiroPlano = false
        Mensageiro.de(this).desligar()
    }

    fun pedirPermissaoAvisos() {
        if (Build.VERSION.SDK_INT >= 33) pedirAvisos.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    @Composable
    private fun App(m: Mensageiro) {
        val versao by m.versao.collectAsState()
        // Lido junto com a versão: quando o cadastro termina, a versão muda e a tela troca sozinha.
        val cadastrado = remember(versao) { m.cadastrado }
        if (!cadastrado) {
            TelaCadastro(m) { m.ligar(); pedirPermissaoAvisos() }
            return
        }
        LaunchedEffect(Unit) { pedirPermissaoAvisos() }
        val pilha = remember { mutableStateListOf<Tela>(Tela.Conversas) }
        val ir: (Tela) -> Unit = { pilha.add(it) }
        val voltar: () -> Unit = { if (pilha.size > 1) pilha.removeAt(pilha.lastIndex) }
        BackHandler(enabled = pilha.size > 1) { voltar() }
        when (val t = pilha.last()) {
            Tela.Conversas -> TelaConversas(m, versao, ir)
            is Tela.Chat -> TelaChat(m, versao, t.usuario, ir, voltar)
            is Tela.Contato -> TelaContato(m, versao, t.usuario, voltar)
            Tela.CriarFigurinha -> TelaCriarFigurinha(voltar)
            Tela.Ajustes -> TelaAjustes(m, voltar)
        }
    }
}
