package dev.ultragit.uploader.core

/** Extension based classification: no content sniffing, so a pick costs nothing. */
object FileKinds {

    private val ZIP_FAMILY = setOf("zip", "apk", "xapk", "apks", "aab", "jar", "aar", "obb", "epub", "docx", "xlsx", "pptx")
    private val ARCHIVES = ZIP_FAMILY + setOf("7z", "rar", "tar", "gz", "tgz", "bz2", "xz", "zst", "iso", "img")

    fun extension(name: String): String = name.substringAfterLast('.', "").lowercase()

    /** Formats [ArchiveExtractor] can actually open. */
    fun isZip(name: String): Boolean = extension(name) in ZIP_FAMILY

    fun isArchive(name: String): Boolean = extension(name) in ARCHIVES
}
