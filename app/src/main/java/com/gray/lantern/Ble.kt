package com.gray.lantern

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattCharacteristic.PROPERTY_INDICATE
import android.bluetooth.BluetoothGattCharacteristic.PROPERTY_NOTIFY
import android.bluetooth.BluetoothGattCharacteristic.PROPERTY_READ
import android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE
import android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
import android.bluetooth.BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
import android.bluetooth.BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalTime
import java.util.UUID
import kotlin.math.roundToInt

// Numbers for the Music screen's live panel, refreshed once a second while connected.
data class BleStats(
    val perSec: Int = 0, val written: Int = 0, val failed: Int = 0, val delayMs: Int = 0,
    val rssi: Int = 0, val reconnects: Int = 0, val lastHex: String = "",
)

// Pure write queue (no Android, so QueueTest runs on the JVM): one write in flight, latest value per key wins, one retry.
class WriteQueue {
    private val q = LinkedHashMap<String, ByteArray>()
    var inFlight: ByteArray? = null; private set
    var inFlightKey = ""; private set
    private var tries = 0

    fun add(key: String, v: ByteArray) { q[key] = v }

    // The next value to write, or null when one is in flight or nothing is queued.
    fun next(): ByteArray? {
        if (inFlight != null || q.isEmpty()) return null
        inFlightKey = q.keys.first()
        return q.remove(inFlightKey).also { inFlight = it; tries = 0 }
    }

    // Outcome of the write in flight: returns the value to write again (first failure only), else null and the slot is free.
    fun done(ok: Boolean, canRetry: Boolean = true): ByteArray? {
        val v = inFlight ?: return null
        if (!ok && tries == 0 && canRetry) { tries++; return v }
        inFlight = null
        return null
    }

    fun drop() { inFlight = null } // link lost: forget the write in flight, keep the queued values for the reconnect
}

// All GATT work runs on the main thread: callbacks are posted to [h], so the queue needs no locks.
@SuppressLint("MissingPermission") // MainActivity asks for BLUETOOTH_CONNECT before connect()
class Ble(private val ctx: Context, private val visible: () -> Boolean, private val mac: () -> String) {
    companion object {
        const val DEFAULT_MAC = "BE:69:D7:21:C3:03" // the first strip, used until another is paired
        val SVC: UUID = UUID.fromString("0000fff0-0000-1000-8000-00805f9b34fb")
        val CHR: UUID = UUID.fromString("0000fff3-0000-1000-8000-00805f9b34fb")
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        const val WRITE_AUTO = 0
        const val WRITE_WITH_RESPONSE = 1
        const val WRITE_NO_RESPONSE = 2
    }

    private val h = Handler(Looper.getMainLooper())
    private val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter

    var state by mutableStateOf("Not connected"); private set
    var connected by mutableStateOf(false); private set
    var gattTable by mutableStateOf(""); private set
    var writeMode by mutableIntStateOf(WRITE_AUTO)
    val log = mutableStateListOf<String>() // newest first
    var onConnected: () -> Unit = {}

    var stats by mutableStateOf(BleStats()); private set

    // counters for the send-rate test
    var sent = 0; var ok = 0; var failed = 0; var latencySum = 0L
    fun resetStats() { sent = 0; ok = 0; failed = 0; latencySum = 0 }

    private var gatt: BluetoothGatt? = null
    private var ch: BluetoothGattCharacteristic? = null
    private var wanted = false // user wants to stay connected; reconnects are left to the OS (autoConnect) until disconnect()
    private var wantFast = false // music or screen sync: ask for the short connection interval
    // lifetime counters for [stats] (the send-rate test resets the ones above)
    private var started = 0; private var startedMark = 0; private var okTotal = 0; private var failTotal = 0
    private var delayEma = 0f; private var rssiDbm = 0; private var reconnects = 0; private var lastHex = ""; private var ticks = 0
    // runs only while connected and the app is on screen; MainActivity.onStart calls retick()
    private val tick = object : Runnable {
        override fun run() {
            if (!connected || !visible()) return
            stats = BleStats(started - startedMark, okTotal, failTotal, delayEma.roundToInt(), rssiDbm, reconnects, lastHex)
            startedMark = started
            if (++ticks % 2 == 0) gatt?.readRemoteRssi() // every 2 s
            h.postDelayed(this, 1000)
        }
    }

