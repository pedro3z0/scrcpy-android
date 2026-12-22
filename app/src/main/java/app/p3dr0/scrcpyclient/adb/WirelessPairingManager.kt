package app.p3dr0.scrcpyclient.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import app.p3dr0.scrcpyclient.util.DebugLog
import androidx.annotation.RequiresApi
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * State of wireless debugging pairing.
 */
sealed class WirelessPairingState {
    data object Idle : WirelessPairingState()
    data object Discovering : WirelessPairingState()
    data class DeviceFound(val name: String, val host: String, val port: Int) : WirelessPairingState()
    data object Pairing : WirelessPairingState()
    data class PairingSuccess(val host: String, val connectPort: Int) : WirelessPairingState()
    data class Error(val message: String) : WirelessPairingState()
}

/**
 * Discovered ADB device via mDNS.
 */
data class DiscoveredDevice(
    val name: String,
    val host: String,
    val port: Int,
    val isPairing: Boolean // true if _adb-tls-pairing, false if _adb-tls-connect
)

/**
 * Event emitted during device discovery.
 */
sealed class DiscoveryEvent {
    data class Added(val device: DiscoveredDevice) : DiscoveryEvent()
    data class Removed(val name: String, val isPairing: Boolean) : DiscoveryEvent()
}

/**
 * Wireless debugging pairing manager for Android 11+.
 * 
 * Uses mDNS discovery for finding ADB services and delegates pairing
 * to the libadb-android library's SPAKE2 implementation via [AdbConnectionManager].
 */
