package dev.ultragit.uploader.net

import dev.ultragit.uploader.core.ChunkPlanner
import dev.ultragit.uploader.core.Destination
import dev.ultragit.uploader.core.FileHasher
import dev.ultragit.uploader.core.FileRandomAccessSource
import dev.ultragit.uploader.core.Hashing
import dev.ultragit.uploader.core.ManifestPart
import dev.ultragit.uploader.core.Reassembler
import dev.ultragit.uploader.core.SpeedLimiter
import dev.ultragit.uploader.core.StrategySelector
import dev.ultragit.uploader.core.UploadManifest
import dev.ultragit.uploader.core.UploadStrategy
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.util.Random
import java.util.concurrent.TimeUnit

/**
 * End-to-end check against the real GitHub API. Disabled unless explicitly enabled:
 *
 * ```
 * ULTRAGIT_LIVE_TESTS=1 GITHUB_TOKEN=... ULTRAGIT_TEST_REPO=owner/repo \
 *   gradle :app:testDebugUnitTest --tests '*GitHubLiveTest*'
 * ```
 *
 * `ULTRAGIT_LIVE_BYTES` and `ULTRAGIT_LIVE_PART` change the payload and the part size, so the same
 * test can prove a file above GitHub's 100 MiB single-file limit:
 *
 * ```
 * ULTRAGIT_LIVE_BYTES=230686720 ULTRAGIT_LIVE_PART=104857600 ...
 * ```
 *
 * The test creates a throw-away release, uploads a multi-part payload, downloads it again and
 * reassembles it byte-for-byte, then deletes the release.
 */
class GitHubLiveTest {

    private val token: String? = System.getenv("GITHUB_TOKEN")
    private val slug: String? = System.getenv("ULTRAGIT_TEST_REPO")
    private val enabled: Boolean = System.getenv("ULTRAGIT_LIVE_TESTS") == "1"
    private val size: Long = System.getenv("ULTRAGIT_LIVE_BYTES")?.toLongOrNull() ?: (12L * 1024 * 1024)
    private val chunk: Long = System.getenv("ULTRAGIT_LIVE_PART")?.toLongOrNull() ?: (8L * 1024 * 1024)

    @Before
    fun requireEnvironment() {
        assumeTrue("live tests are opt-in", enabled)
        assumeTrue("GITHUB_TOKEN is required", !token.isNullOrBlank())
        assumeTrue("ULTRAGIT_TEST_REPO is required", !slug.isNullOrBlank())
    }

    @Test
    fun `uploads a split file to a release and restores the original file`() = runBlocking {
        val (owner, repo) = slug!!.split("/")
        val http = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.MINUTES)
            .readTimeout(10, TimeUnit.MINUTES)
            .build()
        val api = GitHubApi(ApiConfig(), { token }, http, SpeedLimiter(0))

        val repoInfo = api.getRepo(owner, repo)
        val original = File.createTempFile("ultragit-live", ".bin").apply { deleteOnExit() }
        val random = Random(42)
        FileOutputStream(original).use { out ->
            val buffer = ByteArray(256 * 1024)
            var remaining = size
            while (remaining > 0) {
                random.nextBytes(buffer)
                val n = minOf(remaining, buffer.size.toLong()).toInt()
                out.write(buffer, 0, n)
                remaining -= n
            }
        }

        val plan = StrategySelector.withNames(
            StrategySelector.select(size, UploadStrategy.CHUNKED_RELEASE, releaseRequested = true, manualPartSize = chunk),
            "live-test.bin"
        )
        assertEquals(((size + chunk - 1) / chunk).toInt(), plan.parts.size)

        val source = FileRandomAccessSource(original)
        val hash = FileHasher.hashParts(source, plan.parts)
        val tag = "ultragit-live-${System.currentTimeMillis()}"
        val release = api.createRelease(
            owner = owner,
            repo = repo,
            tag = tag,
            name = tag,
            body = "Automated UltraGit Uploader verification run",
            target = repoInfo.defaultBranch
        )

