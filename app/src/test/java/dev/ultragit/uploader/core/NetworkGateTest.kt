package dev.ultragit.uploader.core

import dev.ultragit.uploader.net.GitHubException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class NetworkGateTest {

    @Test
    fun `a dropped connection is worth waiting for`() {
        assertTrue(NetworkGate.isConnectivityError(UnknownHostException("api.github.com")))
        assertTrue(NetworkGate.isConnectivityError(ConnectException("refused")))
        assertTrue(NetworkGate.isConnectivityError(SocketTimeoutException("read timed out")))
        assertTrue(NetworkGate.isConnectivityError(SocketException("reset")))
        assertTrue(NetworkGate.isConnectivityError(SSLHandshakeException("handshake")))
    }

    @Test
    fun `the retry wrapper does not hide the cause`() {
        val wrapped = RetryExhaustedException("Unable to resolve host", UnknownHostException("api.github.com"))
        assertTrue(NetworkGate.isConnectivityError(wrapped))
        val answered = RetryExhaustedException("403", GitHubException(403, "Forbidden", ""))
        assertFalse(NetworkGate.isConnectivityError(answered))
    }

    @Test
    fun `an answer from GitHub is not a connection problem`() {
        assertFalse(NetworkGate.isConnectivityError(GitHubException(403, "Forbidden", "")))
        assertFalse(NetworkGate.isConnectivityError(GitHubException(422, "Unprocessable", "")))
        assertFalse(NetworkGate.isConnectivityError(IOException("checksum mismatch")))
        assertFalse(NetworkGate.isConnectivityError(LocalizedException("no push access")))
        assertFalse(NetworkGate.isConnectivityError(null))
    }
}
