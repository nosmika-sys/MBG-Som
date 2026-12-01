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

    private fun open(path: String): HttpURLConnection {
        val url = URL("http://$host$path")
        val net = networkProvider()
        val conn = (net?.openConnection(url) ?: url.openConnection()) as HttpURLConnection
        conn.connectTimeout = 3000
        conn.readTimeout = 6000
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

    /** Estado + info + efeitos + paletas, numa chamada só. */
    suspend fun all(): JSONObject = JSONObject(get("/json"))

    suspend fun state(): JSONObject = JSONObject(get("/json/state"))

    suspend fun fxdata(): JSONArray = JSONArray(get("/json/fxdata"))

    suspend fun presets(): JSONObject = JSONObject(get("/presets.json"))

    suspend fun cfg(): JSONObject = JSONObject(get("/json/cfg"))

    suspend fun sendState(json: JSONObject) {
        post("/json/state", json.toString())
    }

    suspend fun sendCfg(json: JSONObject) {
        post("/json/cfg", json.toString())
    }
}

/** Procura o WLED: tenta 4.3.2.1 e depois todos os IPs da rede Wi-Fi atual. */
object Discovery {

    private fun probe(ip: String, network: Network?): Boolean = try {
        val url = URL("http://$ip/json/info")
        val c = (network?.openConnection(url) ?: url.openConnection()) as HttpURLConnection
        c.connectTimeout = 500
        c.readTimeout = 1200
        try {
            if (c.responseCode != 200) {
                false
            } else {
                val body = c.inputStream.bufferedReader().use { it.readText() }
                body.contains("\"leds\"") && body.contains("WLED", ignoreCase = true)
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
