package dev.ultragit.uploader.core

import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Tells a dropped connection apart from an answer from GitHub. Only the first kind is worth waiting
 * for: a 403 or a 422 will not fix itself when the phone finds Wi-Fi again.
 */
object NetworkGate {

    fun isConnectivityError(t: Throwable?): Boolean {
        var current: Throwable? = t
        var hops = 0
        while (current != null && hops < 5) {
            when (current) {
                is UnknownHostException, is ConnectException, is SocketTimeoutException -> return true
                // A socket reset mid-body is a dropped connection, a 4xx/5xx body is not.
                is SocketException -> return true
                is SSLException -> return true
                is RetryExhaustedException, is IOException -> Unit
                else -> return false
            }
            current = current.cause
            hops++
        }
        return false
    }
}
