package com.brukb.zerotier.proxy

import com.brukb.zerotier.proxy.http.isChunkedRequest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChunkedRequestTest {
    @Test
    fun `chunked transfer encoding is detected`() {
        assertTrue(
            isChunkedRequest(
                listOf("Host: example.com", "Transfer-Encoding: chunked"),
            ),
        )
    }

    @Test
    fun `case insensitive header and value`() {
        assertTrue(
            isChunkedRequest(
                listOf("transfer-encoding: Chunked"),
            ),
        )
    }

    @Test
    fun `chunked among multiple codings is detected`() {
        assertTrue(
            isChunkedRequest(
                listOf("Transfer-Encoding: gzip, chunked"),
            ),
        )
    }

    @Test
    fun `content length body is not chunked`() {
        assertFalse(
            isChunkedRequest(
                listOf("Host: example.com", "Content-Length: 42"),
            ),
        )
    }

    @Test
    fun `unrelated header mentioning chunked is ignored`() {
        assertFalse(
            isChunkedRequest(
                listOf("X-Transfer-Encoding: chunked"),
            ),
        )
    }

    @Test
    fun `empty headers are not chunked`() {
        assertFalse(isChunkedRequest(emptyList()))
    }
}
