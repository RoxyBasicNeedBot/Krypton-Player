// Static GPU DoS, ZIP-slip, and URL guards modeled after Mochy Music v10.6.7 (079c5e5d), GPL-3.0:
// https://github.com/realidkroo/Mochy-Music
package dev.roxy.kryptonplayer.core.data.modules

import java.io.File
import java.net.InetAddress
import java.net.URI
import kotlin.math.abs

/**
 * Validates module AGSL/SkSL shaders before Skia/RuntimeShader or GLES compilation.
 * Blocks unbounded loops, huge iteration bounds, excessive texture taps, and directives.
 */
object ShaderSecurityGuard {
    const val MAX_SHADER_BYTES = 64 * 1024
    const val MAX_LOOPS = 6
    const val MAX_LOOP_ITERATIONS = 128
    const val MAX_EVAL_CALLS = 32

    private val blockComment = Regex("""/\*[\s\S]*?\*/""")
    private val lineComment = Regex("""//[^\n]*""")
    private val forbiddenDirective = Regex(
        """^\s*#\s*(include|pragma|extension|version)\b""",
        setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE),
    )
    private val unboundedLoop = Regex("""\b(while|do)\s*[\(\{]""")
    private val forHeader = Regex("""\bfor\s*\(([^;]*);([^;]*);([^\)]*)\)""")
    private val numericLiteral = Regex("""-?\d+""")
    private val evalCall = Regex("""\.\s*eval\s*\(""")

    /** Returns null when safe, or a short reason explaining why the shader was refused. */
    fun validate(source: String): String? {
        if (source.isBlank()) return "Shader is empty"
        if (source.toByteArray(Charsets.UTF_8).size > MAX_SHADER_BYTES) {
            return "Shader exceeds ${MAX_SHADER_BYTES / 1024} KB limit"
        }
        if (source.any { (it.code < 0x20 && it != '\n' && it != '\r' && it != '\t') || it.code == 0x7F }) {
            return "Shader contains illegal control characters"
        }
        val stripped = source.replace(blockComment, " ").replace(lineComment, " ")
        if (forbiddenDirective.containsMatchIn(stripped)) {
            return "Preprocessor directives (#include/#pragma/#version) are not allowed"
        }
        if (unboundedLoop.containsMatchIn(stripped)) {
            return "Unbounded while/do loops are not allowed in module shaders"
        }
        val loops = forHeader.findAll(stripped).toList()
        if (loops.size > MAX_LOOPS) {
            return "Too many loops in module shader (max $MAX_LOOPS)"
        }
        for (match in loops) {
            val cond = match.groupValues[2].trim()
            if (cond.isEmpty()) return "Unbounded for loop is not allowed in module shaders"
            val bounds = numericLiteral.findAll(cond).mapNotNull { it.value.toIntOrNull() }.toList()
            if (bounds.any { abs(it) > MAX_LOOP_ITERATIONS }) {
                return "For-loop bound exceeds sandbox limit ($MAX_LOOP_ITERATIONS)"
            }
        }
        val evals = evalCall.findAll(stripped).count()
        if (evals > MAX_EVAL_CALLS) {
            return "Too many texture .eval() calls (max $MAX_EVAL_CALLS)"
        }
        return null
    }
}

/**
 * Ensures imported module ZIP packs cannot traverse directories, unpack huge payloads,
 * or sneak executable code (.dex, .apk, .so, .jar, .js) into Krypton's app storage.
 */
object ModuleZipGuard {
    const val MAX_ZIP_ENTRIES = 256
    const val MAX_ENTRY_BYTES = 6L * 1024L * 1024L
    const val MAX_TOTAL_BYTES = 24L * 1024L * 1024L
    const val MAX_ZIP_BOMB_RATIO = 100L
    const val MIN_ZIP_BOMB_CHECK_BYTES = 1L * 1024L * 1024L

    private val forbiddenExtensions = setOf(
        "dex", "apk", "aab", "aar", "so", "jar", "class",
        "js", "mjs", "cjs", "wasm", "sh", "bat", "cmd", "ps1", "exe", "dll",
    )

