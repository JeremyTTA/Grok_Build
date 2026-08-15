package com.ttaweb.podcatch.data.remote

import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

object Http {

    /** Some hosts serve a different (or no) feed to clients without a real UA. */
    const val USER_AGENT = "Podcatch/1.0 (Android podcast player)"

    fun client(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()
}

fun Request.Builder.withUserAgent(): Request.Builder = header("User-Agent", Http.USER_AGENT)

/**
 * Feed links are handed around with schemes that only exist to trigger "open in a
 * podcast app". They are all plain HTTP(S) underneath.
 */
fun String.normalizeFeedUrl(): String {
    var url = trim()
    if (url.isEmpty()) return url

    for (scheme in listOf("feed://", "pcast://", "podcast://", "itpc://", "itms://")) {
        if (url.startsWith(scheme, ignoreCase = true)) {
            url = "https://" + url.substring(scheme.length)
            break
        }
    }
    // "feed:https://example.com/rss" is also in the wild.
    for (prefix in listOf("feed:", "pcast:", "podcast:", "itpc:")) {
        if (url.startsWith(prefix, ignoreCase = true) && !url.startsWith("$prefix//")) {
            url = url.substring(prefix.length)
            break
        }
    }
    if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
        url = "https://$url"
    }
    return url
}
