package com.disastermesh.a.channel

import com.disastermesh.a.crypto.CryptoPrimitives

/**
 * Derives a channel's symmetric key from its name/passphrase alone — there's
 * no central directory to manage membership any other way.
 */
object ChannelKeyDerivation {
    private val SALT = "disastermesh-channel-v1".toByteArray()

    fun deriveKey(channelName: String): ByteArray =
        CryptoPrimitives.hkdfSha256(
            ikm = channelName.toByteArray(Charsets.UTF_8),
            salt = SALT,
            info = ByteArray(0),
            outputLen = 32,
        )
}
