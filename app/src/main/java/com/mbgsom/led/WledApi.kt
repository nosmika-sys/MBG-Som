package com.mbgsom.led

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.Dispatchers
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