@Singleton
@RequiresApi(Build.VERSION_CODES.R)
class WirelessPairingManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val adbConnectionManager: AdbConnectionManager
) {
    companion object {
        private const val TAG = "WirelessPairing"
        private const val PAIRING_SERVICE_TYPE = "_adb-tls-pairing._tcp"
        private const val CONNECT_SERVICE_TYPE = "_adb-tls-connect._tcp"
        private const val LEGACY_SERVICE_TYPE = "_adb._tcp"
    }
    
    private val nsdManager: NsdManager by lazy {
        context.getSystemService(Context.NSD_SERVICE) as NsdManager
    }
    
    private val _state = MutableStateFlow<WirelessPairingState>(WirelessPairingState.Idle)
    val state: StateFlow<WirelessPairingState> = _state.asStateFlow()
    
    /** Tracks the most recently discovered connect port (from _adb-tls-connect). */
    private val _lastConnectPort = MutableStateFlow<Int?>(null)
    val lastConnectPort: StateFlow<Int?> = _lastConnectPort.asStateFlow()
    
    /** Map of host IP address to its resolved connect port. */
    private val hostConnectPorts = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /** Map of mDNS service name to host, to clean up ports when a service disappears. */
    private val serviceHosts = java.util.concurrent.ConcurrentHashMap<String, String>()
    
    /**
     * Returns all IP addresses assigned to this device's network interfaces.
     * Used to filter out self-discovery from mDNS results.
     */
    private fun getLocalAddresses(): Set<String> {
        return try {
            java.net.NetworkInterface.getNetworkInterfaces()
                ?.asSequence()
                ?.flatMap { iface -> iface.inetAddresses.asSequence() }
                ?.filter { !it.isLoopbackAddress }
                ?.mapNotNull { it.hostAddress?.split("%")?.firstOrNull() }
                ?.toSet()
                ?: emptySet()
        } catch (e: Exception) {
            DebugLog.w(TAG, "Failed to enumerate local network interfaces", e)
            emptySet()
        }
    }

    /**
     * Discovers ADB devices on the network.
     * Returns a Flow of discovery events (Added/Removed).
     */
    fun discoverDevices(): Flow<DiscoveryEvent> = callbackFlow {
        _state.value = WirelessPairingState.Discovering
        DebugLog.i(TAG, "Starting mDNS device discovery...")
        
        val listeners = mutableListOf<NsdManager.DiscoveryListener>()
        val serviceTypeMap = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
        
        val resolveQueue = java.util.concurrent.ConcurrentLinkedQueue<NsdServiceInfo>()
        val isResolving = java.util.concurrent.atomic.AtomicBoolean(false)
        
        fun handleResolved(info: NsdServiceInfo) {
            val rawHost = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                info.hostAddresses.firstOrNull()?.hostAddress ?: run {
                    DebugLog.w(TAG, "Resolved service has no host addresses: ${info.serviceName}")
                    return
                }
            } else {
                @Suppress("DEPRECATION")
                info.host?.hostAddress ?: run {
                    DebugLog.w(TAG, "Resolved service has null host: ${info.serviceName}")
                    return
                }
            }
            
            // Clean host of IPv6 zone ID suffix
            val host = rawHost.split("%").first()
            
            var port = info.port
            val name = info.serviceName
            val isPairing = serviceTypeMap[name] ?: info.serviceType.contains("pairing")
            
            // Robust port parsing: Some devices report truncated ports
            if (port < 1000) {
                val nameParts = name.split("-")
                if (nameParts.size >= 3) {
                    val extractedPort = nameParts.last().toIntOrNull()
                    if (extractedPort != null && extractedPort in 30000..65535) {
                        DebugLog.i(TAG, "Port truncation detected ($port). Extracted $extractedPort from service name: $name")
                        port = extractedPort
                    }
                }
            }
            
            DebugLog.i(TAG, "Resolved: name='$name' host=$host port=$port isPairing=$isPairing")
            serviceHosts[name] = host

            // Skip the device's own ADB service so we don't mirror into ourselves
            val localAddresses = getLocalAddresses()
            if (localAddresses.contains(host)) {
                DebugLog.i(TAG, "Skipping self-discovered service at $host (matches local interface)")
                return
            }
            
            if (!isPairing) {
                _lastConnectPort.value = port
                hostConnectPorts[host] = port
                DebugLog.d(TAG, "Updated last connect port to $port for host $host")
            }
            
            trySend(DiscoveryEvent.Added(DiscoveredDevice(
                name = name,
                host = host,
                port = port,
                isPairing = isPairing
            )))
            
            _state.value = WirelessPairingState.DeviceFound(name, host, port)
        }
        
        fun drainResolveQueue() {
            if (!isResolving.compareAndSet(false, true)) return
            val next = resolveQueue.poll()
            if (next == null) {
                isResolving.set(false)
                return
            }
            
            val resolveListener = object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                    DebugLog.e(TAG, "Resolve FAILED for '${info.serviceName}': errorCode=$errorCode")
                    isResolving.set(false)
                    drainResolveQueue()
                }
                
                override fun onServiceResolved(info: NsdServiceInfo) {
                    handleResolved(info)
                    isResolving.set(false)
                    drainResolveQueue()
                }
            }
            
            try {
                @Suppress("DEPRECATION")
                nsdManager.resolveService(next, resolveListener)
            } catch (e: Exception) {
                DebugLog.e(TAG, "resolveService threw exception", e)
                isResolving.set(false)
                drainResolveQueue()
            }
        }

        fun createListener(isPairing: Boolean) = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                DebugLog.e(TAG, "Discovery start FAILED for $serviceType: errorCode=$errorCode")
                if (isPairing) {
                    _state.value = WirelessPairingState.Error("mDNS discovery failed (code $errorCode). Check WiFi and location permissions.")
                }
            }
            
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                DebugLog.w(TAG, "Discovery stop failed for $serviceType: errorCode=$errorCode")
            }
            
            override fun onDiscoveryStarted(serviceType: String) {
                DebugLog.i(TAG, "Discovery started for $serviceType")
            }
            
            override fun onDiscoveryStopped(serviceType: String) {
                DebugLog.d(TAG, "Discovery stopped for $serviceType")
            }
            
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                DebugLog.i(TAG, "mDNS service found: name='${serviceInfo.serviceName}' type='${serviceInfo.serviceType}' (isPairing=$isPairing)")
                serviceTypeMap[serviceInfo.serviceName] = isPairing
                
                // Queue resolve requests — NsdManager only allows ONE resolve at a time (pre-API 34).
                // Concurrent resolves cause RESOLVE_ERROR_ALREADY_ACTIVE (code 3) on real devices.
                resolveQueue.add(serviceInfo)
                drainResolveQueue()
            }
            
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                val name = serviceInfo.serviceName
                val lostIsPairing = serviceTypeMap.remove(name) ?: isPairing
                val host = serviceHosts.remove(name)
                // Forget stale connect ports, otherwise a later pairing could
                // report a port that no longer exists.
                if (!lostIsPairing && host != null) {
                    hostConnectPorts.remove(host)
                    _lastConnectPort.value = hostConnectPorts.values.firstOrNull()
                }
                DebugLog.d(TAG, "Service lost: $name (isPairing=$lostIsPairing, host=$host)")
                trySend(DiscoveryEvent.Removed(name, lostIsPairing))
            }
        }
        
        // Discovery for Pairing
        val pairingListener = createListener(true)
        listeners.add(pairingListener)
        try {
            nsdManager.discoverServices(PAIRING_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, pairingListener)
            DebugLog.i(TAG, "Registered discovery for $PAIRING_SERVICE_TYPE")
        } catch (e: Exception) {
            DebugLog.e(TAG, "Failed to start pairing discovery for $PAIRING_SERVICE_TYPE", e)
        }
        
        // Discovery for Connect (TLS)
        val connectListener = createListener(false)
        listeners.add(connectListener)
        try {
            nsdManager.discoverServices(CONNECT_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, connectListener)
            DebugLog.i(TAG, "Registered discovery for $CONNECT_SERVICE_TYPE")
        } catch (e: Exception) {
            DebugLog.e(TAG, "Failed to start connect discovery for $CONNECT_SERVICE_TYPE", e)
        }

        // Discovery for Legacy Connect (adb tcpip 5555)
        val legacyListener = createListener(false)
        listeners.add(legacyListener)
        try {
            nsdManager.discoverServices(LEGACY_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, legacyListener)
            DebugLog.d(TAG, "Registered discovery for $LEGACY_SERVICE_TYPE")
        } catch (e: Exception) {
            DebugLog.w(TAG, "Legacy discovery ($LEGACY_SERVICE_TYPE) failed to start", e)
        }
        
        awaitClose {
            DebugLog.d(TAG, "Stopping all ${listeners.size} discovery listeners")
            listeners.forEach { 
                try {
                    nsdManager.stopServiceDiscovery(it) 
                } catch (e: Exception) {
                    DebugLog.w(TAG, "Error stopping listener", e)
                }
            }
        }
    }
    
    /**
     * Stops device discovery.
     */
    fun stopDiscovery() {
        DebugLog.d(TAG, "Discovery stopped by user")
        _state.value = WirelessPairingState.Idle
    }
    
    /**
     * Pairs with a device using the 6-digit pairing code.
     *
     * Delegates to the libadb-android library's SPAKE2 implementation
     * via [AdbConnectionManager.pair] (inherited from [AbsAdbConnectionManager]).
     * 
     * @param host Device IP address
     * @param port Pairing port (from mDNS discovery or manual entry)
     * @param pairingCode 6-digit code shown on device
     * @return true if pairing succeeded
     */
    suspend fun pairWithCode(host: String, port: Int, pairingCode: String): Boolean = 
        withContext(Dispatchers.IO) {
            _state.value = WirelessPairingState.Pairing
            DebugLog.i(TAG, "Starting pairing with $host:$port (code length: ${pairingCode.length})")
            
            try {
                // Use the injected adbConnectionManager (proper DI, not raw singleton)
                val success = adbConnectionManager.pair(host, port, pairingCode)
                
                if (success) {
                    val connectPort = hostConnectPorts[host] ?: _lastConnectPort.value ?: 0
                    _state.value = WirelessPairingState.PairingSuccess(host, connectPort)
                    DebugLog.i(TAG, "Pairing SUCCEEDED with $host. Connect port: $connectPort")
                    return@withContext true
                } else {
                    val errorMsg = "Pairing rejected by device. Verify code is correct and pairing dialog is open on target device."
                    _state.value = WirelessPairingState.Error(errorMsg)
                    DebugLog.e(TAG, errorMsg)
                    return@withContext false
                }
            } catch (e: Exception) {
                val errorMsg = "Pairing error: ${e::class.simpleName} - ${e.message}"
                DebugLog.e(TAG, errorMsg, e)
                _state.value = WirelessPairingState.Error(errorMsg)
                false
            }
        }
    
    /**
     * Connects to a device after pairing using the ADB protocol.
     * 
     * @param host Device IP address
     * @param port ADB port (from mDNS _adb-tls-connect, or as provided)
     * @return true if connected
     */
    suspend fun connectToDevice(host: String, port: Int): Boolean = withContext(Dispatchers.IO) {
        DebugLog.i(TAG, "Connecting to paired device $host:$port")
        try {
            val connected = adbConnectionManager.connectToDevice(host, port)
            if (connected) {
                DebugLog.i(TAG, "Connected to $host:$port successfully")
            } else {
                DebugLog.e(TAG, "Connection to $host:$port failed after pairing")
            }
            connected
        } catch (e: Exception) {
            DebugLog.e(TAG, "Connection to $host:$port threw exception", e)
            false
        }
    }
}

