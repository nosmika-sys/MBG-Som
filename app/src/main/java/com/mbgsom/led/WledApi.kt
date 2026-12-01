package com.mbgsom.led

import android.content.Context
import android.net.ConnectivityManager
import java.net.Inet4Address
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * No carro o celular fica no Wi-Fi do WLED (sem internet) e o Android tende a mandar
 * tudo pelos dados móveis. Aqui a gente prende o app no Wi-Fi.
 */
class WifiBinder(context: Context) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private var callback: ConnectivityManager.NetworkCallback? = null

    @Volatile
    var network: Network? = null
        private set

    fun start() {
        if (callback != null) return
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(net: Network) {
                network = net
                runCatching { cm.bindProcessToNetwork(net) }
            }

            override fun onLost(net: Network) {
                if (network == net) {
                    network = null
                    runCatching { cm.bindProcessToNetwork(null) }
                }
            }
        }
        callback = cb
        runCatching { cm.registerNetworkCallback(request, cb) }
    }

    /** IP do celular na rede Wi-Fi atual (pra saber qual faixa procurar). */
    fun localIpv4(): Inet4Address? {
        val net = network ?: return null
        val lp = runCatching { cm.getLinkProperties(net) }.getOrNull() ?: return null
        return lp.linkAddresses.map { it.address }.filterIsInstance<Inet4Address>().firstOrNull()
    }

    fun stop() {
        callback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        callback = null
    }
}

class WledApi(private val networkProvider: () -> Network?) {

    @Volatile
    var host: String = "4.3.2.1"

    private fun open(path: String, readTimeout: Int = 6000): HttpURLConnection {
        val url = URL("http://$host$path")
        val net = networkProvider()
        val conn = (net?.openConnection(url) ?: url.openConnection()) as HttpURLConnection
        conn.connectTimeout = 3000
        conn.readTimeout = readTimeout
        conn.useCaches = false
        return conn
    }

    private suspend fun get(path: String): String = withContext(Dispatchers.IO) {
        val c = open(path)
        try {
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private suspend fun post(path: String, body: String): String = withContext(Dispatchers.IO) {
        val c = open(path)
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    suspend fun info(): JSONObject = JSONObject(get("/api/info"))
    suspend fun state(): JSONObject = JSONObject(get("/api/state"))
    suspend fun effects(): JSONArray = JSONArray(get("/api/effects"))
    suspend fun scenes(): JSONArray = JSONArray(get("/api/scenes"))
    suspend fun config(): JSONObject = JSONObject(get("/api/config"))
    suspend fun audio(): JSONObject = JSONObject(get("/api/audio"))

    suspend fun sendState(json: JSONObject): JSONObject = JSONObject(post("/api/state", json.toString()))
    suspend fun sendScenes(json: JSONObject): JSONArray = JSONArray(post("/api/scenes", json.toString()))
    suspend fun sendConfig(json: JSONObject): JSONObject = JSONObject(post("/api/config", json.toString()))
    suspend fun factoryReset() { post("/api/reset", "{}") }

    /** Envia o firmware novo (multipart) e avisa o progresso de 0 a 1. */
    suspend fun uploadFirmware(data: ByteArray, onProgress: (Float) -> Unit): Boolean =
        withContext(Dispatchers.IO) {
            val boundary = "----mbg" + System.currentTimeMillis()
            val head = ("--$boundary\r\n" +
                "Content-Disposition: form-data; name=\"firmware\"; filename=\"firmware.bin\"\r\n" +
                "Content-Type: application/octet-stream\r\n\r\n").toByteArray()
            val tail = "\r\n--$boundary--\r\n".toByteArray()
            val c = open("/api/update", readTimeout = 60000)
            try {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                c.setFixedLengthStreamingMode(head.size + data.size + tail.size)
                c.outputStream.use { out ->
                    out.write(head)
                    var off = 0
                    val chunk = 4096
                    while (off < data.size) {
                        val n = minOf(chunk, data.size - off)
                        out.write(data, off, n)
                        off += n
                        onProgress(off.toFloat() / data.size)
                    }
                    out.write(tail)
                }
                c.responseCode in 200..299
            } finally {
                c.disconnect()
            }
        }
}

/** Procura o controlador: tenta 4.3.2.1 e depois todos os IPs da rede Wi-Fi atual. */
object Discovery {

    private fun probe(ip: String, network: Network?): Boolean = try {
        val url = URL("http://$ip/api/info")
        val c = (network?.openConnection(url) ?: url.openConnection()) as HttpURLConnection
        c.connectTimeout = 500
        c.readTimeout = 1200
        try {
            if (c.responseCode != 200) {
                false
            } else {
                val body = c.inputStream.bufferedReader().use { it.readText() }
                body.contains("MBG Som LED")
            }
        } finally {
            c.disconnect()
        }
    } catch (e: Exception) {
        false
    }

    suspend fun find(local: Inet4Address?, network: Network?): String? = coroutineScope {
        val candidates = mutableListOf("4.3.2.1")
        if (local != null) {
            val b = local.address
            val prefix = "${b[0].toInt() and 255}.${b[1].toInt() and 255}.${b[2].toInt() and 255}"
            val own = b[3].toInt() and 255
            for (i in 1..254) if (i != own) candidates.add("$prefix.$i")
        }
        val result = CompletableDeferred<String?>()
        val sem = Semaphore(48)
        val jobs = candidates.distinct().map { ip ->
            launch(Dispatchers.IO) {
                sem.withPermit {
                    if (!result.isCompleted && probe(ip, network)) result.complete(ip)
                }
            }
        }
        val waiter = launch {
            jobs.joinAll()
            result.complete(null)
        }
        val found = result.await()
        jobs.forEach { it.cancel() }
        waiter.cancel()
        found
    }
}
