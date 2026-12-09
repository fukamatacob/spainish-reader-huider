import java.nio.file.Files
import java.nio.file.LinkOption
import java.security.MessageDigest
import java.util.HexFormat

plugins {
    id("com.android.application") version "9.4.1" apply false
    id("com.android.library") version "9.4.1" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.20" apply false
}

// The selected resource contract is versioned with the source that consumes it.
val resourceVersion = "build-resources-v1"
val coreAssets = "core/src/main/assets"
val anchoredAssets = "app/src/lcAnchoredExperimental/assets"
val anchoredJni = "app/src/lcAnchoredExperimental/jniLibs"
val requestedRoot = providers.gradleProperty("readerBuildResources")
    .orElse(providers.environmentVariable("READER_BUILD_RESOURCES")).orNull
val sharedRoot = requestedRoot?.let { File(it) }
val lock = file("$resourceVersion.sha256").readLines().associate { line ->
    val (hash, path) = line.split("  ", limit = 2)
    path to hash
}
val resourceDirectories = listOf(coreAssets, anchoredAssets, anchoredJni)

fun resourceError(message: String): Nothing = throw GradleException(
    "Reader Huider $resourceVersion: $message " +
        "Set READER_BUILD_RESOURCES or -PreaderBuildResources to the absolute path of the approved resource set. " +
        "See docs/DEVELOPMENT_WORKFLOW.md."
)

fun sha256(input: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    input.inputStream().buffered().use { stream ->
        val buffer = ByteArray(64 * 1024)
        var count = stream.read(buffer)
        while (count != -1) {
            digest.update(buffer, 0, count)
            count = stream.read(buffer)
        }
    }
    return HexFormat.of().formatHex(digest.digest())
}

if (sharedRoot != null && (!sharedRoot.isAbsolute || !sharedRoot.isDirectory)) {
    resourceError("Shared directory is missing or is not an absolute path: '$requestedRoot'.")
}

resourceDirectories.forEach { directory ->
    val expected = lock.filterKeys { it.startsWith("$directory/") }
    val root = sharedRoot ?: projectDir
    if (sharedRoot != null) {
        expected.keys.filter { it.startsWith("$coreAssets/") }.forEach { path ->
            val oldInput = file(path).toPath()
            if (Files.exists(oldInput, LinkOption.NOFOLLOW_LINKS)) {
                resourceError("Remove the old checkout-local asset or symlink '$path' before using shared resources.")
            }
        }
        val unexpected = root.resolve(directory).walkTopDown()
            .filter { it.isFile }
            .map { it.relativeTo(root).invariantSeparatorsPath }
            .filter { it !in expected }
            .toList()
        if (unexpected.isNotEmpty()) resourceError("Unexpected files in '$directory': ${unexpected.joinToString()}.")
    }
    expected.forEach { (path, hash) ->
        val input = root.resolve(path)
        if (!input.isFile || !input.canRead()) resourceError("Missing or unreadable '$path' under '$root'.")
        if (sharedRoot != null) {
            if (!input.canonicalFile.toPath().startsWith(sharedRoot.canonicalFile.toPath())) {
                resourceError("'$path' points outside the shared resource set.")
            }
            if (sha256(input) != hash) resourceError("Incompatible SHA-256 for '$path'. Expected $hash.")
        }
    }
}

extra["readerBuildResourcesRoot"] = (sharedRoot ?: projectDir).absolutePath
