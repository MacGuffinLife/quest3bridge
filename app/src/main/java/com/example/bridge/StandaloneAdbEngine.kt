package com.example.bridge

import android.content.Context
import android.util.Base64
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.math.BigInteger
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher

enum class StandaloneAdbState {
    DISCONNECTED,
    CONNECTING,
    AWAITING_AUTHORIZATION,
    CONNECTED,
    RECONNECTING,
    FAILED,
}

@Immutable
data class StandaloneEngineStatus(
    val state: StandaloneAdbState = StandaloneAdbState.DISCONNECTED,
    val host: String = DEFAULT_HOST,
    val port: Int = DEFAULT_PORT,
    val detail: String = "未连接（点击一键直连 127.0.0.1:5555，无需安装 Shizuku）",
    val autoReconnectEnabled: Boolean = false,
    val reconnectCount: Int = 0,
    val lastDisconnectReason: String? = null,
) {
    companion object {
        const val DEFAULT_HOST = "127.0.0.1"
        const val DEFAULT_PORT = 5555
    }
}

/**
 * Pure-Kotlin self-contained Android ADB TCP client.
 * Connects directly to adbd on localhost (127.0.0.1:5555) using a persisted RSA-2048 keypair,
 * featuring TCP keepalive, lightweight heartbeat, protocol framing validation, and transparent
 * auto-reconnect + retry-once on Quest 3 background socket resets.
 */
