package app.caramelo

import android.content.Context
import com.google.crypto.tink.HybridDecrypt
import com.google.crypto.tink.HybridEncrypt
import com.google.crypto.tink.KeyTemplate
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.PublicKeySign
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.hybrid.HpkeParameters
import com.google.crypto.tink.hybrid.HpkePublicKey
import com.google.crypto.tink.hybrid.HybridConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import com.google.crypto.tink.signature.Ed25519Parameters
import com.google.crypto.tink.signature.Ed25519PublicKey
import com.google.crypto.tink.signature.SignatureConfig
import com.google.crypto.tink.subtle.Ed25519Verify
import com.google.crypto.tink.util.Bytes
import java.security.MessageDigest

/**
 * Chaves do aparelho, guardadas pelo Tink cifradas com uma chave-mestra do Android Keystore.
 *
 * - cifra: HPKE (RFC 9180) X25519 + HKDF-SHA256 + AES-256-GCM. Quem manda cifra para a chave pública
 *   do destinatário; só o aparelho dele abre.
 * - assinatura: Ed25519. Prova quem mandou e autentica o aparelho no servidor.
 *
 * Nada de criptografia própria: só primitivas prontas e auditadas do Tink.
 */
class Chaves private constructor(private val cifraPrivada: KeysetHandle, private val assinaPrivada: KeysetHandle) {

    val cifraPublica: ByteArray =
        (cifraPrivada.publicKeysetHandle.primary.key as HpkePublicKey).publicKeyBytes.toByteArray()
    val assinaPublica: ByteArray =
        (assinaPrivada.publicKeysetHandle.primary.key as Ed25519PublicKey).publicKeyBytes.toByteArray()

    private val assinador = assinaPrivada.getPrimitive(RegistryConfiguration.get(), PublicKeySign::class.java)
    private val decifrador = cifraPrivada.getPrimitive(RegistryConfiguration.get(), HybridDecrypt::class.java)

    fun assinar(dados: ByteArray): ByteArray = assinador.sign(dados)
    fun assinar(texto: String): String = b64(assinar(texto.toByteArray()))

    fun abrir(envelope: ByteArray): ByteArray = decifrador.decrypt(envelope, CONTEXTO)

    companion object {
        private val CONTEXTO = "caramelo-v1".toByteArray()
        private const val PREFS = "caramelo_chaves"

        private val HPKE: HpkeParameters = HpkeParameters.builder()
            .setVariant(HpkeParameters.Variant.NO_PREFIX)
            .setKemId(HpkeParameters.KemId.DHKEM_X25519_HKDF_SHA256)
            .setKdfId(HpkeParameters.KdfId.HKDF_SHA256)
            .setAeadId(HpkeParameters.AeadId.AES_256_GCM)
            .build()

        @Volatile private var registrado = false
        fun registrarAlgoritmos() {
            if (registrado) return
            synchronized(this) {
                if (!registrado) { HybridConfig.register(); SignatureConfig.register(); registrado = true }
            }
        }

        private fun carregar(ctx: Context, nome: String, modelo: KeyTemplate): KeysetHandle =
            AndroidKeysetManager.Builder()
                .withSharedPref(ctx, nome, PREFS)
                .withKeyTemplate(modelo)
                .withMasterKeyUri("android-keystore://caramelo_mestra")
                .build()
                .keysetHandle

        @Volatile private var atual: Chaves? = null
        fun doAparelho(ctx: Context): Chaves = atual ?: synchronized(this) {
            atual ?: run {
                registrarAlgoritmos()
                Chaves(
                    carregar(ctx.applicationContext, "cifra", KeyTemplate.createFrom(HPKE)),
                    carregar(ctx.applicationContext, "assinatura", KeyTemplate.createFrom(Ed25519Parameters.create(Ed25519Parameters.Variant.NO_PREFIX))),
                ).also { atual = it }
            }
        }

        /** Cifra para a chave pública (32 bytes, X25519) de outra pessoa. */
        fun selar(cifraPublicaDoOutro: ByteArray, dados: ByteArray): ByteArray {
            registrarAlgoritmos()
            val chave = HpkePublicKey.create(HPKE, Bytes.copyFrom(cifraPublicaDoOutro), null)
            val handle = KeysetHandle.newBuilder()
                .addEntry(KeysetHandle.importKey(chave).withRandomId().makePrimary())
                .build()
            return handle.getPrimitive(RegistryConfiguration.get(), HybridEncrypt::class.java).encrypt(dados, CONTEXTO)
        }

        fun conferir(assinaPublica: ByteArray, dados: ByteArray, assinatura: ByteArray): Boolean =
            try { Ed25519Verify(assinaPublica).verify(assinatura, dados); true } catch (_: Exception) { false }

        /**
         * Código de segurança da conversa (igual nos dois aparelhos): 12 blocos de 5 números.
         * Se bater quando comparado pessoalmente, ninguém está no meio.
         */
        fun codigoSeguranca(eu: String, minhaAssina: ByteArray, outro: String, outraAssina: ByteArray): String {
            val partes = listOf(eu to minhaAssina, outro to outraAssina).sortedBy { it.first }
            val md = MessageDigest.getInstance("SHA-512")
            md.update("caramelo-codigo-v1".toByteArray())
            for ((u, k) in partes) { md.update(u.toByteArray()); md.update(0); md.update(k) }
            val h = md.digest()
            return (0 until 12).joinToString(" ") { i ->
                val v = ((h[i * 5].toLong() and 0xff) shl 32) or ((h[i * 5 + 1].toLong() and 0xff) shl 24) or
                    ((h[i * 5 + 2].toLong() and 0xff) shl 16) or ((h[i * 5 + 3].toLong() and 0xff) shl 8) or
                    (h[i * 5 + 4].toLong() and 0xff)
                "%05d".format(v % 100000)
            }
        }
    }
}

fun b64(b: ByteArray): String = android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP)
fun deB64(s: String): ByteArray = android.util.Base64.decode(s, android.util.Base64.NO_WRAP)
