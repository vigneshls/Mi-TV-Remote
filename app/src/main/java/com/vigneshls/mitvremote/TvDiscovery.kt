package com.vigneshls.mitvremote

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.ArrayDeque

data class DiscoveredTv(val name: String, val host: String)

/**
 * Finds Android TVs on the Wi-Fi network. The TV's remote service advertises itself over mDNS
 * as `_androidtvremote2._tcp`.
 */
class TvDiscovery(context: Context, private val onChange: (List<DiscoveredTv>) -> Unit) {
    private val appContext = context.applicationContext
    private val nsd = appContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val main = Handler(Looper.getMainLooper())
    private val found = LinkedHashMap<String, DiscoveredTv>()
    private val pending = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private var listener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    fun start() {
        if (listener != null) return
        val wifi = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        multicastLock = wifi.createMulticastLock("mitv-remote-discovery").apply { setReferenceCounted(false); acquire() }
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { main.post { listener = null } }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) = main.post { enqueue(info) }.let { }
            override fun onServiceLost(info: NsdServiceInfo) = main.post {
                found.remove(info.serviceName)
                onChange(found.values.toList())
            }.let { }
        }
        listener = l
        runCatching { nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, l) }
            .onFailure { listener = null }
    }

    fun stop() {
        listener?.let { runCatching { nsd.stopServiceDiscovery(it) } }
        listener = null
        pending.clear()
        runCatching { multicastLock?.release() }
        multicastLock = null
    }

    private fun enqueue(info: NsdServiceInfo) {
        pending.add(info)
        resolveNext()
    }

    // NsdManager can only resolve one service at a time on older Android versions.
    @Suppress("DEPRECATION")
    private fun resolveNext() {
        if (resolving) return
        val next = pending.poll() ?: return
        resolving = true
        nsd.resolveService(next, object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = main.post {
                resolving = false
                resolveNext()
            }.let { }

            override fun onServiceResolved(serviceInfo: NsdServiceInfo) = main.post {
                resolving = false
                val host = hostOf(serviceInfo)
                if (host != null) {
                    found[serviceInfo.serviceName] = DiscoveredTv(serviceInfo.serviceName, host)
                    onChange(found.values.toList())
                }
                resolveNext()
            }.let { }
        })
    }

    @Suppress("DEPRECATION")
    private fun hostOf(info: NsdServiceInfo): String? =
        if (Build.VERSION.SDK_INT >= 34) {
            info.hostAddresses.firstOrNull { it is java.net.Inet4Address }?.hostAddress
                ?: info.hostAddresses.firstOrNull()?.hostAddress
        } else {
            info.host?.hostAddress
        }

    companion object {
        const val SERVICE_TYPE = "_androidtvremote2._tcp."
    }
}
