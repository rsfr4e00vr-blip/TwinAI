package com.twinai.app.core.tools

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipFile

class FileToolsSafetyTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun readsSmallTextFileInsideSandbox() = runBlocking {
        val root = temporary.newFolder("projects")
        File(root, "note.txt").writeText("TwinAI test")
        val result = ReadFileTool(Sandbox(root)).execute("""{"path":"note.txt"}""")
        assertTrue(result.success)
        assertTrue(result.output.orEmpty().contains("TwinAI test"))
    }

    @Test
    fun refusesFilesLargerThanOneMegabyteWithoutReadingThemFully() = runBlocking {
        val root = temporary.newFolder("large-project")
        File(root, "large.bin").writeBytes(ByteArray(1_000_001))
        val result = ReadFileTool(Sandbox(root)).execute("""{"path":"large.bin"}""")
        assertFalse(result.success)
        assertTrue(result.summary.contains("1 МБ"))
    }

    @Test
    fun refusesMoreThanOneThousandFilesInZip() = runBlocking {
        val root = temporary.newFolder("many-files")
        val project = File(root, "project").apply { mkdirs() }
        repeat(1001) { File(project, "f$it.txt").writeText("x") }
        val result = ZipProjectTool(Sandbox(root)).execute("""{"path":"project"}""")
        assertFalse(result.success)
        assertTrue(result.summary.contains("1000"))
    }

    @Test
    fun createsReadableZipForSmallProject() = runBlocking {
        val root = temporary.newFolder("zip-project")
        val project = File(root, "demo").apply { mkdirs() }
        File(project, "readme.txt").writeText("hello")
        val result = ZipProjectTool(Sandbox(root)).execute("""{"path":"demo"}""")
        assertTrue(result.success)
        val archive = File(root, "_exports/demo.zip")
        assertTrue(archive.isFile)
        ZipFile(archive).use { zip ->
            assertTrue(zip.getEntry("readme.txt") != null)
        }
    }

    @Test
    fun rejectsExportsFolderAsZipInput() = runBlocking {
        val root = temporary.newFolder("exports-project")
        File(root, "_exports").mkdirs()
        val result = ZipProjectTool(Sandbox(root)).execute("""{"path":"_exports"}""")
        assertFalse(result.success)
    }
}
