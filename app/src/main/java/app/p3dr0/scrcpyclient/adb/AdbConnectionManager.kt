package app.p3dr0.scrcpyclient.adb
 
import android.content.Context
import app.p3dr0.scrcpyclient.util.DebugLog
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import org.conscrypt.Conscrypt
import java.security.Security
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.Certificate
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import javax.inject.Inject
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.muntashirakon.adb.AdbConnection
import io.github.muntashirakon.adb.AdbStream
import kotlinx.coroutines.*
import java.io.File
import android.util.Base64
import java.security.cert.X509Certificate
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.math.BigInteger
import java.util.Date

/**
 * Manages ADB connections using the libadb-android library.
 *
 * Handles RSA key generation/storage via internal storage (software-backed),
 * device connections, command execution, and file transfer over ADB protocol.
 */
class AdbConnectionManager @Inject constructor(
    @param:ApplicationContext private val context: Context
) : AbsAdbConnectionManager() {

    companion object {
        private const val TAG = "AdbConnectionManager"
        private const val KEY_FILENAME = "adb_private.key"
        private const val CERT_FILENAME = "adb_cert.crt"
    }

    private val forwardJobs = java.util.concurrent.ConcurrentHashMap<Int, kotlinx.coroutines.Job>()

    /** Quotes a path for the device shell (single quotes, escaped embedded ones). */
    private fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    private val keyFile = File(context.filesDir, KEY_FILENAME)
    private val certFile = File(context.filesDir, CERT_FILENAME)

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        val msg = throwable.message ?: ""
        if (msg.contains("Socket closed") || msg.contains("Stream closed") || throwable is CancellationException) {
            DebugLog.d(TAG, "Background I/O loop ended safely: $msg")
        } else {
            DebugLog.e(TAG, "Unhandled background exception in ADB manager", throwable)
        }
    }

    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
    
    init {
        // Initialize Conscrypt and BouncyCastle
        try {
            Security.insertProviderAt(Conscrypt.newProvider(), 1)
            Security.addProvider(BouncyCastleProvider())
            DebugLog.i(TAG, "Security providers (Conscrypt, BC) initialized")
        } catch (e: Exception) {
            DebugLog.e(TAG, "Failed to initialize security providers", e)
        }
        
        if (keyFile.exists() && certFile.exists()) {
            try {
                val privateKey = getPrivateKey() as RSAPrivateKey
                val publicKey = (getCertificate() as X509Certificate).publicKey as RSAPublicKey
                if (privateKey.modulus != publicKey.modulus) {
                    throw IllegalStateException("Modulus mismatch between private key and certificate")
                }
                DebugLog.i(TAG, "Existing RSA keypair is valid")
            } catch (e: Exception) {
                DebugLog.w(TAG, "Existing keypair is invalid or mismatched. Wiping to regenerate...", e)
                keyFile.delete()
                certFile.delete()
            }
        }
        
        ensureKeyExists()
        DebugLog.i(TAG, "AdbConnectionManager initialized, key exists: ${keyFile.exists()}")
    }

    private fun ensureKeyExists() {
        if (!keyFile.exists() || !certFile.exists()) {
            DebugLog.i(TAG, "Generating new software-backed ADB RSA keypair")
            generateKey()
        }
    }

    private fun generateKey() {
        try {
            val kpg = KeyPairGenerator.getInstance("RSA")
            kpg.initialize(2048)
            val keyPair = kpg.generateKeyPair()
            
            // Save Private Key (PKCS#8)
            keyFile.writeBytes(keyPair.private.encoded)
            
            // Generate a self-signed certificate using BouncyCastle
            val start = Date()
            val end = Date(System.currentTimeMillis() + 30L * 365 * 24 * 60 * 60 * 1000) // 30 years
            
            val subject = X500Name("CN=scrcpy-android")
            val serial = BigInteger.valueOf(System.currentTimeMillis())
            
            val certBuilder = JcaX509v3CertificateBuilder(
                subject,
                serial,
                start,
                end,
                subject,
                keyPair.public
            )
            
            val signer = JcaContentSignerBuilder("SHA256WithRSA").build(keyPair.private)
            val certHolder = certBuilder.build(signer)
            val cert = JcaX509CertificateConverter().getCertificate(certHolder)
            
            certFile.writeBytes(cert.encoded)
            
            DebugLog.i(TAG, "RSA keypair and certificate generated successfully using BouncyCastle")
        } catch (e: Exception) {
            DebugLog.e(TAG, "Failed to generate RSA keypair and certificate", e)
        }
    }

    override fun getPrivateKey(): PrivateKey {
        val keyBytes = keyFile.readBytes()
        val spec = java.security.spec.PKCS8EncodedKeySpec(keyBytes)
        val kf = java.security.KeyFactory.getInstance("RSA")
        return kf.generatePrivate(spec)
    }

    override fun getCertificate(): Certificate {
        val certBytes = certFile.readBytes()
        val cf = java.security.cert.CertificateFactory.getInstance("X.509")
        return cf.generateCertificate(certBytes.inputStream())
    }

    override fun getDeviceName(): String {
        val androidId = android.provider.Settings.Secure.getString(
            context.contentResolver,
            android.provider.Settings.Secure.ANDROID_ID
        )?.take(6)?.uppercase() ?: "UNKNOWN"
        val model = android.os.Build.MODEL.replace(Regex("[^a-zA-Z0-9-]"), "-")
        return "scrcpy-$model-$androidId"
    }

    private var connection: AdbConnection? = null

    /**
     * Connects to a remote device's ADB daemon over TCP.
     *
     * @param host Target IP address
     * @param port Target ADB port (typically 5555 or wireless debugging port)
     * @return true if connection established and authenticated
     */
    suspend fun connectToDevice(host: String, port: Int): Boolean = withContext(Dispatchers.IO) {
        DebugLog.i(TAG, "Connecting to $host:$port...")
        try {
            closeAwait()
            connection = AdbConnection.create(host, port, getPrivateKey(), getCertificate() as X509Certificate)
            connection?.connect()
            DebugLog.i(TAG, "Connected successfully to $host:$port")
            true
        } catch (e: Exception) {
            // Do not leave a half-open connection behind: isConnected() could
            // otherwise report true and later commands would use a dead socket.
            try { connection?.close() } catch (_: Exception) {}
            connection = null

            val message = e.message ?: ""
            val detailedError = when {
                message.contains("refused") -> "Connection refused. Ensure Wireless Debugging is enabled on the device."
                message.contains("timed out") -> "Connection timed out. Check if the device is on the same network."
                message.contains("handshake") -> "Security handshake failed. Ensure the device is paired with this app."
                else -> "Connection failed: ${e.javaClass.simpleName} ${e.message}"
            }
            DebugLog.e(TAG, detailedError, e)
            throw Exception(detailedError)
        }
    }

    /**
     * Whether an active ADB connection exists and is alive.
     */
    override fun isConnected(): Boolean {
        val conn = connection ?: return false
        return try {
            val socketField = conn.javaClass.getDeclaredField("socket")
            socketField.isAccessible = true
            val socket = socketField.get(conn) as? java.net.Socket
            socket != null && socket.isConnected && !socket.isClosed
        } catch (_: Throwable) {
            // Safe fallback if reflection is restricted or field name changes
            true
        }
    }

    // Inherits pair(host, port, code) from AbsAdbConnectionManager
    
    /**
     * Executes a shell command and returns stdout.
     *
     * @param command Shell command to execute
     * @return Command output string, or null on failure
     */
    suspend fun executeCommand(command: String): String? = withContext(Dispatchers.IO) {
        val conn = connection
        if (conn == null) {
            DebugLog.w(TAG, "executeCommand called with no active connection, cmd: $command")
            return@withContext null
        }
        try {
            DebugLog.d(TAG, "Executing: $command")
            val useDirect = command.length < 100
            val stream = if (useDirect) conn.open("shell:$command") else conn.open("shell:")
            
            if (!useDirect) {
                val cmdBytes = "$command\nexit\n".toByteArray(Charsets.UTF_8)
                stream.write(cmdBytes, 0, cmdBytes.size)
            }
            
            val buffer = ByteArray(4096)
            val sb = StringBuilder()
            while (true) {
                val read = stream.read(buffer, 0, buffer.size)
                if (read == -1) break 
                sb.append(String(buffer, 0, read))
            }
            stream.close()
            val output = sb.toString()
            DebugLog.d(TAG, "Command output (${output.length} chars): ${output.take(200)}")
            output
        } catch (e: java.io.IOException) {
            if (e.message?.contains("Stream closed") == true) {
                DebugLog.d(TAG, "Command stream closed (expected for fast commands): $command")
            } else {
                DebugLog.e(TAG, "Command execution failed: $command", e)
            }
            null
        } catch (e: Exception) {
            DebugLog.e(TAG, "Command execution failed: $command", e)
            null
        }
    }

    /**
     * Executes a shell command and returns the raw binary output.
     * Useful for capturing screenshots (screencap) or small binary files.
     */
    suspend fun executeCommandBinary(command: String): ByteArray? = withContext(Dispatchers.IO) {
        val conn = connection ?: return@withContext null
        try {
            DebugLog.d(TAG, "Executing binary: $command")
            val useDirect = command.length < 100
            val stream = if (useDirect) conn.open("shell:$command") else conn.open("shell:")
            
            if (!useDirect) {
                val cmdBytes = "$command\nexit\n".toByteArray(Charsets.UTF_8)
                stream.write(cmdBytes, 0, cmdBytes.size)
            }
            
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(65536)
            var read: Int
            while (stream.read(buffer, 0, buffer.size).also { read = it } != -1) {
                if (read > 0) output.write(buffer, 0, read)
            }
            stream.close()
            output.toByteArray()
        } catch (e: Exception) {
            DebugLog.e(TAG, "Binary command failed: $command", e)
            null
        }
    }
    
    /**
     * Executes a shell command in a persistent background coroutine.
     * Logs output in real-time and returns the Job managing the process.
     *
     * @param command Shell command to execute
     * @return Job if started, null if no connection
     */
    fun executeCommandPersistent(command: String): Job? {
        val conn = connection ?: return null
        return managerScope.launch {
            val streamRef = java.util.concurrent.atomic.AtomicReference<AdbStream?>()
            // A child coroutine that only waits for cancellation: when the
            // parent job is cancelled, its finally block closes the stream,
            // which unblocks a pending read() so cancelAndJoin() cannot hang.
            val canceller = launch {
                try {
                    awaitCancellation()
                } finally {
                    try { streamRef.get()?.close() } catch (_: Exception) {}
                }
            }
            try {
                val stream = conn.open("shell:")
                streamRef.set(stream)
                val cmdBytes = "$command\n".toByteArray(Charsets.UTF_8)
                stream.write(cmdBytes, 0, cmdBytes.size)
                val buffer = ByteArray(4096)
                while (isActive) {
                    try {
                        val read = stream.read(buffer, 0, buffer.size)
                        if (read == -1) {
                            break
                        }
                        if (read > 0) {
                            val output = String(buffer, 0, read).trim()
                            if (output.isNotEmpty()) {
                                DebugLog.i(TAG, "[server] $output")
                            }
                        }
                    } catch (e: Exception) {
                        if (isActive) DebugLog.w(TAG, "Persistent cmd stream error", e)
                        break
                    }
                }
            } catch (e: Exception) {
                DebugLog.e(TAG, "Failed to start persistent cmd: $command", e)
            } finally {
                canceller.cancel()
                try { streamRef.get()?.close() } catch (_: Exception) {}
            }
        }
    }

    /**
     * Executes a shell command without waiting for full output.
     * Suitable for fire-and-forget commands.
     */
    suspend fun executeCommandNoOutput(command: String): Boolean = withContext(Dispatchers.IO) {
        val conn = connection
        if (conn == null) {
            DebugLog.w(TAG, "executeCommandNoOutput called with no active connection, cmd: $command")
            return@withContext false
        }
        try {
            DebugLog.d(TAG, "Executing (no-output): $command")
            val stream = conn.open("shell:")
            val cmdBytes = "$command\nexit\n".toByteArray(Charsets.UTF_8)
            stream.write(cmdBytes, 0, cmdBytes.size)
            // Read just a bit to ensure it started, then detach
            val buffer = ByteArray(1024)
            val startTime = System.currentTimeMillis()
            while (System.currentTimeMillis() - startTime < 200) {
                if (stream.available() > 0) {
                    stream.read(buffer, 0, buffer.size)
                } else {
                    kotlinx.coroutines.delay(50)
                }
            }
            stream.close()
            true
        } catch (e: Exception) {
            DebugLog.e(TAG, "Command dispatch failed: $command", e)
            false
        }
    }

    /**
     * Pushes a local file to the remote device using base64 encoding over shell.
     *
     * Uses chunked base64 transfer to avoid binary corruption over shell transport.
     * Each chunk is pipe-safe (no single-quote issues).
     *
     * @param localPath Absolute path to the local file
     * @param remotePath Absolute path on the remote device
     * @return true if the file was transferred and decoded successfully
     */
    suspend fun pushFile(localPath: String, remotePath: String): Boolean = withContext(Dispatchers.IO) {
        val conn = connection
        if (conn == null) {
            DebugLog.w(TAG, "pushFile called with no active connection")
            return@withContext false
        }
        try {
            val localFile = File(localPath)
            if (!localFile.exists()) {
                DebugLog.e(TAG, "Local file not found: $localPath")
                return@withContext false
            }
            
            val fileSize = localFile.length()
            DebugLog.i(TAG, "Pushing file: $localPath ($fileSize bytes) -> $remotePath")
            
            // Use exec:cat for raw binary transfer. 
            // This is significantly faster than base64 and avoids shell escaping/translation issues.
            val stream = try {
                conn.open("exec:cat > ${shellQuote(remotePath)}")
            } catch (e: Exception) {
                // Fallback to the reliable (but slower) base64 method if exec is not available
                DebugLog.w(TAG, "exec:cat not supported, falling back to shell:base64")
                return@withContext pushFileBase64(localPath, remotePath)
            }
            
            val inputStream = localFile.inputStream()
            try {
                // 64KB buffer for high-throughput binary transfer
                val buffer = ByteArray(65536)
                var bytesRead: Int
                while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                    if (bytesRead > 0) {
                        stream.write(buffer, 0, bytesRead)
                    }
                }
                stream.close()
                DebugLog.i(TAG, "Binary file push complete: $remotePath")
                true
            } catch (e: Exception) {
                stream.close()
                throw e
            } finally {
                inputStream.close()
            }
        } catch (e: Exception) {
            DebugLog.e(TAG, "Push file failed: $localPath -> $remotePath", e)
            false
        }
    }

    /**
     * Fallback file push using base64 encoding over shell.
     */
    private suspend fun pushFileBase64(localPath: String, remotePath: String): Boolean = withContext(Dispatchers.IO) {
        val conn = connection ?: return@withContext false
        try {
            val localFile = File(localPath)
            val inputStream = localFile.inputStream()
            val stream = conn.open("shell:")
            val cmdBytes = "base64 -d > ${shellQuote(remotePath)}\n".toByteArray(Charsets.UTF_8)
            stream.write(cmdBytes, 0, cmdBytes.size)
            
            try {
                val buffer = ByteArray(12288) // 12KB chunks
                var bytesRead: Int
                while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                    if (bytesRead > 0) {
                        val base64 = Base64.encodeToString(buffer, 0, bytesRead, Base64.NO_WRAP)
                        val base64Bytes = base64.toByteArray()
                        stream.write(base64Bytes, 0, base64Bytes.size)
                    }
                }
                stream.close()
                true
            } catch (e: Exception) {
                stream.close()
                throw e
            } finally {
                inputStream.close()
            }
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Pulls a file from the remote device directly to an OutputStream.
     *
     * @param remotePath Absolute path on the remote device
     * @param outputStream Stream to write the file data to
     * @return true if the file was pulled successfully
     */
    suspend fun pullFile(remotePath: String, outputStream: java.io.OutputStream): Boolean = withContext(Dispatchers.IO) {
        val conn = connection ?: return@withContext false
        try {
            DebugLog.i(TAG, "Pulling file to stream: $remotePath")
            
            // Use exec:cat for direct binary stream from the device
            val stream = conn.open("exec:cat ${shellQuote(remotePath)}")
            
            try {
                val buffer = ByteArray(65536)
                var bytesRead: Int
                while (stream.read(buffer, 0, buffer.size).also { bytesRead = it } != -1) {
                    if (bytesRead > 0) {
                        outputStream.write(buffer, 0, bytesRead)
                    }
                }
                stream.close()
                DebugLog.i(TAG, "Binary file pull to stream complete")
                true
            } catch (e: Exception) {
                stream.close()
                throw e
            }
        } catch (e: Exception) {
            DebugLog.e(TAG, "Pull file to stream failed: $remotePath", e)
            false
        }
    }

    /**
     * Forwards a local TCP port to a remote socket on the device.
     * Mimics 'adb forward tcp:localPort localabstract:remoteSocket'.
     *
     * Suspends to ensure any previously bound ServerSocket on the same port is fully released
     * before attempting to bind a new one.
     */
    suspend fun forwardPort(localPort: Int, remoteSocket: String): kotlinx.coroutines.Job {
        // Cancel and WAIT for the old forwarder to fully stop (ServerSocket.close() in finally)
        forwardJobs.remove(localPort)?.cancelAndJoin()
        
        val bindDeferred = kotlinx.coroutines.CompletableDeferred<Boolean>()
        
        val job = managerScope.launch {
            val conn = connection
            if (conn == null) {
                bindDeferred.completeExceptionally(IllegalStateException("No ADB connection available"))
                return@launch
            }
            var serverSocket: java.net.ServerSocket? = null
            var canceller: kotlinx.coroutines.Job? = null
            val activeSockets = java.util.Collections.synchronizedSet(mutableSetOf<java.net.Socket>())
            try {
                // Retry binding if port is still in TIME_WAIT
                for (attempt in 1..8) {
                    try {
                        serverSocket = java.net.ServerSocket()
                        try {
                            serverSocket.reuseAddress = true
                        } catch (e: Exception) {
                            DebugLog.w(TAG, "Failed to set SO_REUSEADDR option on ServerSocket", e)
                        }
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                            try {
                                serverSocket.setOption(java.net.StandardSocketOptions.SO_REUSEPORT, true)
                            } catch (e: Exception) {
                                DebugLog.w(TAG, "Failed to set SO_REUSEPORT option on ServerSocket", e)
                            }
                        }
                        serverSocket.bind(java.net.InetSocketAddress("127.0.0.1", localPort))
                        bindDeferred.complete(true)
                        break
                    } catch (e: java.net.BindException) {
                        serverSocket?.close()
                        serverSocket = null
                        if (attempt == 8) {
                            bindDeferred.completeExceptionally(e)
                            throw e
                        }
                        DebugLog.w(TAG, "Port $localPort busy (attempt $attempt), retrying in ${300L * attempt}ms...")
                        kotlinx.coroutines.delay(300L * attempt)
                    } catch (e: Exception) {
                        serverSocket?.close()
                        serverSocket = null
                        bindDeferred.completeExceptionally(e)
                        throw e
                    }
                }
                
                val ss = serverSocket ?: return@launch
                
                // Force-close the ServerSocket and all active client sockets when the
                // coroutine is cancelled: the body may be blocked in accept() and would
                // otherwise never observe the cancellation. A child coroutine that only
                // awaits cancellation runs its finally block promptly, using public API only.
                canceller = launch {
                    try {
                        awaitCancellation()
                    } finally {
                        try { ss.close() } catch (e: Exception) {}
                        synchronized(activeSockets) {
                            activeSockets.forEach { try { it.close() } catch (e: Exception) {} }
                            activeSockets.clear()
                        }
                    }
                }

                DebugLog.i(TAG, "Local port forwarder started: 127.0.0.1:$localPort -> $remoteSocket")
                
                // Use a Channel to process accepted connections sequentially
                val sessionChannel = kotlinx.coroutines.channels.Channel<java.net.Socket>(kotlinx.coroutines.channels.Channel.UNLIMITED)
                
                // Sequential consumer: accepts TCP connections and opens ADB streams in order
                val consumerJob = launch(Dispatchers.IO) {
                    for (clientSocket in sessionChannel) {
                        try {
                            // We MUST open the ADB stream sequentially to preserve the order (Video, Audio, Control).
                            val adbStream = openAdbStream(conn, remoteSocket)
                            if (adbStream == null) {
                                activeSockets.remove(clientSocket)
                                clientSocket.close()
                                continue
                            }

                            // Once the stream is open, launch the piping in a background coroutine
                            launch {
                                try {
                                    pipeSocketToStream(clientSocket, adbStream, remoteSocket)
                                } catch (e: Exception) {
                                    DebugLog.w(TAG, "Forward session failed: ${e.message}")
                                } finally {
                                    activeSockets.remove(clientSocket)
                                    try { clientSocket.close() } catch (_: Exception) {}
                                    try { adbStream.close() } catch (_: Exception) {}
                                }
                            }
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            activeSockets.remove(clientSocket)
                            clientSocket.close()
                            throw e
                        } catch (e: Exception) {
                            DebugLog.w(TAG, "Failed to establish forward session for $remoteSocket: ${e.message}")
                            activeSockets.remove(clientSocket)
                            clientSocket.close()
                        }
                    }
                }
                
                // Producer: accepts TCP connections and enqueues them in order
                while (isActive) {
                    val clientSocket = try {
                        ss.accept()
                    } catch (e: Exception) {
                        if (isActive) DebugLog.w(TAG, "Forwarder accept failed", e)
                        break
                    }
                    
                    // Disable Nagle's algorithm to eliminate input/command buffering latency
                    // Increase socket buffer sizes to 512KB to accommodate high-bitrate frame spikes
                    try {
                        clientSocket.tcpNoDelay = true
                        clientSocket.sendBufferSize = 512 * 1024
                        clientSocket.receiveBufferSize = 512 * 1024
                    } catch (err: Exception) {
                        DebugLog.w(TAG, "Failed to optimize accepted client socket parameters", err)
                    }
                    
                    activeSockets.add(clientSocket)
                    sessionChannel.send(clientSocket)
                }
                
                sessionChannel.close()
                consumerJob.join()
            } catch (e: kotlinx.coroutines.CancellationException) {
                // Expected during shutdown/reconnect
            } catch (e: Exception) {
                DebugLog.e(TAG, "Failed to start local forwarding server on $localPort", e)
                if (!bindDeferred.isCompleted) bindDeferred.completeExceptionally(e)
            } finally {
                canceller?.cancel()
                serverSocket?.close()
                synchronized(activeSockets) {
                    activeSockets.forEach { try { it.close() } catch (e: Exception) {} }
                    activeSockets.clear()
                }
                forwardJobs.remove(localPort)
                DebugLog.i(TAG, "Local port forwarder stopped on $localPort")
            }
        }
        
        forwardJobs[localPort] = job
        bindDeferred.await()
        return job
    }

    private suspend fun openAdbStream(conn: AdbConnection, remoteSocket: String): AdbStream? {
        var lastError: Exception? = null
        for (attempt in 1..10) {
            try {
                return conn.open(remoteSocket)
            } catch (e: Exception) {
                lastError = e
                if (attempt < 10) kotlinx.coroutines.delay(1000L)
            }
        }
        DebugLog.w(TAG, "Failed to open ADB stream for $remoteSocket after retries. Last error: ${lastError?.message}")
        return null
    }

    private suspend fun pipeSocketToStream(clientSocket: java.net.Socket, adbStream: AdbStream, remoteSocket: String) = coroutineScope {
        val clientIn = clientSocket.getInputStream()
        val clientOut = clientSocket.getOutputStream()

        // Pipe Client -> ADB
        val job1 = launch {
            val buffer = ByteArray(32768)
            try {
                var read: Int
                while (clientIn.read(buffer, 0, buffer.size).also { read = it } != -1) {
                    adbStream.write(buffer, 0, read)
                }
            } catch (e: Exception) {
                // SocketException is expected during disconnect
                val msg = e.message ?: ""
                if (msg.contains("Socket closed") || msg.contains("Stream closed")) {
                    DebugLog.d(TAG, "Client->ADB ($remoteSocket) stream ended")
                } else {
                    DebugLog.w(TAG, "Client->ADB ($remoteSocket): Exception: ${e.message}")
                }
            } finally {
                try { adbStream.close() } catch (_: Exception) {}
                try { clientSocket.close() } catch (_: Exception) {} // Break ADB->Client
            }
        }

        // Pipe ADB -> Client
        val job2 = launch {
            val buffer = ByteArray(32768)
            try {
                var read: Int
                while (adbStream.read(buffer, 0, buffer.size).also { read = it } != -1) {
                    clientOut.write(buffer, 0, read)
                }
            } catch (e: Exception) {
                val msg = e.message ?: ""
                if (msg.contains("Socket closed") || msg.contains("Stream closed")) {
                    DebugLog.d(TAG, "ADB->Client ($remoteSocket) stream ended")
                } else {
                    DebugLog.w(TAG, "ADB->Client ($remoteSocket): Exception: ${e.message}")
                }
            } finally {
                try { clientSocket.close() } catch (_: Exception) {}
                try { adbStream.close() } catch (_: Exception) {} // Break Client->ADB
            }
        }

        job1.join()
        job2.join()
    }

    /**
     * Closes the connection and waits for all port forwarders to stop.
     */
    suspend fun closeAwait() = withContext(Dispatchers.IO) {
        val jobs = forwardJobs.values.toList()
        forwardJobs.clear()
        
        jobs.forEach { 
            try {
                it.cancelAndJoin()
            } catch (e: Exception) {
                DebugLog.w(TAG, "Error joining forward job on close", e)
            }
        }

        try {
            connection?.close()
            DebugLog.d(TAG, "Connection closed")
        } catch (e: Exception) {
            DebugLog.w(TAG, "Error closing connection", e)
        }
        connection = null
    }

    override fun close() {
        // Fallback for non-suspend callers.
        // Capture and null-out the connection reference immediately to prevent
        // new callers from using it, then close it asynchronously after forward
        // jobs have been fully cancelled.
        val jobs = forwardJobs.values.toList()
        forwardJobs.clear()
        val conn = connection
        connection = null
        
        managerScope.launch {
            jobs.forEach { 
                try {
                    it.cancelAndJoin()
                } catch (e: Exception) {
                    DebugLog.w(TAG, "Error joining forward job on close", e)
                }
            }
            // Close the connection only after all forward jobs have completed,
            // preventing use-after-close races in handleForwardSession().
            try {
                conn?.close()
                DebugLog.d(TAG, "Connection closed")
            } catch (e: Exception) {
                DebugLog.w(TAG, "Error closing connection", e)
            }
        }
    }
}