        try {
            hash.parts.forEach { part ->
                val asset = api.uploadReleaseAsset(
                    owner = owner,
                    repo = repo,
                    releaseId = release.id,
                    name = part.name,
                    length = part.size,
                    openStream = { source.openStream(part.offset, part.size) },
                    label = part.name
                )
                assertEquals(part.size, asset.size)
                if (asset.digest != null) assertEquals("sha256:${part.sha256}", asset.digest)
            }

            val manifest = UploadManifest.build(
                originalName = "live-test.bin",
                hash = hash,
                strategy = UploadStrategy.CHUNKED_RELEASE,
                destination = Destination(owner, repo, repoInfo.defaultBranch, tag, "live-test.bin"),
                toolVersion = "live-test"
            )
            val manifestBytes = UploadManifest.encode(manifest).toByteArray()
            val manifestName = UploadManifest.manifestAssetName("live-test.bin")
            api.uploadReleaseAsset(
                owner = owner,
                repo = repo,
                releaseId = release.id,
                name = manifestName,
                length = manifestBytes.size.toLong(),
                openStream = { manifestBytes.inputStream() }
            )

            val assets = api.listAssets(owner, repo, release.id)
            assertEquals(plan.parts.size + 1, assets.size)

            // Restoring starts from this file, so prove it survives the round trip unchanged: the
            // bytes come back from GitHub, not from the string this process built.
            val manifestAsset = assets.first { it.name == manifestName }
            val manifestUrl = manifestAsset.url ?: manifestAsset.downloadUrl ?: error("no download url")
            val fetched = java.io.ByteArrayOutputStream().also { out -> api.downloadTo(manifestUrl, 0, out) }
            val parsed = UploadManifest.decode(fetched.toString(Charsets.UTF_8.name()))
            assertEquals(manifestBytes.size.toLong(), fetched.size().toLong())
            assertEquals("live-test.bin", parsed.originalName)
            assertEquals(hash.fileSha256, parsed.sha256)
            assertEquals(original.length(), parsed.size)
            assertEquals(plan.parts.size, parsed.partCount)
            assertEquals(hash.parts.map { it.sha256 }, parsed.parts.map { it.sha256 })
            assertEquals(hash.parts.map { it.name }, parsed.parts.map { it.name })
            assertTrue("manifest must validate: ${parsed.validate()}", parsed.validate().isEmpty())

            val workDir = File(original.parentFile, "ultragit-restore-${release.id}").apply { mkdirs() }
            try {
                val downloaded = hash.parts.map { part ->
                    val asset = assets.first { it.name == part.name }
                    val url = asset.url ?: asset.downloadUrl ?: error("no download url")
                    val dest = File(workDir, part.name)
                    FileOutputStream(dest).use { out -> api.downloadTo(url, 0, out) }
                    assertEquals(part.size, dest.length())
                    assertEquals(part.sha256, Hashing.sha256(dest))
                    ManifestPart(part.index, part.name, part.size, part.sha256!!) to dest
                }

                val restored = File(workDir, "restored.bin")
                val result = Reassembler.reassemble(downloaded, restored, hash.fileSha256)
                assertTrue("reassembly must verify", result.verified)
                assertEquals(hash.fileSha256, Hashing.sha256(restored))
                assertEquals(original.length(), restored.length())
                assertTrue("restored bytes differ from the original", sameBytes(original, restored))
            } finally {
                workDir.deleteRecursively()
            }
        } finally {
            runCatching { api.deleteRelease(owner, repo, release.id) }
            original.delete()
        }
    }

    /** Compares two files without loading either of them into memory. */
    private fun sameBytes(a: File, b: File): Boolean {
        if (a.length() != b.length()) return false
        a.inputStream().buffered().use { left ->
            b.inputStream().buffered().use { right ->
                val x = ByteArray(1 shl 16)
                val y = ByteArray(1 shl 16)
                while (true) {
                    val read = left.readNBytes(x, 0, x.size)
                    if (read == 0) return right.readNBytes(y, 0, 1) == 0
                    if (right.readNBytes(y, 0, read) != read) return false
                    if (!x.copyOf(read).contentEquals(y.copyOf(read))) return false
                }
            }
        }
    }
}