class StandaloneAdbEngine(private val context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _status = MutableStateFlow(
        StandaloneEngineStatus(
            host = savedHost(),
            port = savedPort(),
            autoReconnectEnabled = isAutoReconnectSaved(),
            detail = if (isAutoReconnectSaved()) {
                "已记住上次连接配置，正在自动重连本地引擎…"
            } else {
                "未连接（点击一键直连 127.0.0.1:5555，无需安装 Shizuku）"
            },
        ),
    )
    val status: StateFlow<StandaloneEngineStatus> = _status.asStateFlow()

    private val connectionMutex = Mutex()
    private var socket: Socket? = null
    private var input: DataInputStream? = null
    private var output: OutputStream? = null
    private var nextLocalId = 1
    private var negotiatedMaxPayload = MAX_DATA
    private var heartbeatJob: Job? = null
    private var totalReconnects = 0

    private val keyPair: KeyPair by lazy { loadOrGenerateKeyPair() }

    val isConnected: Boolean
        get() = _status.value.state == StandaloneAdbState.CONNECTED &&
            socket?.isConnected == true &&
            socket?.isClosed == false

    val shouldAutoReconnect: Boolean
        get() = isAutoReconnectSaved()

    suspend fun connect(
        host: String = _status.value.host,
        port: Int = _status.value.port,
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanHost = host.trim().ifBlank { StandaloneEngineStatus.DEFAULT_HOST }
        val cleanPort = port.coerceIn(1, 65535)
        saveConnectionPrefs(cleanHost, cleanPort, autoReconnect = true)

        val result = connectionMutex.withLock {
            connectLocked(host = cleanHost, port = cleanPort, isAutoRetry = false)
        }
        if (result.isSuccess) {
            startHeartbeatLoop()
        }
        result
    }

    /**
     * Silently ensures the local ADB socket is alive if the user previously enabled it.
     * Takes ~20ms with zero popup once RSA key is trusted.
     */
    suspend fun ensureConnectedIfEnabled(): Boolean = withContext(Dispatchers.IO) {
        if (!isAutoReconnectSaved()) return@withContext false
        if (isConnected) {
            startHeartbeatLoop()
            return@withContext true
        }
        val host = savedHost()
        val port = savedPort()
        val res = connectionMutex.withLock {
            if (isSocketOpenLocked()) {
                Result.success("already connected")
            } else {
                connectLocked(host = host, port = port, isAutoRetry = true)
            }
        }
        if (res.isSuccess) {
            startHeartbeatLoop()
        }
        res.isSuccess
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        heartbeatJob?.cancel()
        heartbeatJob = null
        saveConnectionPrefs(savedHost(), savedPort(), autoReconnect = false)
        connectionMutex.withLock {
            closeSocketLocked()
            _status.value = _status.value.copy(
                state = StandaloneAdbState.DISCONNECTED,
                autoReconnectEnabled = false,
                detail = "已手动断开独立引擎（已暂停自动重连）",
                lastDisconnectReason = null,
            )
        }
    }

    suspend fun execWhitelistedShell(args: Array<String>): Result<String> = withContext(Dispatchers.IO) {
        if (!isCommandWhitelisted(args)) {
            return@withContext Result.failure(IllegalArgumentException("DENIED: command not whitelisted"))
        }

        connectionMutex.withLock {
            // Auto-heal before running command if socket dropped in background
            if (!isSocketOpenLocked()) {
                if (!isAutoReconnectSaved()) {
                    _status.value = _status.value.copy(state = StandaloneAdbState.DISCONNECTED)
                    return@withContext Result.failure(IllegalStateException("独立引擎未连接"))
                }
                val reconnectRes = connectLocked(savedHost(), savedPort(), isAutoRetry = true)
                if (reconnectRes.isFailure) {
                    return@withContext Result.failure(
                        reconnectRes.exceptionOrNull() ?: IllegalStateException("自动重连失败"),
                    )
                }
            }

            // Attempt #1 on current socket
            val firstTry = runShellLocked(args)
            if (firstTry.isSuccess) {
                return@withContext firstTry
            }

            // Socket went stale / kicked by Horizon OS or adbd -> transparently reconnect & retry ONCE
            val firstErr = firstTry.exceptionOrNull()
            val disconnectReason = describeDisconnectReason(firstErr)
            closeSocketLocked()

            if (!isAutoReconnectSaved()) {
                _status.value = _status.value.copy(
                    state = StandaloneAdbState.DISCONNECTED,
                    detail = "连接中断：$disconnectReason",
                    lastDisconnectReason = disconnectReason,
                )
                return@withContext Result.failure(firstErr ?: IOException(disconnectReason))
            }

            totalReconnects++
            val healRes = connectLocked(
                host = savedHost(),
                port = savedPort(),
                isAutoRetry = true,
                previousReason = disconnectReason,
            )
            if (healRes.isFailure) {
                return@withContext Result.failure(
                    healRes.exceptionOrNull() ?: firstErr ?: IOException(disconnectReason),
                )
            }

            // Attempt #2 on fresh socket
            val secondTry = runShellLocked(args)
            if (secondTry.isFailure) {
                val secondReason = describeDisconnectReason(secondTry.exceptionOrNull())
                closeSocketLocked()
                _status.value = _status.value.copy(
                    state = StandaloneAdbState.FAILED,
                    detail = "重连后执行仍失败：$secondReason",
                    lastDisconnectReason = secondReason,
                )
            }
            secondTry
        }
    }

    private fun startHeartbeatLoop() {
        if (heartbeatJob?.isActive == true) return
        heartbeatJob = engineScope.launch {
            while (isActive && isAutoReconnectSaved()) {
                delay(HEARTBEAT_INTERVAL_MS)
                if (!isAutoReconnectSaved()) break

                val alive = connectionMutex.withLock {
                    if (!isSocketOpenLocked()) {
                        false
                    } else {
                        runShellLocked(arrayOf("true")).isSuccess
                    }
                }

                if (!alive && isAutoReconnectSaved()) {
                    // Self-heal silently with fast backoff before reporting failure
                    val backoffs = longArrayOf(600L, 1800L, 3500L)
                    var healed = false
                    for (waitMs in backoffs) {
                        if (!isActive || !isAutoReconnectSaved()) break
                        delay(waitMs)
                        val res = connectionMutex.withLock {
                            if (isSocketOpenLocked()) {
                                Result.success("ok")
                            } else {
                                totalReconnects++
                                connectLocked(
                                    host = savedHost(),
                                    port = savedPort(),
                                    isAutoRetry = true,
                                    previousReason = "后台空闲通道被系统回收，已自动重连",
                                )
                            }
                        }
                        if (res.isSuccess) {
                            healed = true
                            break
                        }
                    }
                    if (!healed && !isAutoReconnectSaved()) break
                }
            }
        }
    }

    private fun connectLocked(
        host: String,
        port: Int,
        isAutoRetry: Boolean,
        previousReason: String? = null,
    ): Result<String> {
        closeSocketLocked()
        _status.value = StandaloneEngineStatus(
            state = if (isAutoRetry) StandaloneAdbState.RECONNECTING else StandaloneAdbState.CONNECTING,
            host = host,
            port = port,
            autoReconnectEnabled = isAutoReconnectSaved(),
            reconnectCount = totalReconnects,
            lastDisconnectReason = previousReason,
            detail = if (isAutoRetry) {
                "检测到后台连接中断，正在自动重连 ($host:$port)…"
            } else {
                "正在直连本地 ADB 守护进程 ($host:$port)…"
            },
        )

        return runCatching<String> {
            val sock = Socket()
            sock.tcpNoDelay = true
            sock.keepAlive = true
            sock.connect(InetSocketAddress(host, port), 3500)
            // Shorter timeout on silent auto-reconnect when key was already authorized
            sock.soTimeout = if (isAutoRetry && hasEverAuthorized()) 8_000 else 45_000
            val inStream = DataInputStream(sock.getInputStream())
            val outStream = sock.getOutputStream()

            // 1. Send CNXN handshake
            sendPacket(
                out = outStream,
                command = A_CNXN,
                arg0 = A_VERSION,
                arg1 = MAX_DATA,
                payload = "host::features=cmd\u0000".toByteArray(Charsets.UTF_8),
            )

            var sentSignature = false
            var sentPublicKey = false

            while (true) {
                val reply = readPacket(inStream)
                when (reply.command) {
                    A_CNXN -> {
                        socket = sock
                        input = inStream
                        output = outStream
                        nextLocalId = 1
                        negotiatedMaxPayload = reply.arg1.coerceIn(4096, MAX_DATA)
                        sock.soTimeout = COMMAND_TIMEOUT_MS
                        markEverAuthorized()
                        val banner = String(reply.payload, Charsets.UTF_8).trim('\u0000')
                        val healSuffix = if (totalReconnects > 0) " · 已自动保活重连 ${totalReconnects} 次" else " · 心跳保活已开启"
                        _status.value = StandaloneEngineStatus(
                            state = StandaloneAdbState.CONNECTED,
                            host = host,
                            port = port,
                            autoReconnectEnabled = isAutoReconnectSaved(),
                            reconnectCount = totalReconnects,
                            lastDisconnectReason = previousReason,
                            detail = "独立引擎已直连 ($host:$port · $banner)$healSuffix",
                        )
                        return@runCatching "独立引擎已直连 $host:$port（UID 2000 就绪，已开启断线秒连）"
                    }

                    A_AUTH -> {
                        if (reply.arg0 != ADB_AUTH_TOKEN) {
                            error("Unexpected AUTH type: ${reply.arg0}")
                        }
                        if (!sentSignature) {
                            sentSignature = true
                            val signature = signAdbToken(reply.payload, keyPair.private as RSAPrivateKey)
                            sendPacket(outStream, A_AUTH, ADB_AUTH_SIGNATURE, 0, signature)
                        } else if (!sentPublicKey) {
                            sentPublicKey = true
                            sock.soTimeout = 45_000
                            _status.value = StandaloneEngineStatus(
                                state = StandaloneAdbState.AWAITING_AUTHORIZATION,
                                host = host,
                                port = port,
                                autoReconnectEnabled = isAutoReconnectSaved(),
                                reconnectCount = totalReconnects,
                                lastDisconnectReason = previousReason,
                                detail = "请在 Quest 3 弹窗中勾选并点击「始终允许 USB 调试」…",
                            )
                            val pubPayload = buildAdbPublicKeyPayload(keyPair.public as RSAPublicKey)
                            sendPacket(outStream, A_AUTH, ADB_AUTH_RSAPUBLICKEY, 0, pubPayload)
                        } else {
                            error("本地 ADB 拒绝授权，请在头显弹窗中点击允许")
                        }
                    }

                    else -> error("ADB 握手收到异常指令: 0x${reply.command.toString(16)}")
                }
            }
            error("ADB 握手意外中断")
        }.onFailure { err ->
            closeSocketLocked()
            val friendly = when {
                err.message?.contains("ECONNREFUSED", ignoreCase = true) == true ||
                    err is ConnectException ->
                    "连接被拒绝 ($host:$port)：本地 ADB 端口已关闭（常见于头显重启或关闭无线调试）。请执行一次 adb -d tcpip 5555 或在 SideQuest 点 Enable Wireless ADB"
                err is SocketTimeoutException ->
                    "连接超时：请确认已在 Quest 3 弹窗点击「始终允许」或端口号是否正确"
                else -> "直连失败：${describeDisconnectReason(err)}"
            }
            _status.value = StandaloneEngineStatus(
                state = StandaloneAdbState.FAILED,
                host = host,
                port = port,
                autoReconnectEnabled = isAutoReconnectSaved(),
                reconnectCount = totalReconnects,
                lastDisconnectReason = describeDisconnectReason(err),
                detail = friendly,
            )
        }
    }

    private fun runShellLocked(args: Array<String>): Result<String> {
        val sock = socket
        val inStream = input
        val outStream = output
        if (sock == null || sock.isClosed || !sock.isConnected || inStream == null || outStream == null) {
            return Result.failure(IOException("Socket not open"))
        }

        return runCatching {
            sock.soTimeout = COMMAND_TIMEOUT_MS
            val localId = nextLocalId++
            if (nextLocalId > 1_000_000) nextLocalId = 1
            val shellCommand = args.joinToString(" ")
            sendPacket(
                out = outStream,
                command = A_OPEN,
                arg0 = localId,
                arg1 = 0,
                payload = "shell:$shellCommand\u0000".toByteArray(Charsets.UTF_8),
            )

            val stdout = ByteArrayOutputStream()
            var remoteId = 0

            while (true) {
                val pkt = readPacket(inStream)
                when (pkt.command) {
                    A_OKAY -> {
                        if (pkt.arg1 == localId) {
                            remoteId = pkt.arg0
                        }
                    }

                    A_WRTE -> {
                        if (pkt.arg1 == localId) {
                            if (remoteId == 0) remoteId = pkt.arg0
                            stdout.write(pkt.payload)
                            sendPacket(outStream, A_OKAY, localId, remoteId, ByteArray(0))
                        } else if (pkt.arg0 != 0) {
                            // Gracefully reject stray stream packets so adbd doesn't stall
                            sendPacket(outStream, A_CLSE, 0, pkt.arg0, ByteArray(0))
                        }
                    }

                    A_CLSE -> {
                        if (pkt.arg1 == localId) {
                            val effectiveRemote = if (pkt.arg0 != 0) pkt.arg0 else remoteId
                            // Only acknowledge CLSE when remoteId is valid (non-zero);
                            // sending A_CLSE(localId, 0) violates AOSP adbd protocol.
                            if (effectiveRemote != 0 && pkt.arg0 != 0) {
                                sendPacket(outStream, A_CLSE, localId, effectiveRemote, ByteArray(0))
                            }
                            break
                        }
                    }

                    A_CNXN -> {
                        // Unexpected reset from adbd -> treat as stale transport
                        throw IOException("adbd 主动重置了传输会话")
                    }
                }
            }

            stdout.toString(Charsets.UTF_8.name()).trim().ifBlank { "OK" }
        }
    }

    private fun isSocketOpenLocked(): Boolean {
        val sock = socket ?: return false
        return sock.isConnected && !sock.isClosed && !sock.isInputShutdown && !sock.isOutputShutdown &&
            input != null && output != null
    }

    private fun closeSocketLocked() {
        runCatching { input?.close() }
        runCatching { output?.close() }
        runCatching { socket?.close() }
        input = null
        output = null
        socket = null
    }

    private fun describeDisconnectReason(err: Throwable?): String = when (err) {
        null -> "未知连接中断"
        is EOFException -> "对端关闭通道（Horizon OS 后台回收或 adbd 抢占）"
        is ConnectException -> "5555 端口未开启（ECONNREFUSED）"
        is SocketTimeoutException -> "ADB 响应超时"
        else -> {
            val msg = err.message.orEmpty()
            when {
                msg.contains("Broken pipe", ignoreCase = true) ||
                    msg.contains("EPIPE", ignoreCase = true) -> "管道断开（系统回收空闲连接）"
                msg.contains("Connection reset", ignoreCase = true) ||
                    msg.contains("ECONNRESET", ignoreCase = true) -> "连接被 adbd 重置（可能有其他工具占用了 5555）"
                msg.isNotBlank() -> msg
                else -> err.javaClass.simpleName
            }
        }
    }

    private fun savedHost(): String =
        prefs.getString(KEY_HOST, StandaloneEngineStatus.DEFAULT_HOST)
            ?.trim()
            ?.ifBlank { StandaloneEngineStatus.DEFAULT_HOST }
            ?: StandaloneEngineStatus.DEFAULT_HOST

    private fun savedPort(): Int =
        prefs.getInt(KEY_PORT, StandaloneEngineStatus.DEFAULT_PORT).coerceIn(1, 65535)

    private fun isAutoReconnectSaved(): Boolean =
        prefs.getBoolean(KEY_AUTO_RECONNECT, false)

    private fun hasEverAuthorized(): Boolean =
        prefs.getBoolean(KEY_EVER_AUTHORIZED, false)

    private fun markEverAuthorized() {
        prefs.edit().putBoolean(KEY_EVER_AUTHORIZED, true).apply()
    }

    private fun saveConnectionPrefs(host: String, port: Int, autoReconnect: Boolean) {
        prefs.edit()
            .putString(KEY_HOST, host)
            .putInt(KEY_PORT, port)
            .putBoolean(KEY_AUTO_RECONNECT, autoReconnect)
            .apply()
    }

    private fun loadOrGenerateKeyPair(): KeyPair {
        val privFile = File(context.filesDir, "questbridge_adb_rsa.pk8")
        val pubFile = File(context.filesDir, "questbridge_adb_rsa.pub")
        if (privFile.exists() && pubFile.exists()) {
            val loaded = runCatching {
                val kf = KeyFactory.getInstance("RSA")
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privFile.readBytes()))
                val pub = kf.generatePublic(X509EncodedKeySpec(pubFile.readBytes()))
                KeyPair(pub, priv)
            }.getOrNull()
            if (loaded != null) return loaded
        }

        val gen = KeyPairGenerator.getInstance("RSA")
        gen.initialize(2048)
        val created = gen.generateKeyPair()
        runCatching {
            privFile.writeBytes(created.private.encoded)
            pubFile.writeBytes(created.public.encoded)
        }
        return created
    }

    /**
     * Exact AOSP ADB token signing: PKCS#1 v1.5 RSA private-key encryption over
     * ASN.1 SHA-1 DigestInfo prefix (15 bytes) + 20-byte ADB challenge token.
     */
    private fun signAdbToken(token: ByteArray, privateKey: RSAPrivateKey): ByteArray {
        val digestInfo = ByteArray(SHA1_DIGEST_INFO_PREFIX.size + token.size)
        System.arraycopy(SHA1_DIGEST_INFO_PREFIX, 0, digestInfo, 0, SHA1_DIGEST_INFO_PREFIX.size)
        System.arraycopy(token, 0, digestInfo, SHA1_DIGEST_INFO_PREFIX.size, token.size)

        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, privateKey)
        return cipher.doFinal(digestInfo)
    }

    /**
     * Exact AOSP 524-byte Android RSA Public Key binary format, Base64 encoded.
     */
    private fun buildAdbPublicKeyPayload(publicKey: RSAPublicKey): ByteArray {
        val modulus = publicKey.modulus
        val exponent = publicKey.publicExponent.toInt()
        val r32 = BigInteger.ZERO.setBit(32)
        val n0inv = r32.subtract(modulus.modInverse(r32)).toInt()
        val r = BigInteger.ZERO.setBit(2048)
        val rr = r.multiply(r).mod(modulus)

        val buf = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(64) // len in 32-bit words (2048 / 32)
        buf.putInt(n0inv)

        var tempN = modulus
        for (i in 0 until 64) {
            val divRem = tempN.divideAndRemainder(r32)
            buf.putInt(divRem[1].toInt())
            tempN = divRem[0]
        }

        var tempRR = rr
        for (i in 0 until 64) {
            val divRem = tempRR.divideAndRemainder(r32)
            buf.putInt(divRem[1].toInt())
            tempRR = divRem[0]
        }

        buf.putInt(exponent)
        val b64 = Base64.encodeToString(buf.array(), Base64.NO_WRAP)
        return "$b64 questbridge@quest3\u0000".toByteArray(Charsets.UTF_8)
    }

    private data class AdbPacket(
        val command: Int,
        val arg0: Int,
        val arg1: Int,
        val payload: ByteArray,
    )

    private fun sendPacket(
        out: OutputStream,
        command: Int,
        arg0: Int,
        arg1: Int,
        payload: ByteArray,
    ) {
        var checksum = 0
        for (b in payload) {
            checksum += (b.toInt() and 0xFF)
        }
        val header = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(command)
            .putInt(arg0)
            .putInt(arg1)
            .putInt(payload.size)
            .putInt(checksum)
            .putInt(command xor -1)
            .array()

        out.write(header)
        if (payload.isNotEmpty()) {
            out.write(payload)
        }
        out.flush()
    }

    private fun readPacket(inStream: DataInputStream): AdbPacket {
        val headerBytes = ByteArray(24)
        inStream.readFully(headerBytes)
        val header = ByteBuffer.wrap(headerBytes).order(ByteOrder.LITTLE_ENDIAN)
        val command = header.int
        val arg0 = header.int
        val arg1 = header.int
        val dataLength = header.int
        header.int // crc32
        val magic = header.int

        if ((command xor -1) != magic) {
            throw IOException("ADB 协议帧校验失败（magic mismatch），触发自动重连")
        }
        if (dataLength < 0 || dataLength > MAX_DATA * 4) {
            throw IOException("ADB 负载长度异常 ($dataLength)，触发自动重连")
        }

        val payload = if (dataLength > 0) {
            ByteArray(dataLength).also { inStream.readFully(it) }
        } else {
            ByteArray(0)
        }
        return AdbPacket(command, arg0, arg1, payload)
    }

    private fun isCommandWhitelisted(args: Array<String>): Boolean {
        if (args.isEmpty()) return false
        val pkgRegex = Regex("^[a-zA-Z0-9._]+$")
        val componentRegex = Regex("^[a-zA-Z0-9._$/]+$")
        val permRegex = Regex("^[a-zA-Z0-9._]+$")
        val opRegex = Regex("^[A-Z0-9_]+$")

        return when (args[0]) {
            "true" -> args.size == 1 // Zero-side-effect heartbeat ping
            "pm" -> when {
                args.size == 4 && args[1] == "grant" && pkgRegex.matches(args[2]) && permRegex.matches(args[3]) -> true
                args.size == 3 && args[1] == "clear" && pkgRegex.matches(args[2]) -> true
                args.size == 4 && args[1] == "clear" && args[2] == "--cache-only" && pkgRegex.matches(args[3]) -> true
                else -> false
            }
            "appops" -> args.size == 5 && args[1] == "set" && pkgRegex.matches(args[2]) &&
                opRegex.matches(args[3]) && args[4] in setOf("allow", "default", "ignore")
            "wm" -> (args.size == 3 && args[1] == "density" && args[2] == "reset") ||
                (args.size == 3 && args[1] == "density" && args[2].toIntOrNull() in 160..640)
            "am" -> when {
                args.size == 4 && args[1] == "set-standby-bucket" && pkgRegex.matches(args[2]) &&
                    args[3] in setOf("active", "working_set", "frequent", "rare") -> true
                args.size == 3 && args[1] == "force-stop" && pkgRegex.matches(args[2]) -> true
                args.size == 5 && args[1] == "start" && args[2] == "-S" && args[3] == "-n" &&
                    componentRegex.matches(args[4]) -> true
                args.size == 9 && args[1] == "start" && args[2] == "-a" &&
                    args[3] == "android.intent.action.MAIN" && args[4] == "-c" &&
                    args[5] == "android.intent.category.LAUNCHER" && args[6] == "-n" &&
                    componentRegex.matches(args[7]) && args[8] == "--activity-clear-task" -> true
                args.size == 8 && args[1] == "start" && args[2] == "-a" &&
                    args[3] == "android.intent.action.MAIN" && args[4] == "-c" &&
                    args[5] == "android.intent.category.LAUNCHER" && args[6] == "-n" &&
                    componentRegex.matches(args[7]) -> true
                args.size == 6 && args[1] == "start" && args[2] == "--windowingMode" &&
                    args[3] in setOf("1", "5") && args[4] == "-n" && componentRegex.matches(args[5]) -> true
                args.size == 7 && args[1] == "start" && args[2] == "-S" && args[3] == "--windowingMode" &&
                    args[4] in setOf("1", "5") && args[5] == "-n" && componentRegex.matches(args[6]) -> true
                else -> false
            }
            "logcat" -> args.size == 6 && args[1] == "-d" && args[2] == "-b" &&
                args[3] == "crash" && args[4] == "-t" && args[5] == "60"
            else -> false
        }
    }

    companion object {
        private const val PREFS_NAME = "questbridge_standalone_adb"
        private const val KEY_HOST = "host"
        private const val KEY_PORT = "port"
        private const val KEY_AUTO_RECONNECT = "auto_reconnect"
        private const val KEY_EVER_AUTHORIZED = "ever_authorized"

        private const val HEARTBEAT_INTERVAL_MS = 20_000L
        private const val COMMAND_TIMEOUT_MS = 15_000

        private const val A_CNXN = 0x4e584e43
        private const val A_AUTH = 0x48545541
        private const val A_OPEN = 0x4e45504f
        private const val A_OKAY = 0x59414b4f
        private const val A_CLSE = 0x45534c43
        private const val A_WRTE = 0x45545257
        private const val A_VERSION = 0x01000001
        private const val MAX_DATA = 256 * 1024

        private const val ADB_AUTH_TOKEN = 1
        private const val ADB_AUTH_SIGNATURE = 2
        private const val ADB_AUTH_RSAPUBLICKEY = 3

        private val SHA1_DIGEST_INFO_PREFIX = byteArrayOf(
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e,
            0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14,
        )
    }
}
