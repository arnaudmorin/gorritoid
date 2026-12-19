package fr.amorin.gorritoid.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZuulStatusTest {
    /** Trimmed from zuul.opendev.org while change 1021494 was in the gate. */
    private val gate = """[{"id": "556da035d3674209a4eea16203dbbe18", "live": true, "item_ahead": "7dbe36cec0b64595b61be9548d11f0c8", "jobs": [{"name": "openstack-tox-pep8", "pipeline": "gate", "result": null, "url": "stream/89c3c1b0936e46a39c73cd16e8d06090?logfile=console.log", "report_url": "https://zuul.opendev.org/t/openstack/build/89c3c1b0936e46a39c73cd16e8d06090", "elapsed_time": 1687, "remaining_time": 279713, "voting": true}, {"name": "openstack-tox-py311", "pipeline": "gate", "result": null, "url": "stream/023796dece4c4f1c808a3d1260da2145?logfile=console.log", "report_url": "https://zuul.opendev.org/t/openstack/build/023796dece4c4f1c808a3d1260da2145", "elapsed_time": 70555, "remaining_time": 609845, "voting": true}, {"name": "openstack-tox-py314", "pipeline": null, "result": null, "url": null, "report_url": null, "elapsed_time": null, "remaining_time": null, "voting": true}, {"name": "openstack-tox-docs", "pipeline": null, "result": null, "url": null, "report_url": null, "elapsed_time": null, "remaining_time": null, "voting": true}, {"name": "build-openstack-releasenotes", "pipeline": "gate", "result": "SUCCESS", "url": "stream/0e7c99eefb3f4b3da603493861662f8d?logfile=console.log", "report_url": "https://zuul.opendev.org/t/openstack/build/0e7c99eefb3f4b3da603493861662f8d", "elapsed_time": 199738, "remaining_time": 0, "voting": true}]}]"""

    @Test
    fun jobsAreQueuedRunningOrDone() {
        val runs = liveRuns(json.decodeFromString(gate), "https://zuul.opendev.org/", "openstack")
        val run = runs.single()
        assertEquals("gate", run.pipeline)
        assertTrue(run.ahead)
        assertEquals(1, run.done)
        assertFalse(run.failing)
        val (pep8, py311, py314) = run.jobs
        assertEquals(LiveState.RUNNING, pep8.state)
        assertEquals(0, pep8.progress)
        assertEquals("https://zuul.opendev.org/t/openstack/stream/89c3c1b0936e46a39c73cd16e8d06090?logfile=console.log", pep8.url)
        assertEquals(10, py311.progress)
        assertEquals(LiveState.QUEUED, py314.state)
        assertEquals(null, py314.url)
        val notes = run.jobs.last()
        assertEquals(LiveState.DONE, notes.state)
        assertEquals("https://zuul.opendev.org/t/openstack/build/0e7c99eefb3f4b3da603493861662f8d", notes.url)
    }

    @Test
    fun voteFailuresFailTheRunButNonVotingOnesDoNot() {
        fun run(voting: Boolean) = liveRuns(
            listOf(ZuulItem(jobs = listOf(ZuulJobStatus("py3", "check", result = "FAILURE", voting = voting)))), "z", "t",
        ).single()
        assertTrue(run(voting = true).failing)
        assertFalse(run(voting = false).failing)
    }

    @Test
    fun itemsThatAreNotLiveOrHaveNoJobsAreLeftOut() {
        val items = listOf(ZuulItem(live = false, jobs = listOf(ZuulJobStatus("a"))), ZuulItem(jobs = emptyList()))
        assertEquals(emptyList<LiveRun>(), liveRuns(items, "z", "t"))
    }

    @Test
    fun tenantComesFromZuulLinksElseTheProject() {
        val zuul = ChangeMessageInfo(message = "Build failed.\nhttps://zuul.opendev.org/t/starlingx/buildset/abc")
        assertEquals("starlingx", zuulTenant(listOf(zuul), "starlingx/metal"))
        assertEquals("openstack", zuulTenant(emptyList(), "openstack/nova"))
    }

    @Test
    fun clientAsksForTheChangeAndPatchSet() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody(gate))
        val items = ZuulClient(server.url("/").toString()).status("openstack", 1021494, 3)
        assertEquals(5, items.single().jobs.size)
        assertEquals("/api/tenant/openstack/status/change/1021494,3", server.takeRequest().requestUrl!!.encodedPath)
        server.shutdown()
    }
}
