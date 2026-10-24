package com.ernestnguyen.cmcu.edux.data.net

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * Asks DNS-over-HTTPS when the phone's resolver can't find a host.
 *
 * edu.vn doesn't serve a valid DNSSEC proof that cmcu.edu.vn is unsigned, so validating resolvers
 * (Google, Cloudflare, AdGuard, the campus Wi-Fi's) answer SERVFAIL for the EduX hosts. Asking with
 * checking disabled (`cd=1`) still gets the records; TLS verifies the server either way.
 */
class FallbackDns(private val json: Json) : Dns {
    // IP literals, so reaching them never needs DNS.
    private val resolvers = listOf(
        "https://1.1.1.1/dns-query".toHttpUrl(),
        "https://8.8.8.8/resolve".toHttpUrl(),
    )

    private val client = OkHttpClient.Builder()
        .callTimeout(5, TimeUnit.SECONDS)
        .build()

    override fun lookup(hostname: String): List<InetAddress> = try {
        Dns.SYSTEM.lookup(hostname)
    } catch (e: UnknownHostException) {
        resolvers.firstNotNullOfOrNull { resolver ->
            runCatching { query(resolver, hostname) }.getOrNull()?.takeIf { it.isNotEmpty() }
        } ?: throw e
    }

    private fun query(resolver: HttpUrl, hostname: String): List<InetAddress> {
        val url = resolver.newBuilder()
            .addQueryParameter("name", hostname)
            .addQueryParameter("type", "A")
            .addQueryParameter("cd", "1")
            .build()
        val request = Request.Builder().url(url).header("Accept", "application/dns-json").build()
        val body = client.newCall(request).execute().use { if (it.isSuccessful) it.body?.string() else null }
            ?: return emptyList()
        val answers = (json.parseToJsonElement(body) as JsonObject)["Answer"] as? JsonArray ?: return emptyList()
        // The answer chain includes CNAMEs; only the A records (type 1) hold addresses.
        return answers.filterIsInstance<JsonObject>()
            .filter { (it["type"] as? JsonPrimitive)?.intOrNull == 1 }
            .mapNotNull { (it["data"] as? JsonPrimitive)?.content }
            .map { InetAddress.getByName(it) }
    }
}
