package com.example.bridge

import android.content.Context
import android.os.Process
import androidx.annotation.Keep
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.system.exitProcess

@Keep
class ShizukuUserService : IShizukuShellService.Stub {

    @Keep
    constructor() : super()

    @Keep
    @Suppress("UNUSED_PARAMETER")
    constructor(context: Context) : super()

    override fun destroy() {
        exitProcess(0)
    }

    override fun getUid(): Int = Process.myUid()

    override fun execWhitelistedCommand(args: Array<out String>?): String {
        if (args.isNullOrEmpty()) return "ERROR: empty command"
        if (!isCommandWhitelisted(args)) {
            return "DENIED: command not in QuestBridge whitelist (${args.joinToString(" ")})"
        }

        return try {
            val process = ProcessBuilder(args.toList())
                .redirectErrorStream(true)
                .start()
            val output = BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                reader.readText().trim()
            }
            val exitCode = process.waitFor()
            if (exitCode == 0) {
                output.ifBlank { "OK" }
            } else {
                "EXIT($exitCode): ${output.ifBlank { "command failed" }}"
            }
        } catch (t: Throwable) {
            "ERROR: ${t.message ?: t.javaClass.simpleName}"
        }
    }

    private fun isCommandWhitelisted(args: Array<out String>): Boolean {
        val pkgRegex = Regex("^[a-zA-Z0-9._]+$")
        val componentRegex = Regex("^[a-zA-Z0-9._$/]+$")
        val permRegex = Regex("^[a-zA-Z0-9._]+$")
        val opRegex = Regex("^[A-Z0-9_]+$")

        return when (args[0]) {
            "pm" -> when {
                args.size == 4 &&
                    args[1] == "grant" &&
                    pkgRegex.matches(args[2]) &&
                    permRegex.matches(args[3]) -> true

                args.size == 3 &&
                    args[1] == "clear" &&
                    pkgRegex.matches(args[2]) -> true

                args.size == 4 &&
                    args[1] == "clear" &&
                    args[2] == "--cache-only" &&
                    pkgRegex.matches(args[3]) -> true

                else -> false
            }

            "appops" -> args.size == 5 &&
                args[1] == "set" &&
                pkgRegex.matches(args[2]) &&
                opRegex.matches(args[3]) &&
                args[4] in setOf("allow", "default", "ignore")

            "wm" -> when {
                args.size == 3 && args[1] == "density" && args[2] == "reset" -> true
                args.size == 3 && args[1] == "density" -> {
                    val dpi = args[2].toIntOrNull()
                    dpi != null && dpi in 160..640
                }
                else -> false
            }

            "am" -> when {
                args.size == 4 &&
                    args[1] == "set-standby-bucket" &&
                    pkgRegex.matches(args[2]) &&
                    args[3] in setOf("active", "working_set", "frequent", "rare") -> true

                args.size == 3 &&
                    args[1] == "force-stop" &&
                    pkgRegex.matches(args[2]) -> true

                args.size == 5 &&
                    args[1] == "start" &&
                    args[2] == "-S" &&
                    args[3] == "-n" &&
                    componentRegex.matches(args[4]) -> true

                args.size == 6 &&
                    args[1] == "start" &&
                    args[2] == "--windowingMode" &&
                    args[3] in setOf("1", "5") &&
                    args[4] == "-n" &&
                    componentRegex.matches(args[5]) -> true

                args.size == 7 &&
                    args[1] == "start" &&
                    args[2] == "-S" &&
                    args[3] == "--windowingMode" &&
                    args[4] in setOf("1", "5") &&
                    args[5] == "-n" &&
                    componentRegex.matches(args[6]) -> true

                else -> false
            }

            "logcat" -> args.size == 6 &&
                args[1] == "-d" &&
                args[2] == "-b" &&
                args[3] == "crash" &&
                args[4] == "-t" &&
                args[5] == "60"

            else -> false
        }
    }
}
