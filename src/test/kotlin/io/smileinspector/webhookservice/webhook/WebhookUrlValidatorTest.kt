package io.smileinspector.webhookservice.webhook

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import java.net.InetAddress
import java.net.UnknownHostException

class WebhookUrlValidatorTest : StringSpec({

    val resolver = mockk<HostResolver>()
    val validator = WebhookUrlValidator(listOf("smileinspector.io", "localhost", "internal"), resolver)

    fun resolvesTo(vararg ips: String) {
        every { resolver.resolve(any()) } returns ips.map { InetAddress.getByName(it) }
    }

    suspend fun rejectionOf(url: String): String? =
        shouldThrow<IllegalArgumentException> { validator.validate(url) }.message

    beforeTest { resolvesTo("93.184.215.14") }

    "accepts a public https url and trims it" {
        validator.validate("  https://hooks.example.com:443/path?x=1  ") shouldBe "https://hooks.example.com:443/path?x=1"
    }

    "rejects malformed and non-https urls" {
        listOf("", "not a url", "https://", "http://example.com", "javascript:alert(1)", "https://exa mple.com")
            .forEach { rejectionOf(it) }
    }

    "rejects credentials, custom ports and fragments" {
        rejectionOf("https://user:pass@example.com/hook") shouldBe "URL must not contain credentials"
        rejectionOf("https://example.com:8443/hook") shouldBe "URL must use the default HTTPS port"
        rejectionOf("https://example.com/hook#x") shouldBe "URL must not contain a fragment"
    }

    "rejects ip literals and single-label hosts" {
        listOf("https://127.0.0.1/hook", "https://8.8.8.8/hook", "https://[::1]/hook", "https://intranet/hook")
            .forEach { rejectionOf(it) shouldBe "URL host must be a domain name" }
    }

    "rejects blocked domains and their subdomains regardless of case and trailing dot" {
        listOf(
            "https://smileinspector.io/hook",
            "https://api.smileinspector.io/hook",
            "https://API.SmileInspector.IO./hook",
            "https://foo.localhost/hook",
            "https://ec2.internal/hook",
        ).forEach { rejectionOf(it) shouldBe "URL host is not allowed" }
    }

    "allows domains that only look like blocked ones" {
        validator.validate("https://notsmileinspector.io/hook")
        validator.validate("https://smileinspector.io.example.com/hook")
    }

    "rejects hosts resolving to non-public addresses" {
        listOf(
            "127.0.0.1", "10.1.2.3", "172.16.0.1", "192.168.1.1", "169.254.169.254",
            "100.64.0.1", "0.0.0.0", "224.0.0.1", "::1", "fe80::1", "fd00::1",
        ).forEach { ip ->
            resolvesTo("93.184.215.14", ip)
            rejectionOf("https://hooks.example.com/hook") shouldBe "URL host must resolve to a public address"
        }
    }

    "rejects hosts that cannot be resolved" {
        every { resolver.resolve(any()) } throws UnknownHostException("nope")

        rejectionOf("https://hooks.example.com/hook") shouldBe "URL host cannot be resolved"
    }
})
