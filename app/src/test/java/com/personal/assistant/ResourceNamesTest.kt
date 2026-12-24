package com.personal.assistant

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** What the Android resource compiler refuses, caught without it: a name twice in one folder, or a missing string. */
class ResourceNamesTest {
    private val entry = Regex("<(string|string-array|plurals|color|style|dimen) name=\"([^\"]+)\"")

    private fun names(file: File) = entry.findAll(file.readText()).map { it.groupValues[1] to it.groupValues[2] }.toList()

    private val folders = File("src/main/res").listFiles().orEmpty().filter { it.name.startsWith("values") }

    /** Every file of one folder is merged into one set of names. */
    private fun all(folder: File) = folder.listFiles().orEmpty().flatMap(::names)

    @Test fun noNameIsDefinedTwice() {
        for (folder in folders) {
            val twice = all(folder).groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            assertEquals(folder.name, emptySet<Pair<String, String>>(), twice)
        }
    }

    @Test fun everyStringInTheCodeExistsInBothLanguages() {
        val used = File("src/main").walkTopDown().filter { it.extension == "kt" || it.extension == "xml" }
            .flatMap { Regex("(?<![\\w.])(?:R\\.string\\.|@string/)(\\w+)").findAll(it.readText()).map { m -> m.groupValues[1] } }
            .toSet()
        for (folder in listOf("values", "values-ar")) {
            val have = all(File("src/main/res/$folder")).filter { it.first == "string" }.map { it.second }.toSet()
            assertEquals(folder, emptySet<String>(), used - have)
        }
    }
}