    /** Benign archive metadata entries silently ignored when scanning module ZIPs. */
    fun shouldSkipEntryName(rawName: String): Boolean {
        val name = rawName.replace('\\', '/').trimStart('/')
        if (name.isEmpty()) return true
        val segments = name.split('/')
        if (segments.any { it.equals("__MACOSX", ignoreCase = true) }) return true
        val fileName = segments.lastOrNull().orEmpty()
        if (fileName.equals(".DS_Store", ignoreCase = true) || fileName.equals("Thumbs.db", ignoreCase = true)) {
            return true
        }
        return false
    }

    /** Path traversal / OS-invalid character check (independent of executable extension check). */
    fun isSafePath(rawName: String): Boolean {
        val name = rawName.replace('\\', '/').trim()
        if (name.isEmpty() || name.startsWith("/") || name.contains(":")) return false
        if (name.contains('\u0000')) return false
        val segments = name.split('/')
        if (segments.any { it == ".." }) return false
        val fileName = segments.lastOrNull().orEmpty()
        return fileName.isNotEmpty()
    }

    /** Full safety check used when extracting module content entries. */
    fun isSafeEntryName(rawName: String): Boolean {
        if (!isSafePath(rawName)) return false
        if (shouldSkipEntryName(rawName)) return false
        val name = rawName.replace('\\', '/').trim()
        val fileName = name.substringAfterLast('/')
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext in forbiddenExtensions) return false
        return true
    }

    fun isSuspiciousCompressionRatio(compressedSize: Long, uncompressedSize: Long): Boolean {
        if (uncompressedSize < MIN_ZIP_BOMB_CHECK_BYTES || compressedSize <= 0L) return false
        return (uncompressedSize / compressedSize) > MAX_ZIP_BOMB_RATIO
    }

    fun resolveSafeChild(rootDir: File, relativePath: String): File? {
        if (!isSafeEntryName(relativePath)) return null
        val rootCanonical = runCatching { rootDir.canonicalPath }.getOrNull() ?: return null
        val candidate = File(rootDir, relativePath.replace('\\', '/'))
        val candidateCanonical = runCatching { candidate.canonicalPath }.getOrNull() ?: return null
        return if (candidateCanonical.startsWith(rootCanonical + File.separator)) candidate else null
    }

    fun sanitizeId(raw: String): String {
        val cleaned = raw.trim().lowercase()
            .replace(Regex("[^a-z0-9._-]"), "_")
            .trim('_', '.', '-')
            .take(48)
        return cleaned.ifBlank { "module_${System.currentTimeMillis()}" }
    }
}

/**
 * Blocks insecure schemes and local/private network targets when fetching remote module packs.
 */
object ModuleUrlGuard {
    const val MAX_MANIFEST_BYTES = 512L * 1024L

    fun isSafeHttpsUrl(raw: String, resolveDns: Boolean = false): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "https") return false
        val host = uri.host?.lowercase()?.trim() ?: return false
        if (host.isBlank() || host == "localhost" || host.endsWith(".local")) return false
        return !isPrivateOrLoopbackHost(host, resolveDns)
    }

    private fun isPrivateOrLoopbackHost(host: String, resolveDns: Boolean): Boolean {
        // Reject dotted, decimal, hex, or octal IPv4 literals as well as IPv6 literals.
        val isIpv4Like = host.matches(Regex("""[\d.a-fA-FxX]+""")) &&
            (host.all { it.isDigit() } || host.startsWith("0x") || host.matches(Regex("""\d+(\.\d+){1,3}""")))
        val isIpv6Literal = host.contains(':')
        if (!isIpv4Like && !isIpv6Literal && !resolveDns) return false
        return runCatching {
            val addrs = InetAddress.getAllByName(host)
            addrs.isEmpty() || addrs.any { addr ->
                addr.isLoopbackAddress ||
                    addr.isSiteLocalAddress ||
                    addr.isLinkLocalAddress ||
                    addr.isAnyLocalAddress ||
                    addr.isMulticastAddress
            }
        }.getOrDefault(true)
    }
}
