package com.mbgsom.caixa

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

/** Tudo o que a caixa informa. O app so mostra; quem manda e a caixa. */
data class Estado(
    val conexao: Conexao = Conexao.DESCONECTADO,
    // musica (DevKit)
    val btCelular: Boolean = false,
    val tocando: Boolean = false,
    val volume: Int = 0,
    val titulo: String = "",
    val artista: String = "",
    val lvlSub: Int = 0,
    val lvlPrin: Int = 0,
    // processador (DevKit)
    val eq: List<Int> = List(10) { 0 },
    val folga: Int = 9,
    val corte: Int = 100,
    val sub: Int = 0,
    val prin: Int = -15,
    val faseInvertida: Boolean = false,
    val passaAlta: Boolean = true,
    // mascote (S3)
    val nome: String = "MBG Som",
    val cor: Triple<Int, Int, Int> = Triple(0, 220, 255),
    val dormirMin: Int = 1,
    val reacao: Int = 70,
    val brilho: Int = 100,
    val expressao: String = "normal",
    val clima: Int = 0,
    val bpm: Int = 0,
    val genero: String = "",
    val artistaCelular: String = "",
    val acess: String = "auto",          // escolhido no app (auto = pelo genero)
    val acessAtual: String = "nenhum",   // o que esta na tela agora
)

enum class Conexao { DESCONECTADO, PROCURANDO, CONECTANDO, CONECTADO }

/**
 * Conexao BLE com a tela S3 da caixa.
 * Protocolo de texto, uma linha por mensagem (igual ao cabo entre S3 e DevKit).
 */
@SuppressLint("MissingPermission")
object Caixa {
    private val SERVICO = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e")
    private val RX = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e")    // app -> caixa
    private val TX = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e")    // caixa -> app
    private val CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    private val _estado = MutableStateFlow(Estado())
    val estado: StateFlow<Estado> = _estado.asStateFlow()

    private lateinit var ctx: Context
    private val main = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    private var rx: BluetoothGattCharacteristic? = null
    private val fila = ArrayDeque<ByteArray>()
    private var escrevendo = false
    private var querConectado = false
    private var procurando = false

    // genero descoberto pelo MusicaListener (reenviado ao reconectar)
    @Volatile var ultimoGenero: String = ""
        private set

    private var ultimoRx = 0L          // ultima linha recebida da caixa
    private var inicioEscrita = 0L     // pra destravar a fila se o celular nao confirmar a escrita
    private var iniciado = false
    private var inicioConexao = 0L

