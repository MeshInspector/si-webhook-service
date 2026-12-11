package io.smileinspector.webhookservice.webhook

import io.micronaut.context.annotation.Property
import jakarta.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.URISyntaxException
import java.net.UnknownHostException

const val MAX_WEBHOOK_URL_LENGTH = 2048
private const val HTTPS_PORT = 443

@Singleton
open class HostResolver {
    open fun resolve(host: String): List<InetAddress> = InetAddress.getAllByName(host).toList()
}

@Singleton
open class WebhookUrlValidator(
    @Property(name = "webhooks.blocked-domains") blockedDomains: List<String>,
    private val hostResolver: HostResolver,
) {

    private val blockedDomains = blockedDomains.map(::normalizeHost)

    open suspend fun validate(raw: String): String {
        val url = raw.trim()
        require(url.length <= MAX_WEBHOOK_URL_LENGTH) { "URL must be at most $MAX_WEBHOOK_URL_LENGTH characters" }
        val uri = try {
            URI(url)
        } catch (_: URISyntaxException) {
            throw IllegalArgumentException("URL is not valid")
        }
        require(uri.scheme.equals("https", ignoreCase = true)) { "URL must start with https://" }
        require(!uri.host.isNullOrBlank()) { "URL must contain a host" }
        require(uri.rawUserInfo == null) { "URL must not contain credentials" }
        require(uri.port == -1 || uri.port == HTTPS_PORT) { "URL must use the default HTTPS port" }
        require(uri.rawFragment == null) { "URL must not contain a fragment" }

        val host = normalizeHost(uri.host)
        require(isDomainName(host)) { "URL host must be a domain name" }
        require(blockedDomains.none { host == it || host.endsWith(".$it") }) { "URL host is not allowed" }
        require(resolve(host).none { it.isNonPublic() }) { "URL host must resolve to a public address" }
        return url
    }

    private suspend fun resolve(host: String): List<InetAddress> = withContext(Dispatchers.IO) {
        try {
            hostResolver.resolve(host)
        } catch (_: UnknownHostException) {
            throw IllegalArgumentException("URL host cannot be resolved")
        }
    }

    private fun normalizeHost(host: String): String = host.lowercase().trimEnd('.')

    private fun isDomainName(host: String): Boolean =
        !host.startsWith("[") && '.' in host && host.substringAfterLast('.').any(Char::isLetter)

    private fun InetAddress.isNonPublic(): Boolean =
        isAnyLocalAddress || isLoopbackAddress || isLinkLocalAddress || isSiteLocalAddress ||
            isMulticastAddress || isCarrierGradeNat() || isUniqueLocal()

    // 100.64.0.0/10 (RFC 6598, carrier-grade NAT). Not public, but InetAddress.isSiteLocalAddress
    // only covers the RFC 1918 ranges, and AWS uses this range internally (e.g. EKS pod networking).
    private fun InetAddress.isCarrierGradeNat(): Boolean =
        this is Inet4Address && (address[0].toInt() and 0xFF) == 100 && (address[1].toInt() and 0xC0) == 64

    // fc00::/7 (RFC 4193, IPv6 unique local addresses): the IPv6 counterpart of 10.0.0.0/8 and friends.
    // InetAddress.isSiteLocalAddress only matches the deprecated fec0::/10, so it misses these.
    private fun InetAddress.isUniqueLocal(): Boolean =
        this is Inet6Address && (address[0].toInt() and 0xFE) == 0xFC
}
