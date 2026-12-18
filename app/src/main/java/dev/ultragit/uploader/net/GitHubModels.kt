package dev.ultragit.uploader.net

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class GhUser(
    val login: String = "",
    val id: Long = 0,
    val name: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
    val type: String? = null
)

@Serializable
data class GhRepo(
    val id: Long = 0,
    val name: String = "",
    @SerialName("full_name") val fullName: String = "",
    val private: Boolean = false,
    @SerialName("default_branch") val defaultBranch: String = "main",
    val owner: GhUser? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("pushed_at") val pushedAt: String? = null,
    val description: String? = null,
    val permissions: GhPermissions? = null
) {
    val canPush: Boolean get() = permissions?.push != false
}

@Serializable
data class GhPermissions(val admin: Boolean = false, val push: Boolean = false, val pull: Boolean = false)

@Serializable
data class GhBranch(val name: String = "", val commit: GhCommitRef = GhCommitRef())

@Serializable
data class GhCommitRef(val sha: String = "")

@Serializable
data class GhRef(val ref: String = "", @SerialName("object") val target: GhRefObject = GhRefObject())

@Serializable
data class GhRefObject(val sha: String = "", val type: String = "")

@Serializable
data class GhCommit(
    val sha: String = "",
    val message: String? = null,
    val tree: GhRefObject? = null,
    val parents: List<GhRefObject> = emptyList()
)

@Serializable
data class GhTree(val sha: String = "")

@Serializable
data class GhBlob(val sha: String = "", val size: Long = 0)

/** A recursive tree: every blob under a ref in one response. `sha` is the root tree's own id. */
@Serializable
data class GhTreeListing(
    val sha: String = "",
    val tree: List<GhTreeEntry> = emptyList(),
    val truncated: Boolean = false
)

@Serializable
data class GhAsset(
    val id: Long = 0,
    val name: String = "",
    val size: Long = 0,
    val state: String? = null,
    val digest: String? = null,
    /** API URL that works for private repositories when sent with an octet-stream Accept header. */
    val url: String? = null,
    @SerialName("browser_download_url") val downloadUrl: String? = null,
    @SerialName("content_type") val contentType: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("download_count") val downloadCount: Int = 0
)

@Serializable
data class GhRelease(
    val id: Long = 0,
    @SerialName("tag_name") val tagName: String = "",
    val name: String? = null,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("html_url") val htmlUrl: String? = null,
    @SerialName("upload_url") val uploadUrl: String? = null,
    val assets: List<GhAsset> = emptyList(),
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("published_at") val publishedAt: String? = null,
    @SerialName("target_commitish") val targetCommitish: String? = null
)

@Serializable
data class GhRateResource(val limit: Int = 0, val remaining: Int = 0, val reset: Long = 0, val used: Int = 0)

@Serializable
data class GhRateLimit(val resources: Map<String, GhRateResource> = emptyMap())

@Serializable
data class GhErrorBody(val message: String? = null, @SerialName("documentation_url") val docs: String? = null)

@Serializable
data class GhCreatedFile(val content: GhCreatedContent? = null, val commit: GhCommit? = null)

@Serializable
data class GhContent(val sha: String = "", val path: String = "", val size: Long = 0, val type: String? = null)

/** One row of a repository directory, as the Contents API returns it. */
@Serializable
data class GhContentEntry(
    val name: String = "",
    val path: String = "",
    val sha: String = "",
    val size: Long = 0,
    val type: String? = null,
    @SerialName("download_url") val downloadUrl: String? = null
) {
    val isDirectory: Boolean get() = type == "dir"
}

@Serializable
data class GhFileBody(val sha: String = "", val content: String? = null, val encoding: String? = null)

@Serializable
data class GhCreatedContent(val sha: String = "", val path: String = "", val size: Long = 0)

// ---- Git LFS ----

@Serializable
data class LfsObjectRef(val oid: String, val size: Long)

@Serializable
data class LfsBatchRequest(
    val operation: String = "upload",
    val transfers: List<String> = listOf("basic"),
    val objects: List<LfsObjectRef>
)

@Serializable
data class LfsAction(val href: String = "", val header: Map<String, String> = emptyMap(), val expires_in: Long = 0)

@Serializable
data class LfsObjectResponse(
    val oid: String = "",
    val size: Long = 0,
    val actions: Map<String, LfsAction> = emptyMap(),
    val error: LfsError? = null
)

@Serializable
data class LfsError(val code: Int = 0, val message: String = "")

@Serializable
data class LfsBatchResponse(val transfer: String = "basic", val objects: List<LfsObjectResponse> = emptyList())

// ---- OAuth device flow ----

@Serializable
data class DeviceCodeResponse(
    @SerialName("device_code") val deviceCode: String = "",
    @SerialName("user_code") val userCode: String = "",
    @SerialName("verification_uri") val verificationUri: String = "https://github.com/login/device",
    /** Opens the approval page with the code already filled in, so nothing has to be typed. */
    @SerialName("verification_uri_complete") val verificationUriComplete: String = "",
    @SerialName("expires_in") val expiresIn: Int = 900,
    val interval: Int = 5
)

@Serializable
data class AccessTokenResponse(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("token_type") val tokenType: String? = null,
    val scope: String? = null,
    val error: String? = null,
    @SerialName("error_description") val errorDescription: String? = null
)
