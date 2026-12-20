package dev.phonethis.jobs

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

class WarmYtDlpTest {
    @Test fun missingInterpreterFallsBackWithoutDispatch() = runBlocking {
        var starts = 0
        val worker = WarmYtDlp { starts++; throw IOException("missing interpreter") }
        assertFalse(worker.warmUp())
        assertFalse(worker.execute(listOf("test")) { error("unexpected output") })
        assertEquals(1, starts)
        worker.close()
    }

    @Test(timeout = 15000) fun reusesWorkerRecoversFromErrorsAndKillsItOnPause() = runBlocking {
        assumeTrue(File("/usr/bin/python3").canExecute())
        val dir = Files.createTempDirectory("downloader-test").toFile()
        val pkg = File(dir, "yt_dlp").apply { mkdirs() }
        File(pkg, "extractor").mkdirs()
        File(pkg, "extractor/youtube.py").writeText("")
        File(pkg, "__init__.py").writeText("""
            from contextlib import nullcontext
            import time
            def YoutubeDL(opts): return nullcontext()
            def main(args):
                if args[0] == "fail":
                    print("ERROR: test failure")
                    raise SystemExit(1)
                print(args[0])
                if args[0] == "wait": time.sleep(30)
                raise SystemExit(0)
        """.trimIndent())
        val processes = mutableListOf<Process>()
        val worker = WarmYtDlp { marker ->
            val script = File("src/main/assets/downloader.py").readText()
            ProcessBuilder("/usr/bin/python3", "-su", "-c", script, dir.path, marker)
                .redirectErrorStream(true).start().also { processes += it }
        }
        try {
            assertTrue(worker.warmUp())
            val lines = mutableListOf<String>()
            val url = "https://example.com/a?one=1&two=2"
            assertTrue(worker.execute(listOf(url)) { lines += it })
            assertEquals(listOf(url), lines)
            val error = runCatching { worker.execute(listOf("fail")) {} }.exceptionOrNull()
            assertEquals("ERROR: test failure", error?.message)
            val started = CompletableDeferred<Unit>()
            val active = launch { worker.execute(listOf("wait")) { started.complete(Unit) } }
            withTimeout(5000) { started.await() }
            active.cancelAndJoin()
            assertFalse(processes.single().isAlive)
            assertTrue(worker.execute(listOf("resume")) { lines += it })
            assertEquals(listOf(url, "resume"), lines)
            assertEquals(2, processes.size)
        } finally {
            worker.close()
            dir.deleteRecursively()
        }
        assertFalse(processes.any { it.isAlive })
    }
}
