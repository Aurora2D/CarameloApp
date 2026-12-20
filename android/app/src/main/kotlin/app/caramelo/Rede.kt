package app.caramelo

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Erro com resposta do servidor (a mensagem já vem em português, pronta para mostrar). */
class ErroServidor(val status: Int, mensagem: String) : IOException(mensagem)

/** HTTP mínimo com o carteiro do Caramelo. Tudo que é sensível já sai daqui cifrado. */
class Rede(private val base: String) {

    fun saude(): Boolean = try { get("/v1/saude").optBoolean("ok") } catch (_: Exception) { false }

    fun conta(usuario: String): JSONObject = get("/v1/contas/" + URLEncoder.encode(usuario, "UTF-8"))

    fun post(caminho: String, corpo: JSONObject, leituraMs: Int = 30_000): JSONObject {
        val con = abrir(caminho, leituraMs)
        con.requestMethod = "POST"
        con.doOutput = true
        con.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        val bytes = corpo.toString().toByteArray()
        con.setFixedLengthStreamingMode(bytes.size)
        con.outputStream.use { it.write(bytes) }
        return ler(con)
    }

    private fun get(caminho: String): JSONObject {
        val con = abrir(caminho, 15_000)
        return ler(con)
    }

    private fun abrir(caminho: String, leituraMs: Int): HttpURLConnection {
        val con = URL(base.trimEnd('/') + caminho).openConnection() as HttpURLConnection
        con.connectTimeout = 10_000
        con.readTimeout = leituraMs
        con.useCaches = false
        return con
    }

    private fun ler(con: HttpURLConnection): JSONObject {
        try {
            val status = con.responseCode
            val txt = (if (status in 200..299) con.inputStream else con.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty()
            val json = try { JSONObject(txt) } catch (_: Exception) { JSONObject() }
            if (status !in 200..299) throw ErroServidor(status, json.optString("erro").ifBlank { "o servidor respondeu $status" })
            return json
        } finally {
            con.disconnect()
        }
    }
}
