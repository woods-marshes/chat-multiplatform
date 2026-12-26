package com.github.woodsmarshes.chat.core.yjs

import java.io.File
import java.util.Base64
import java.util.concurrent.TimeUnit

/** Runs the Node.js Yjs oracle script (jvmTest only). */
internal class NodeOracle {
    val nodeModules: File? = findNodeModules()
    private val script: File? = extractScript()
    val available: Boolean = nodeModules != null && script != null && nodeIsRunnable()

    fun encodeBase64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    fun decodeBase64(text: String): ByteArray = Base64.getDecoder().decode(text)

    fun run(request: Map<String, Any?>): Map<String, Any?> {
        check(available) { "Node.js oracle is not available" }
        val process =
            ProcessBuilder("node", script!!.absolutePath, nodeModules!!.absolutePath)
                .redirectErrorStream(false)
                .start()
        process.outputStream.use { stream ->
            stream.write(MiniJson.stringify(request).toByteArray(Charsets.UTF_8))
        }
        val stdout = StringBuilder()
        val stderr = StringBuilder()
        val stdoutReader =
            Thread { stdout.append(process.inputStream.readBytes().toString(Charsets.UTF_8)) }.apply {
                isDaemon = true
                start()
            }
        val stderrReader =
            Thread { stderr.append(process.errorStream.readBytes().toString(Charsets.UTF_8)) }.apply {
                isDaemon = true
                start()
            }
        check(process.waitFor(60, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            "Node.js oracle timed out"
        }
        stdoutReader.join()
        stderrReader.join()
        check(process.exitValue() == 0) { "Node.js oracle failed (${process.exitValue()}): $stderr" }
        return MiniJson.asObject(MiniJson.parse(stdout.toString()))
    }

    private fun nodeIsRunnable(): Boolean =
        try {
            val process = ProcessBuilder("node", "--version").redirectErrorStream(true).start()
            val finished = process.waitFor(15, TimeUnit.SECONDS)
            if (finished) {
                process.exitValue() == 0
            } else {
                process.destroyForcibly()
                false
            }
        } catch (_: Exception) {
            false
        }

    private fun extractScript(): File? {
        val resource = javaClass.getResourceAsStream("/yjs-oracle.cjs") ?: return null
        val file = File.createTempFile("yjs-oracle", ".cjs")
        resource.use { input -> file.outputStream().use(input::copyTo) }
        file.deleteOnExit()
        return file
    }

    private fun findNodeModules(): File? {
        val candidates = mutableListOf<File>()
        System.getenv("YJS_NODE_MODULES")?.takeIf { it.isNotBlank() }?.let { candidates += File(it) }
        System.getenv("YJS_ORACLE_NODE_MODULES")?.takeIf { it.isNotBlank() }?.let { candidates += File(it) }
        var directory: File? = File(System.getProperty("user.dir")).absoluteFile
        while (directory != null) {
            candidates += File(directory, "collab-server/node_modules")
            candidates += File(directory, "tiptap-bridge/node_modules")
            directory = directory.parentFile
        }
        return candidates.firstOrNull { directory ->
            File(directory, "yjs/package.json").isFile &&
                File(directory, "y-protocols/dist/awareness.cjs").isFile &&
                File(directory, "y-protocols/dist/sync.cjs").isFile &&
                File(directory, "@hocuspocus/transformer/package.json").isFile
        }
    }
}
