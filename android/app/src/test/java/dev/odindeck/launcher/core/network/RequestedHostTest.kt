package dev.odindeck.launcher.core.network

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import javax.net.ssl.SSLSocket

class RequestedHostTest {
    private val address =
        mockk<InetAddress> {
            every { hostName } returns "gaming-pc.fritz.box"
            every { hostAddress } returns "192.168.1.20"
        }

    @Test
    fun `a PC at home stays trusted when the router has a name for it`() {
        val socket =
            mockk<SSLSocket> {
                every { handshakeSession.peerHost } returns "192.168.1.20"
                every { inetAddress } returns address
            }
        assertTrue(TlsHelper.shouldTrustSelfSignedPeer(TlsHelper.requestedHost(socket)))
        verify(exactly = 0) { address.hostName }
    }

    @Test
    fun `an internet name that leads to a home address is not trusted`() {
        val socket =
            mockk<SSLSocket> {
                every { handshakeSession.peerHost } returns "example.com"
                every { inetAddress } returns address
            }
        assertFalse(TlsHelper.shouldTrustSelfSignedPeer(TlsHelper.requestedHost(socket)))
    }

    @Test
    fun `without a session the address counts, not a name for it`() {
        val socket =
            mockk<SSLSocket> {
                every { handshakeSession } returns null
                every { inetAddress } returns address
            }
        assertEquals("192.168.1.20", TlsHelper.requestedHost(socket))
    }
}
