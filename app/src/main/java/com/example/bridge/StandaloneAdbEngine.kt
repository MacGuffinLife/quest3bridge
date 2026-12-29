package com.example.bridge

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.OutputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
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
    FAILED,
}

data class StandaloneEngineStatus(
    val state: StandaloneAdbState = StandaloneAdbState.DISCONNECTED,
    val host: String = DEFAULT_HOST,
    val port: Int = DEFAULT_PORT,
    val detail: String = "未连接（点击一键直连 127.0.0.1:5555，无需安装 Shizuku）",
) {
    companion object {
        const val DEFAULT_HOST = "127.0.0.1"
        const val DEFAULT_PORT = 5555
    }
}

/**
 * Pure-Kotlin self-contained Android ADB TCP client.
 * Connects directly to adbd on localhost (127.0.0.1:5555) using a persisted RSA-2048 keypair,
 * removing any dependency on Shizuku or external helper apps.
 */
class StandaloneAdbEngine(private val context: Context) {

    private val _status = MutableStateFlow(StandaloneEngineStatus())
    val status: StateFlow<StandaloneEngineStatus> = _status.asStateFlow()

    private val connectionMutex = Mutex()
    private var socket: Socket? = null
    private var input: DataInputStream? = null
    private var output: OutputStream? = null
    private var nextLocalId = 1

    private val keyPair: KeyPair by lazy { loadOrGenerateKeyPair() }

    val isConnected: Boolean
        get() = _status.value.state == StandaloneAdbState.CONNECTED && socket?.isConnected == true && socket?.isClosed == false

    suspend fun connect(
        host: String = _status.value.host,
        port: Int = _status.value.port,
    ): Result<String> = withContext(Dispatchers.IO) {
        connectionMutex.withLock {
            closeSocketLocked()
            _status.value = StandaloneEngineStatus(
                state = StandaloneAdbState.CONNECTING,
                host = host,
                port = port,
                detail = "正在直连本地 ADB 守护进程 ($host:$port)…",
            )

            runCatching<String> {
                val sock = Socket()
                sock.connect(InetSocketAddress(host, port), 3500)
                sock.soTimeout = 45_000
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
                            sock.soTimeout = 15_000
                            val banner = String(reply.payload, Charsets.UTF_8).trim('\u0000')
                            _status.value = StandaloneEngineStatus(
                                state = StandaloneAdbState.CONNECTED,
                                host = host,
                                port = port,
                                detail = "独立引擎已连接 ($host:$port · $banner)",
                            )
                            return@runCatching "独立引擎已直连 $host:$port（UID 2000 就绪，无需 Shizuku）"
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
                                _status.value = StandaloneEngineStatus(
                                    state = StandaloneAdbState.AWAITING_AUTHORIZATION,
                                    host = host,
                                    port = port,
                                    detail = "请在 Quest 3 弹窗中点击「始终允许 USB 调试」…",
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
                        err is java.net.ConnectException ->
                        "连接被拒绝 ($host:$port)：本地 ADB 端口尚未开启。请用电脑或 SideQuest 执行一次 adb -d tcpip 5555（重启头显前一直有效，无需 Shizuku）"
                    err is java.net.SocketTimeoutException ->
                        "连接超时：请确认已在 Quest 3 弹窗点击「允许调试」或端口号是否正确"
                    else -> "直连失败：${err.message ?: err.javaClass.simpleName}"
                }
                _status.value = StandaloneEngineStatus(
                    state = StandaloneAdbState.FAILED,
                    host = host,
                    port = port,
                    detail = friendly,
                )
            }
        }
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        connectionMutex.withLock {
            closeSocketLocked()
            _status.value = _status.value.copy(
                state = StandaloneAdbState.DISCONNECTED,
                detail = "已断开独立引擎",
            )
        }
    }

    suspend fun execWhitelistedShell(args: Array<String>): Result<String> = withContext(Dispatchers.IO) {
        if (!isCommandWhitelisted(args)) {
            return@withContext Result.failure(IllegalArgumentException("DENIED: command not whitelisted"))
        }

        connectionMutex.withLock {
            val sock = socket
            val inStream = input
            val outStream = output
            if (sock == null || sock.isClosed || !sock.isConnected || inStream == null || outStream == null) {
                _status.value = _status.value.copy(state = StandaloneAdbState.DISCONNECTED)
                return@withContext Result.failure(IllegalStateException("独立引擎未连接"))
            }

            runCatching {
                val localId = nextLocalId++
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
                            }
                        }

                        A_CLSE -> {
                            if (pkt.arg1 == localId) {
                                if (remoteId == 0) remoteId = pkt.arg0
                                sendPacket(outStream, A_CLSE, localId, remoteId, ByteArray(0))
                                break
                            }
                        }
                    }
                }

                stdout.toString(Charsets.UTF_8.name()).trim().ifBlank { "OK" }
            }.onFailure {
                closeSocketLocked()
                _status.value = _status.value.copy(
                    state = StandaloneAdbState.DISCONNECTED,
                    detail = "独立引擎连接已断开，请重新点击连接",
                )
            }
        }
    }

    private fun closeSocketLocked() {
        runCatching { input?.close() }
        runCatching { output?.close() }
        runCatching { socket?.close() }
        input = null
        output = null
        socket = null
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
        header.int // magic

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
