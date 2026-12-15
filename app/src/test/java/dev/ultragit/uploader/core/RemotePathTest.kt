package dev.ultragit.uploader.core

import org.junit.Assert.assertEquals
import org.junit.Test

class RemotePathTest {

    @Test
    fun `an empty field means the repository root`() {
        assertEquals("archive.zip", RemotePath.file("", "archive.zip"))
        assertEquals("archive.zip", RemotePath.file("   ", "archive.zip"))
        assertEquals("archive.zip", RemotePath.file("/", "archive.zip"))
    }

    @Test
    fun `a trailing slash means a folder`() {
        assertEquals("dist/archive.zip", RemotePath.file("dist/", "archive.zip"))
        assertEquals("dist/archive.zip", RemotePath.file("/dist//", "archive.zip"))
        assertEquals("a/b/archive.zip", RemotePath.file("a/b/", "archive.zip"))
    }

    @Test
    fun `a full path is used as written once the noise is gone`() {
        assertEquals("dist/archive.zip", RemotePath.file("dist/archive.zip", "other.zip"))
        assertEquals("a/b/archive.zip", RemotePath.file("a//b/archive.zip", "other.zip"))
        assertEquals("a/b/archive.zip/other.zip", RemotePath.file("/a/b/archive.zip/", "other.zip"))
    }

    @Test
    fun `dot segments cannot escape the folder`() {
        assertEquals("dist/archive.zip", RemotePath.file("../../dist/archive.zip", "other.zip"))
        assertEquals("dist/archive.zip", RemotePath.file("./dist/./archive.zip", "other.zip"))
    }

    @Test
    fun `the unpacked folder falls back to the archive name`() {
        assertEquals("dist", RemotePath.folder("dist/", "bundle.zip"))
        assertEquals("bundle", RemotePath.folder("", "bundle.zip"))
        assertEquals("bundle", RemotePath.folder(" ", "bundle"))
        assertEquals("archive", RemotePath.folder("", ".zip"))
    }
}
