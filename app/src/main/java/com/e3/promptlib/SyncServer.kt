package com.e3.promptlib

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Servidor HTTP mínimo que solo escucha en 127.0.0.1 (el móvil). El PC lo alcanza con
 * `adb forward`, así que los datos viajan únicamente por el cable USB.
 *   GET  /data  -> biblioteca completa en JSON
 *   POST /data  -> recibe la biblioteca del PC, la combina con la local y la guarda
 * Todas las peticiones necesitan la cabecera X-Pin con el PIN que se ve en pantalla.
 */
object SyncServer {
    const val PORT = 47821
    private const val MAX_BODY = 300 * 1024 * 1024

    private val _status = MutableStateFlow("Esperando al PC…")
    val status: StateFlow<String> = _status.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: ServerSocket? = null
    private var job: Job? = null

    @Synchronized
    fun start() {
        if (server != null) return
        try {
            val s = ServerSocket(PORT, 4, InetAddress.getByName("127.0.0.1"))
            server = s
            _status.value = "Esperando al PC…"
            job = scope.launch {
                while (isActive) {
                    val c = try { s.accept() } catch (e: Exception) { break }
                    launch { handle(c) }
                }
            }
        } catch (e: Exception) {
            _status.value = "No se pudo abrir el puerto $PORT. ¿Hay otra instancia abierta?"
        }
    }

    @Synchronized
    fun stop() {
        try { server?.close() } catch (_: Exception) {}
        server = null
        job?.cancel()
        job = null
    }

    private fun readLine(inp: InputStream, limit: Int): String? {
        val out = ByteArrayOutputStream()
        var prev = -1
        while (out.size() < limit) {
            val b = inp.read()
            if (b < 0) return null
            if (b == '\n'.code) {
                val bytes = out.toByteArray()
                val n = if (prev == '\r'.code && bytes.isNotEmpty()) bytes.size - 1 else bytes.size
                return String(bytes, 0, n, Charsets.ISO_8859_1)
            }
            out.write(b)
            prev = b
        }
        return null
    }

    private fun respond(s: Socket, code: Int, body: ByteArray) {
        val head = "HTTP/1.1 $code ${if (code == 200) "OK" else "Error"}\r\n" +
            "Content-Type: application/json; charset=utf-8\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Connection: close\r\n\r\n"
        val o = s.getOutputStream()
        o.write(head.toByteArray(Charsets.ISO_8859_1))
        o.write(body)
        o.flush()
    }

    private fun handle(sock: Socket) {
        try {
            sock.use { s ->
                s.soTimeout = 60_000
                val inp = BufferedInputStream(s.getInputStream(), 64 * 1024)
                val request = readLine(inp, 8192) ?: return
                val parts = request.split(" ")
                if (parts.size < 2) return
                val method = parts[0]
                val path = parts[1].substringBefore('?')
                val headers = HashMap<String, String>()
                while (true) {
                    val line = readLine(inp, 16384) ?: return
                    if (line.isEmpty()) break
                    val i = line.indexOf(':')
                    if (i > 0) headers[line.substring(0, i).trim().lowercase()] = line.substring(i + 1).trim()
                }
                val len = headers["content-length"]?.toIntOrNull() ?: 0
                if (len < 0 || len > MAX_BODY) { respond(s, 400, "{}".toByteArray()); return }
                val body = ByteArray(len)
                var read = 0
                while (read < len) {
                    val n = inp.read(body, read, len - read)
                    if (n < 0) return
                    read += n
                }
                val pin = headers["x-pin"] ?: ""
                if (!MessageDigest.isEqual(pin.toByteArray(), Settings.syncPin().toByteArray())) {
                    _status.value = "Un intento con PIN incorrecto"
                    respond(s, 403, "{\"error\":\"pin\"}".toByteArray())
                    return
                }
                if (method == "GET" && path == "/data") {
                    _status.value = "El PC está leyendo tus prompts…"
                    respond(s, 200, Json.libraryToString(Repo.lib.value).toByteArray(Charsets.UTF_8))
                } else if (method == "POST" && path == "/data") {
                    val incoming = Json.libraryFromString(String(body, Charsets.UTF_8))
                    val before = Repo.lib.value
                    val merged = Merge.merge(before, incoming)
                    val n = Merge.changes(before, merged)
                    Repo.backupNow("antes-de-sync")
                    Repo.replace(merged)
                    Repo.flush()
                    _status.value = "Sincronizado a las " + SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date()) +
                        (if (n > 0) " · $n cambios recibidos" else " · sin cambios")
                    respond(s, 200, "{\"ok\":true}".toByteArray())
                } else {
                    respond(s, 404, "{}".toByteArray())
                }
            }
        } catch (e: Exception) {
            _status.value = "Error al sincronizar: " + (e.message ?: "desconocido")
        }
    }
}
