package com.example.data.transfer

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

import kotlinx.coroutines.delay
import java.security.MessageDigest
import java.security.SecureRandom

data class OmniDropState(
    val isRunning: Boolean = false,
    val url: String = "",
    val port: Int = 8090,
    val rootDir: String = "",
    val pinRequired: Boolean = false,
    val sessionPin: String = "",
    val transferCount: Int = 0,
    val lastEvent: String = "Stopped",
    val clipboardText: String = ""
)

/**
 * Lightweight local Wi-Fi HTTP file server ("OmniDrop v2") with sleek dark web UI,
 * 64KB chunked streaming for 4GB+ uploads/downloads, folder ZIP downloads,
 * bi-directional LAN Clipboard Sync, random per-session 6-digit PIN lock,
 * idle auto-stop timer, constant-time PIN check, and strict canonical path confinement.
 */
class OmniDropServer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var idleWatchdogJob: Job? = null
    private var sharedRoot: File? = null
    private var activePin: String = ""
    @Volatile private var lastActivityMs: Long = 0L
    @Volatile private var sharedClipboard: String = ""

    private val _state = MutableStateFlow(OmniDropState())
    val state: StateFlow<OmniDropState> = _state.asStateFlow()

    fun updateClipboard(text: String) {
        val capped = text.take(16_384)
        sharedClipboard = capped
        _state.value = _state.value.copy(clipboardText = capped, lastEvent = "Clipboard updated from phone")
    }

    fun start(rootPath: String, pin: String = "", preferredPort: Int = 8090): Result<String> {
        stop()
        return runCatching {
            val root = File(rootPath).canonicalFile
            if (!root.exists() || !root.isDirectory) error("Invalid shared folder")
            val socket = try {
                ServerSocket(preferredPort)
            } catch (_: Throwable) {
                ServerSocket(0)
            }
            val actualPort = socket.localPort
            val ip = detectLocalIp() ?: "127.0.0.1"
            val url = "http://$ip:$actualPort"
            // Enforce random 6-digit per-session PIN when user leaves PIN blank
            val resolvedPin = pin.trim().takeIf { it.length >= 4 } ?: generateRandomPin()

            sharedRoot = root
            activePin = resolvedPin
            serverSocket = socket
            lastActivityMs = System.currentTimeMillis()
            _state.value = OmniDropState(
                isRunning = true,
                url = url,
                port = actualPort,
                rootDir = root.absolutePath,
                pinRequired = true,
                sessionPin = resolvedPin,
                transferCount = 0,
                lastEvent = "Ready on $url (auto-stops after 15m idle)",
                clipboardText = sharedClipboard
            )

            acceptJob = scope.launch {
                while (isActive && !socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    launch { handleClient(client) }
                }
            }
            idleWatchdogJob = scope.launch {
                while (isActive && serverSocket != null) {
                    delay(30_000L)
                    if (System.currentTimeMillis() - lastActivityMs >= IDLE_TIMEOUT_MS) {
                        stop()
                        break
                    }
                }
            }
            url
        }
    }

    fun stop() {
        idleWatchdogJob?.cancel()
        idleWatchdogJob = null
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        activePin = ""
        _state.value = OmniDropState(isRunning = false, lastEvent = "Stopped")
    }

    private fun handleClient(socket: Socket) {
        lastActivityMs = System.currentTimeMillis()
        socket.use { s ->
            s.soTimeout = 30_000
            val input = BufferedInputStream(s.getInputStream(), 64 * 1024)
            val output = BufferedOutputStream(s.getOutputStream(), 64 * 1024)
            val requestLine = readLine(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val fullTarget = parts[1]

            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
            }

            val qIdx = fullTarget.indexOf('?')
            val path = if (qIdx >= 0) fullTarget.substring(0, qIdx) else fullTarget
            val query = if (qIdx >= 0) parseQuery(fullTarget.substring(qIdx + 1)) else emptyMap()

            // Mandatory constant-time PIN gate on all API endpoints
            if (activePin.isNotEmpty() && path != "/" && path != "/favicon.ico") {
                val providedPin = headers["x-omnidrop-pin"] ?: query["pin"] ?: ""
                val ok = MessageDigest.isEqual(
                    activePin.toByteArray(Charsets.UTF_8),
                    providedPin.toByteArray(Charsets.UTF_8)
                )
                if (!ok) {
                    sendJson(output, 401, """{"error":"PIN required"}""")
                    return
                }
            }

            when {
                method == "GET" && path == "/" -> sendHtml(output, dashboardHtml(activePin.isNotEmpty()))
                method == "GET" && path == "/api/list" -> handleList(output, query["path"] ?: "")
                method == "GET" && path == "/api/download" -> handleDownload(output, query["path"] ?: "")
                method == "GET" && path == "/api/zip" -> handleZipDownload(output, query["path"] ?: "")
                method == "POST" && path == "/api/upload" -> handleUpload(input, output, headers, query["dir"] ?: "", query["name"] ?: "upload.bin")
                method == "GET" && path == "/api/clipboard" -> sendJson(output, 200, JSONObject().put("text", sharedClipboard).toString())
                method == "POST" && path == "/api/clipboard" -> handleClipboardPost(input, output, headers)
                else -> sendJson(output, 404, """{"error":"Not found"}""")
            }
        }
    }

    private fun handleClipboardPost(
        input: BufferedInputStream,
        out: BufferedOutputStream,
        headers: Map<String, String>
    ) {
        val len = (headers["content-length"]?.toIntOrNull() ?: 0).coerceIn(0, 16_384)
        val buf = ByteArray(len)
        var readTotal = 0
        while (readTotal < len) {
            val r = input.read(buf, readTotal, len - readTotal)
            if (r <= 0) break
            readTotal += r
        }
        val text = String(buf, 0, readTotal, Charsets.UTF_8)
        sharedClipboard = text
        _state.value = _state.value.copy(clipboardText = text, lastEvent = "Clipboard received from LAN")
        sendJson(out, 200, """{"ok":true}""")
    }

    private fun resolveSafe(relPath: String): File? {
        val base = sharedRoot ?: return null
        val cleaned = relPath.replace('\\', '/').trimStart('/')
        val candidate = File(base, cleaned).canonicalFile
        val basePrefix = if (base.path.endsWith(File.separator)) base.path else base.path + File.separator
        return if (candidate.path == base.path || candidate.path.startsWith(basePrefix)) candidate else null
    }

    private fun handleList(out: BufferedOutputStream, relPath: String) {
        val dir = resolveSafe(relPath)
        if (dir == null || !dir.exists() || !dir.isDirectory) {
            sendJson(out, 403, """{"error":"Invalid path"}""")
            return
        }
        val base = sharedRoot!!.path
        val items = JSONArray()
        dir.listFiles()
            ?.filter { !it.name.startsWith(".") }
            ?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
            ?.forEach { f ->
                val rel = f.canonicalPath.removePrefix(base).trimStart(File.separatorChar).replace(File.separatorChar, '/')
                items.put(JSONObject().apply {
                    put("name", f.name)
                    put("rel", rel)
                    put("isDir", f.isDirectory)
                    put("size", if (f.isDirectory) 0L else f.length())
                    put("mtime", f.lastModified())
                })
            }
        val resp = JSONObject().apply {
            put("cwd", relPath.trim('/'))
            put("items", items)
        }
        sendJson(out, 200, resp.toString())
    }

    private fun handleDownload(out: BufferedOutputStream, relPath: String) {
        val file = resolveSafe(relPath)
        if (file == null || !file.exists() || !file.isFile) {
            sendJson(out, 404, """{"error":"File not found"}""")
            return
        }
        val safeName = file.name.replace("\"", "_")
        val hdr = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: application/octet-stream\r\n")
            append("Content-Disposition: attachment; filename=\"$safeName\"\r\n")
            append("Content-Length: ${file.length()}\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(hdr.toByteArray(Charsets.UTF_8))
        FileInputStream(file).use { input -> input.copyTo(out, 64 * 1024) }
        out.flush()
        bumpTransfer("Downloaded ${file.name}")
    }

    private fun handleZipDownload(out: BufferedOutputStream, relPath: String) {
        val dir = resolveSafe(relPath)
        if (dir == null || !dir.exists()) {
            sendJson(out, 404, """{"error":"Folder not found"}""")
            return
        }
        val zipName = "${dir.name.ifBlank { "omnifiles" }}.zip".replace("\"", "_")
        val hdr = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: application/zip\r\n")
            append("Content-Disposition: attachment; filename=\"$zipName\"\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(hdr.toByteArray(Charsets.UTF_8))
        ZipOutputStream(out).use { zos ->
            zipFolder(dir, dir.name, zos)
        }
        bumpTransfer("Zipped ${dir.name}")
    }

    private fun zipFolder(file: File, entryName: String, zos: ZipOutputStream) {
        if (file.isDirectory) {
            file.listFiles()?.forEach { child ->
                if (!child.name.startsWith(".")) {
                    zipFolder(child, "$entryName/${child.name}", zos)
                }
            }
        } else {
            zos.putNextEntry(ZipEntry(entryName))
            FileInputStream(file).use { it.copyTo(zos, 32 * 1024) }
            zos.closeEntry()
        }
    }

    private fun handleUpload(
        input: BufferedInputStream,
        out: BufferedOutputStream,
        headers: Map<String, String>,
        relDir: String,
        rawName: String
    ) {
        val dir = resolveSafe(relDir)
        if (dir == null || !dir.exists() || !dir.isDirectory) {
            sendJson(out, 403, """{"error":"Invalid upload folder"}""")
            return
        }
        val safeName = File(rawName).name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "upload.bin" }
        val target = resolveSafe(if (relDir.isBlank()) safeName else "$relDir/$safeName") ?: run {
            sendJson(out, 403, """{"error":"Blocked filename"}""")
            return
        }
        val contentLength = headers["content-length"]?.toLongOrNull() ?: 0L
        var remaining = contentLength
        val buf = ByteArray(64 * 1024)
        FileOutputStream(target).use { fos ->
            while (remaining > 0) {
                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                val r = input.read(buf, 0, toRead)
                if (r <= 0) break
                fos.write(buf, 0, r)
                remaining -= r
            }
        }
        bumpTransfer("Uploaded ${target.name}")
        sendJson(out, 200, """{"ok":true,"name":"${target.name.replace("\"", "")}"}""")
    }

    private fun bumpTransfer(msg: String) {
        val cur = _state.value
        _state.value = cur.copy(transferCount = cur.transferCount + 1, lastEvent = msg)
    }

    private fun readLine(input: BufferedInputStream): String? {
        val baos = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) return if (baos.size() == 0) null else baos.toString(Charsets.UTF_8.name())
            if (b == '\n'.code) break
            if (b != '\r'.code) baos.write(b)
        }
        return baos.toString(Charsets.UTF_8.name())
    }

    private fun parseQuery(q: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        q.split("&").forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                map[k] = v
            }
        }
        return map
    }

    private fun sendHtml(out: BufferedOutputStream, html: String) {
        val bytes = html.toByteArray(Charsets.UTF_8)
        val hdr = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(hdr.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    private fun sendJson(out: BufferedOutputStream, code: Int, json: String) {
        val status = when (code) {
            200 -> "OK"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            else -> "Not Found"
        }
        val bytes = json.toByteArray(Charsets.UTF_8)
        val hdr = "HTTP/1.1 $code $status\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(hdr.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    private fun dashboardHtml(pinRequired: Boolean): String = """
        <!DOCTYPE html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
        <title>OmniDrop · OmniFiles Wi-Fi Transfer</title>
        <style>
        body{margin:0;background:#000;color:#f1f5f9;font-family:system-ui,-apple-system,sans-serif;padding:24px}
        .wrap{max-width:860px;margin:0 auto}
        header{display:flex;justify-content:space-between;align-items:center;margin-bottom:20px}
        h1{margin:0;font-size:22px;color:#00e5a3;letter-spacing:-0.5px}
        .drop{border:2px dashed #273142;border-radius:16px;padding:28px;text-align:center;background:#0b0e14;margin-bottom:18px;cursor:pointer;transition:.2s}
        .drop.over{border-color:#00e5a3;background:#003b29}
        .bar{display:flex;gap:8px;align-items:center;margin-bottom:14px;flex-wrap:wrap}
        button,a.btn{background:#121720;color:#f1f5f9;border:1px solid #273142;padding:8px 14px;border-radius:10px;text-decoration:none;cursor:pointer;font-size:13px}
        button.pri{background:#00e5a3;color:#001a11;border:none;font-weight:600}
        .list{background:#0b0e14;border:1px solid #1c2330;border-radius:16px;overflow:hidden}
        .row{display:flex;justify-content:space-between;align-items:center;padding:12px 16px;border-bottom:1px solid #1c2330;gap:12px}
        .row:last-child{border-bottom:none}
        .name{flex:1;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;cursor:pointer}
        .meta{color:#64748b;font-size:12px;font-family:monospace}
        input.pin{background:#121720;color:#fff;border:1px solid #273142;border-radius:10px;padding:8px 12px;width:110px}
        </style></head><body><div class="wrap">
        <header><h1>⚡ OmniDrop</h1><span class="meta" id="status">Ready</span></header>
        ${if (pinRequired) """<div class="bar"><input id="pin" class="pin" placeholder="4-digit PIN" maxlength="8"><button class="pri" onclick="load(cwd)">Unlock</button></div>""" else ""}
        <div class="drop" id="drop" onclick="document.getElementById('file').click()">
          <strong>Drop files here</strong> or click to upload directly to your phone
          <input id="file" type="file" multiple style="display:none" onchange="uploadFiles(this.files)">
        </div>
        <div class="bar"><button onclick="up()">⬆ Up</button><span class="meta" id="cwd">/</span><button onclick="dlZip()">⬇ Download Folder ZIP</button></div>
        <div class="bar" style="flex-direction:column;align-items:stretch;background:#0b0e14;border:1px solid #1c2330;border-radius:14px;padding:12px">
          <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:6px">
            <strong style="font-size:13px;color:#00e5a3">LAN Clipboard Sync</strong>
            <div style="display:flex;gap:6px"><button onclick="pullClip()">Pull</button><button class="pri" onclick="pushClip()">Send to Phone</button></div>
          </div>
          <textarea id="clip" rows="2" placeholder="Beam links or notes between PC and phone…" style="background:#121720;color:#f1f5f9;border:1px solid #273142;border-radius:8px;padding:8px;font-family:monospace;resize:vertical"></textarea>
        </div>
        <div class="list" id="list"></div></div>
        <script>
        let cwd='';const getPin=()=>document.getElementById('pin')?.value||'';
        const fmt=b=>b<1024?b+' B':b<1048576?(b/1024).toFixed(1)+' KB':b<1073741824?(b/1048576).toFixed(1)+' MB':(b/1073741824).toFixed(2)+' GB';
        async function pullClip(){const r=await fetch('/api/clipboard',{headers:{'X-OmniDrop-PIN':getPin()}});if(r.ok){const d=await r.json();document.getElementById('clip').value=d.text||'';}}
        async function pushClip(){const t=document.getElementById('clip').value;const r=await fetch('/api/clipboard',{method:'POST',headers:{'X-OmniDrop-PIN':getPin()},body:t});if(r.ok)document.getElementById('status').textContent='Clipboard sent';}
        async function load(p){cwd=p;const r=await fetch('/api/list?path='+encodeURIComponent(p)+'&pin='+encodeURIComponent(getPin()));
          if(r.status===401){document.getElementById('status').textContent='Enter PIN';return;}
          const d=await r.json();document.getElementById('cwd').textContent='/'+d.cwd;
          const el=document.getElementById('list');el.innerHTML='';
          d.items.forEach(i=>{const row=document.createElement('div');row.className='row';
            const n=document.createElement('div');n.className='name';n.textContent=(i.isDir?'📁 ':'📄 ')+i.name;
            n.onclick=()=>i.isDir?load(i.rel):location='/api/download?path='+encodeURIComponent(i.rel)+'&pin='+encodeURIComponent(getPin());
            const m=document.createElement('span');m.className='meta';m.textContent=i.isDir?'Folder':fmt(i.size);
            row.appendChild(n);row.appendChild(m);el.appendChild(row);});
          document.getElementById('status').textContent=d.items.length+' items';}
        function up(){if(!cwd)return;const parts=cwd.split('/');parts.pop();load(parts.join('/'));}
        function dlZip(){location='/api/zip?path='+encodeURIComponent(cwd)+'&pin='+encodeURIComponent(getPin());}
        async function uploadFiles(files){for(const f of files){document.getElementById('status').textContent='Uploading '+f.name+'…';
          await fetch('/api/upload?dir='+encodeURIComponent(cwd)+'&name='+encodeURIComponent(f.name)+'&pin='+encodeURIComponent(getPin()),{method:'POST',body:f});}
          load(cwd);}
        const dz=document.getElementById('drop');
        dz.ondragover=e=>{e.preventDefault();dz.classList.add('over')};
        dz.ondragleave=()=>dz.classList.remove('over');
        dz.ondrop=e=>{e.preventDefault();dz.classList.remove('over');uploadFiles(e.dataTransfer.files)};
        load('');
        </script></body></html>
    """.trimIndent()

    companion object {
        private const val IDLE_TIMEOUT_MS = 15L * 60L * 1000L

        fun generateRandomPin(): String {
            val code = SecureRandom().nextInt(900_000) + 100_000
            return code.toString()
        }

        fun detectLocalIp(): String? {
            return runCatching {
                NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
                    .firstOrNull { !it.isLoopbackAddress && it is Inet4Address }?.hostAddress
            }.getOrNull()
        }

        fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? {
            return runCatching {
                val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
                val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
                for (x in 0 until sizePx) {
                    for (y in 0 until sizePx) {
                        bmp.setPixel(x, y, if (matrix.get(x, y)) Color.BLACK else Color.WHITE)
                    }
                }
                bmp
            }.getOrNull()
        }
    }
}
