package app.caramelo

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Avisos de mensagem nova. Sempre genéricos: nem nome de quem mandou nem trecho da conversa
 * aparecem na notificação (nada de conteúdo passando por serviços de terceiros ou na tela bloqueada).
 */
object Avisos {
    private const val CANAL = "mensagens"
    @Volatile var emPrimeiroPlano = false

    fun criarCanal(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CANAL, "Mensagens", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Avisa quando chega mensagem nova"
        })
    }

    fun mostrar(ctx: Context, naoLidas: Int) {
        if (emPrimeiroPlano || naoLidas <= 0) return
        if (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val abrir = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val texto = if (naoLidas == 1) "Você tem 1 mensagem nova" else "Você tem $naoLidas mensagens novas"
        val n = NotificationCompat.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_aviso)
            .setContentTitle("Au au! 🐶")
            .setContentText(texto)
            .setNumber(naoLidas)
            .setColor(0xFFE8892B.toInt())
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(ctx, CANAL).setSmallIcon(R.drawable.ic_aviso).setContentTitle("Caramelo").setContentText("Mensagem nova").build()
            )
            .setContentIntent(abrir)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(1, n)
    }

    fun limpar(ctx: Context) = NotificationManagerCompat.from(ctx).cancel(1)

    /** Sem servidor de push nesta versão: o sistema acorda o app a cada ~15 min para olhar a caixa. */
    fun agendarConferencia(ctx: Context) {
        val pedido = PeriodicWorkRequestBuilder<Conferencia>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("conferir-caixa", ExistingPeriodicWorkPolicy.KEEP, pedido)
    }
}

class Conferencia(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val m = Mensageiro.de(applicationContext)
        if (!m.cadastrado) return Result.success()
        return try {
            m.enviarPendentes()
            if (m.receber(esperar = false) > 0) Avisos.mostrar(applicationContext, m.banco.totalNaoLidas())
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

class CarameloApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Chaves.registrarAlgoritmos()
        Avisos.criarCanal(this)
        Avisos.agendarConferencia(this)
    }
}
