package dev.ultragit.uploader.data

/** The credential surface [AuthRepository] needs, so a rejected token can be tested for never being stored. */
interface TokenStore {
    fun saveToken(token: String)
    fun token(): String?
    fun hasToken(): Boolean
    fun clear()
    fun saveLogin(login: String)
    fun login(): String?
}
