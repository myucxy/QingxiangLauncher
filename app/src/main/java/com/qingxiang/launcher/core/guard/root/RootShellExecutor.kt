package com.qingxiang.launcher.core.guard.root

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

data class ShellResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String
) {
    val isSuccess: Boolean get() = exitCode == 0
}

interface ShellExecutor {
    suspend fun isRootAvailable(): Boolean
    suspend fun execRoot(command: String, timeoutSeconds: Long = 6L): ShellResult
}

class RootShellExecutor : ShellExecutor {

    override suspend fun isRootAvailable(): Boolean {
        val result = execRoot("id", timeoutSeconds = 3L)
        return result.isSuccess && result.stdout.contains("uid=0")
    }

    /**
     * Drains stdout and stderr concurrently BEFORE waitFor() so large command outputs
     * can never deadlock on full OS pipe buffers.
     */
    override suspend fun execRoot(command: String, timeoutSeconds: Long): ShellResult =
        withContext(Dispatchers.IO) {
            runCatching {
                val process = ProcessBuilder("su", "-c", command).start()
                coroutineScope {
                    val stdoutDeferred = async(Dispatchers.IO) {
                        runCatching {
                            BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
                        }.getOrDefault("")
                    }
                    val stderrDeferred = async(Dispatchers.IO) {
                        runCatching {
                            BufferedReader(InputStreamReader(process.errorStream)).use { it.readText() }
                        }.getOrDefault("")
                    }

                    val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
                    if (!finished) {
                        process.destroyForcibly()
                        stdoutDeferred.cancel()
                        stderrDeferred.cancel()
                        return@coroutineScope ShellResult(-1, "", "Root 命令执行超时")
                    }
                    ShellResult(
                        exitCode = process.exitValue(),
                        stdout = stdoutDeferred.await().trim(),
                        stderr = stderrDeferred.await().trim()
                    )
                }
            }.getOrElse { ex ->
                ShellResult(-1, "", ex.message ?: "无法调用 su")
            }
        }
}
