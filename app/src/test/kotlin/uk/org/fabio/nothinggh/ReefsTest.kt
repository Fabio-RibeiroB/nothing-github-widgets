package uk.org.fabio.nothinggh

import org.junit.Assert.assertEquals
import org.junit.Test

class ReefsTest {
    private fun receipt(bucket: VoyagerBucket) = VoyagerReceipt(1, "pr", "", bucket, null, "why", 1, 1)

    @Test fun onlyViolationsCountAsReefsHit() {
        val status = VoyagerStatus(
            "o/r", "goal", 0L, 40, VoyagerWind.CALM, 1, 2, 2,
            VoyagerBucket.entries.map { receipt(it) },
        )
        assertEquals(1, status.reefsHit)
    }
}