    fun iniciar(context: Context) {
        if (iniciado) return
        iniciado = true
        ctx = context.applicationContext
        // Bluetooth do celular desligado/ligado: o Android nem sempre avisa a conexao, entao reseto na mao
        val filtro = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
        val rec = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (i.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                    BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> derrubar(false)
                    BluetoothAdapter.STATE_ON -> if (querConectado) main.postDelayed({ conectar() }, 1500)
                }
            }
        }
        if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(rec, filtro, Context.RECEIVER_EXPORTED)
        else ctx.registerReceiver(rec, filtro)
        main.postDelayed(vigia, 2000)
    }

    // a cada 2 s: manda PING; se a caixa ficou 7 s calada, a conexao morreu -> reconecta
    private val vigia: Runnable = object : Runnable {
        override fun run() {
            val agora = System.currentTimeMillis()
            if (_estado.value.conexao == Conexao.CONECTADO) {
                if (agora - ultimoRx > 7000) derrubar(true)
                else enviar("PING")
            } else if (_estado.value.conexao == Conexao.CONECTANDO && agora - inicioConexao > 12000) {
                derrubar(true)                   // travou no meio da conexao
            }
            synchronized(fila) {
                if (escrevendo && agora - inicioEscrita > 1500) escrevendo = false   // escrita perdida
            }
            proxima()
            main.postDelayed(this, 2000)
        }
    }

    // fecha tudo e (se quiser) procura a caixa de novo
    private fun derrubar(reconectar: Boolean) {
        pararBusca()
        try { gatt?.disconnect() } catch (_: Exception) {}
        try { gatt?.close() } catch (_: Exception) {}
        gatt = null; rx = null
        synchronized(fila) { fila.clear(); escrevendo = false }
        _estado.update { it.copy(conexao = Conexao.DESCONECTADO) }
        if (reconectar && querConectado) main.postDelayed({ conectar() }, 1500)
    }

    private val adaptador get() =
        (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter

    // ---------------- conexao ----------------
    fun conectar() {
        querConectado = true
        if (_estado.value.conexao != Conexao.DESCONECTADO) return
        val scanner = adaptador?.bluetoothLeScanner ?: return
        _estado.update { it.copy(conexao = Conexao.PROCURANDO) }
        procurando = true
        val filtro = ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICO)).build()
        val config = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(listOf(filtro), config, scanCb)
        main.postDelayed({                       // desiste depois de 15 s e tenta de novo
            if (procurando) {
                pararBusca()
                _estado.update { it.copy(conexao = Conexao.DESCONECTADO) }
                if (querConectado) main.postDelayed({ conectar() }, 3000)
            }
        }, 15000)
    }

    fun desconectar() {
        querConectado = false
        pararBusca()
        gatt?.disconnect()
    }

    private fun pararBusca() {
        if (!procurando) return
        procurando = false
        try { adaptador?.bluetoothLeScanner?.stopScan(scanCb) } catch (_: Exception) {}
    }

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            if (!procurando) return
            pararBusca()
            abrir(result.device)
        }
    }

    private fun abrir(dev: BluetoothDevice) {
        _estado.update { it.copy(conexao = Conexao.CONECTANDO) }
        inicioConexao = System.currentTimeMillis()
        gatt = dev.connectGatt(ctx, false, gattCb, BluetoothDevice.TRANSPORT_LE)
    }

    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, novo: Int) {
            if (novo == BluetoothProfile.STATE_CONNECTED) {
                g.discoverServices()
            } else if (novo == BluetoothProfile.STATE_DISCONNECTED) {
                g.close()
                if (g != gatt) return            // conexao antiga que ja foi derrubada
                gatt = null; rx = null
                synchronized(fila) { fila.clear(); escrevendo = false }
                _estado.update { it.copy(conexao = Conexao.DESCONECTADO) }
                if (querConectado) main.postDelayed({ conectar() }, 2000)
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            g.requestMtu(247)                    // textos longos (nome da musica) num pacote so
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            val svc = g.getService(SERVICO) ?: run { g.disconnect(); return }
            rx = svc.getCharacteristic(RX)
            val tx = svc.getCharacteristic(TX)
            g.setCharacteristicNotification(tx, true)
            val d = tx.getDescriptor(CCCD)
            if (Build.VERSION.SDK_INT >= 33) {
                g.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            } else {
                @Suppress("DEPRECATION")
                d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                @Suppress("DEPRECATION")
                g.writeDescriptor(d)
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            ultimoRx = System.currentTimeMillis()
            _estado.update { it.copy(conexao = Conexao.CONECTADO) }
            enviar("GET")
            if (ultimoGenero.isNotEmpty()) enviar("GENERO $ultimoGenero")
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            synchronized(fila) { escrevendo = false }
            proxima()
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            receber(String(value, Charsets.UTF_8))
        }

        @Deprecated("Android 12 ou menos")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            receber(String(c.value ?: return, Charsets.UTF_8))
        }
    }

    // ---------------- envio ----------------
    fun enviar(linha: String) {
        if (rx == null) return
        synchronized(fila) { fila.addLast((linha + "\n").toByteArray(Charsets.UTF_8)) }
        proxima()
    }

    private fun proxima() {
        val g = gatt ?: return
        val c = rx ?: return
        val dados: ByteArray
        synchronized(fila) {
            if (escrevendo || fila.isEmpty()) return
            dados = fila.removeFirst()
            escrevendo = true
            inicioEscrita = System.currentTimeMillis()
        }
        val ok = if (Build.VERSION.SDK_INT >= 33) {
            g.writeCharacteristic(c, dados, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            c.value = dados
            c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            g.writeCharacteristic(c)
        }
        if (!ok) { synchronized(fila) { escrevendo = false }; main.postDelayed({ proxima() }, 30) }
    }

    // artista da musica que o celular esta tocando (pra corrigir o genero no app)
    @Volatile var artistaAtual: String = ""
        private set
    fun musicaAtual(artista: String) { artistaAtual = artista; _estado.update { it.copy(artistaCelular = artista) } }

    fun informarGenero(g: String) {
        ultimoGenero = g
        enviar("GENERO $g")
        _estado.update { it.copy(genero = g) }
    }

    // ---------------- recebimento ----------------
    private fun receber(bloco: String) {
        ultimoRx = System.currentTimeMillis()
        bloco.split('\n').map { it.trim('\r') }.filter { it.isNotEmpty() }.forEach { tratar(it) }
    }

    private fun tratar(l: String) {
        val p = l.split(' ')
        val cmd = p[0]
        fun i(n: Int) = p.getOrNull(n)?.toIntOrNull() ?: 0
        fun resto() = l.substringAfter(' ', "")
        _estado.update { e ->
            when (cmd) {
                "BT" -> e.copy(btCelular = i(1) == 1)
                "PLAY" -> e.copy(tocando = i(1) == 1)
                "VOL" -> e.copy(volume = i(1))
                "TITLE" -> e.copy(titulo = resto())
                "ARTIST" -> e.copy(artista = resto())
                "LVL" -> e.copy(lvlSub = i(1), lvlPrin = i(2))
                "EQ" -> if (i(1) in 0..9) e.copy(eq = e.eq.toMutableList().also { it[i(1)] = i(2) }) else e
                "FOLGA" -> e.copy(folga = i(1))
                "CORTE" -> e.copy(corte = i(1))
                "SUB" -> e.copy(sub = i(1))
                "PRIN" -> e.copy(prin = i(1))
                "FASE" -> e.copy(faseInvertida = i(1) == 1)
                "PA" -> e.copy(passaAlta = i(1) == 1)
                "NOME" -> e.copy(nome = resto())
                "COR" -> e.copy(cor = Triple(i(1), i(2), i(3)))
                "DORMIR" -> e.copy(dormirMin = i(1))
                "REACAO" -> e.copy(reacao = i(1))
                "BRILHO" -> e.copy(brilho = i(1))
                "EXPR" -> e.copy(expressao = resto())
                "CLIMA" -> e.copy(clima = i(1), bpm = i(2))
                "GENERO" -> e.copy(genero = resto())
                "ACESS" -> e.copy(acess = resto())
                "ACESSATUAL" -> e.copy(acessAtual = resto())
                else -> e
            }
        }
    }
}
