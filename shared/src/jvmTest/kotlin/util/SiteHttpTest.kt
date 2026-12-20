package util

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SiteHttpTest {
    @Test fun servicesShareOnlyThePoolAndKeepSeparatePolicies() {
        val writes = SiteHttp.builder().followRedirects(false).retryOnConnectionFailure(false)
            .addInterceptor { error("must not leak into other clients") }.build()
        val reads = SiteHttp.builder().build()
        assertSame(writes.connectionPool, reads.connectionPool)
        assertNotSame(writes.dispatcher, reads.dispatcher)
        assertFalse(writes.followRedirects)
        assertTrue(reads.followRedirects)
        assertTrue(reads.retryOnConnectionFailure)
        assertTrue(reads.interceptors.isEmpty())
    }
}