    private val wq = WriteQueue()
    private var t0 = 0L
    private val timeout = Runnable { finish(false, "timeout") }

    fun note(s: String) {
        log.add(0, "${LocalTime.now().withNano(0)} $s")
        if (log.size > 300) log.removeAt(log.lastIndex)
    }

    init {
        // Bluetooth off: drop the link but keep [wanted]; back on: reconnect without a tap.
        ctx.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (i.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                    BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> if (gatt != null) {
                        gatt?.close(); gatt = null; reset()
                        state = if (wanted) "Bluetooth is off. Will reconnect when it is back on." else "Bluetooth is off"
                    }
                    BluetoothAdapter.STATE_ON -> if (wanted && gatt == null) adapter?.let { open(it.getRemoteDevice(mac()), auto = true) }
                }
            }
        }, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), Context.RECEIVER_NOT_EXPORTED)
    }

    fun connect() {
        val a = adapter
        if (a == null || !a.isEnabled) { state = "Bluetooth is off. Turn it on, then tap Connect."; return }
        wanted = true
        open(a.getRemoteDevice(mac()))
    }

    fun retick() { h.removeCallbacks(tick); if (connected && visible()) h.post(tick) }

    // Short connection interval for music/screen sync (lower latency), balanced otherwise (less radio time).
    fun fast(on: Boolean) {
        wantFast = on
        if (connected) gatt?.requestConnectionPriority(if (on) BluetoothGatt.CONNECTION_PRIORITY_HIGH else BluetoothGatt.CONNECTION_PRIORITY_BALANCED)
    }

    fun disconnect() {
        wanted = false
        h.removeCallbacksAndMessages(null)
        gatt?.disconnect(); gatt?.close(); gatt = null
        reset(); state = "Disconnected"
    }

    fun send(key: String, bytes: ByteArray) { wq.add(key, bytes); pump() }

    // auto = true: the OS reconnects whenever the strip is in range, with no retry limit and little radio use.
    private fun open(d: BluetoothDevice, auto: Boolean = false) {
        state = if (auto) "Lost connection, reconnecting when in range…" else "Connecting…"
        gatt?.close()
        gatt = d.connectGatt(ctx, auto, cb, BluetoothDevice.TRANSPORT_LE)
    }

    private fun reset() {
        h.removeCallbacks(timeout)
        ch = null; connected = false; wq.drop(); descBusy = false; descQ.clear()
    }

    private fun pump() {
        if (descBusy || ch == null) return
        val v = wq.next() ?: return
        sent++; started++; lastHex = Cmd.hex(v)
        write(v)
    }

    private fun write(v: ByteArray) {
        val g = gatt ?: return
        val c = ch ?: return
        val type = when (writeMode) {
            WRITE_WITH_RESPONSE -> WRITE_TYPE_DEFAULT
            WRITE_NO_RESPONSE -> WRITE_TYPE_NO_RESPONSE
            else -> if (c.properties and PROPERTY_WRITE_NO_RESPONSE != 0) WRITE_TYPE_NO_RESPONSE else WRITE_TYPE_DEFAULT
        }
        t0 = SystemClock.elapsedRealtime()
        val rc = g.writeCharacteristic(c, v, type)
        if (rc != BluetoothStatusCodes.SUCCESS) h.postDelayed({ finish(false, "busy $rc") }, 50)
        else h.postDelayed(timeout, 1000)
    }

    private fun finish(success: Boolean, why: String) {
        h.removeCallbacks(timeout)
        val v = wq.inFlight ?: return
        val key = wq.inFlightKey
        wq.done(success, ch != null)?.let { write(it); return }
        if (success) {
            val d = SystemClock.elapsedRealtime() - t0
            ok++; okTotal++; latencySum += d
            delayEma = if (delayEma == 0f) d.toFloat() else delayEma * 0.9f + d * 0.1f
            // colour and rate-test writes (and brightness and speed during sync) come at up to 20/s; the stats panel shows the last one
            if (key != "c" && key != "rate" && !(wantFast && (key == "b" || key == "sp"))) note("→ ${Cmd.hex(v)}")
        } else { failed++; failTotal++; note("✗ ${Cmd.hex(v)} ($why)") }
        pump()
    }

    // notifications (Tests tab): subscribe to every notify/indicate characteristic, one descriptor write at a time
    private val descQ = ArrayDeque<BluetoothGattCharacteristic>()
    private var descBusy = false

    fun listen() {
        val g = gatt ?: return
        descQ.clear()
        g.services.flatMap { it.characteristics }
            .filter { it.properties and (PROPERTY_NOTIFY or PROPERTY_INDICATE) != 0 }
            .forEach { descQ.add(it) }
        note("Listening on ${descQ.size} characteristic(s)")
        nextDesc()
    }

    private fun nextDesc() {
        val g = gatt ?: return
        if (wq.inFlight != null) { h.postDelayed(::nextDesc, 100); return }
        val c = descQ.removeFirstOrNull() ?: run { descBusy = false; pump(); return }
        g.setCharacteristicNotification(c, true)
        val d = c.getDescriptor(CCCD) ?: return nextDesc()
        val v = if (c.properties and PROPERTY_NOTIFY != 0) BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                else BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
        descBusy = true
        if (g.writeDescriptor(d, v) != BluetoothStatusCodes.SUCCESS) { note("✗ listen ${short(c.uuid)}"); nextDesc() }
    }

    private fun short(u: UUID) = u.toString().let { if (it.endsWith("-0000-1000-8000-00805f9b34fb")) it.substring(4, 8) else it }

    private fun props(p: Int) = listOf(
        PROPERTY_READ to "read", PROPERTY_WRITE to "write", PROPERTY_WRITE_NO_RESPONSE to "write-no-resp",
        PROPERTY_NOTIFY to "notify", PROPERTY_INDICATE to "indicate",
    ).filter { p and it.first != 0 }.joinToString(", ") { it.second }

    private val cb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            h.post {
                if (g != gatt) return@post
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    state = "Finding controls…"
                    g.discoverServices()
                    return@post
                }
                reset()
                if (wanted && adapter?.isEnabled == true) { reconnects++; open(g.device, auto = true) }
                else if (!wanted) state = "Disconnected (code $status). Tap Connect."
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            h.post {
                if (g != gatt) return@post
                gattTable = g.services.joinToString("\n") { s ->
                    "Service ${short(s.uuid)}\n" + s.characteristics.joinToString("\n") { "  ${short(it.uuid)}  [${props(it.properties)}]" }
                }
                val c = g.getService(SVC)?.getCharacteristic(CHR)
                if (c == null) { state = "Connected, but no FFF3 found"; note("No FFF0/FFF3 on this device"); return@post }
                ch = c; connected = true
                state = "Connected"
                note("Connected. FFF3: ${props(c.properties)}")
                if (wantFast) fast(true)
                onConnected()
                pump()
                retick()
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            h.post { if (g == gatt) finish(status == BluetoothGatt.GATT_SUCCESS, "status $status") }
        }

        override fun onReadRemoteRssi(g: BluetoothGatt, rssi: Int, status: Int) {
            h.post { if (g == gatt && status == BluetoothGatt.GATT_SUCCESS) rssiDbm = rssi }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            h.post {
                if (g != gatt) return@post
                note("listen ${short(d.characteristic.uuid)}: ${if (status == 0) "ok" else "status $status"}")
                descBusy = false
                nextDesc()
            }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            h.post { note("← ${short(c.uuid)}: ${Cmd.hex(value)}") }
        }
    }
}
