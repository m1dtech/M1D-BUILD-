package com.webtoapp.util

import org.json.JSONObject
import java.io.File

object ZipProjectDiagnostics {
    enum class Severity { ERROR, WARNING, INFO }

    data class Issue(
        val severity: Severity,
        val file: String,
        val line: Int?,
        val title: String,
        val detail: String,
        val suggestion: String
    )

    data class Report(
        val projectTypes: List<String>,
        val filesScanned: Int,
        val issues: List<Issue>
    )

    fun analyze(root: File): Report {
        val files = root.walkTopDown()
            .filter { it.isFile && it.length() <= MAX_TEXT_FILE_BYTES && !it.isHidden }
            .filterNot { file -> file.toRelativeString(root).split(File.separatorChar).any { it in EXCLUDED_DIRS } }
            .toList()
        val relative = files.map { it.toRelativeString(root).replace(File.separatorChar, '/') }.toSet()
        val types = buildList {
            if (relative.any { it.endsWith("package.json") }) add("Node.js / JavaScript")
            if (relative.any { it.endsWith("pubspec.yaml") }) add("Flutter / Dart")
            if (relative.any { it.endsWith("build.gradle") || it.endsWith("build.gradle.kts") || it.endsWith("settings.gradle") || it.endsWith("settings.gradle.kts") }) add("Android / Gradle")
            if (relative.any { it.endsWith("requirements.txt") || it.endsWith("pyproject.toml") || it.endsWith("Pipfile") }) add("Python")
            if (relative.any { it.endsWith("composer.json") || it.endsWith("composer.lock") }) add("PHP")
            if (relative.any { it.endsWith("index.html") || it.endsWith("vite.config.js") || it.endsWith("vite.config.ts") }) add("Web")
        }
        val issues = mutableListOf<Issue>()
        files.forEach { file ->
            val path = file.toRelativeString(root).replace(File.separatorChar, '/')
            when (file.name) {
                "package.json", "composer.json" -> {
                    val text = file.readTextOrNull() ?: return@forEach
                    try {
                        JSONObject(text)
                    } catch (e: Exception) {
                        issues += Issue(Severity.ERROR, path, null, "Invalid JSON", "The file cannot be parsed as valid JSON.", "Check commas, quotes, braces and trailing commas, then validate the JSON again.")
                    }
                }
                "pubspec.yaml" -> {
                    val text = file.readTextOrNull() ?: return@forEach
                    if (text.lineSequence().none { it.trimStart().startsWith("name:") }) {
                        issues += Issue(Severity.ERROR, path, null, "Missing package name", "The Flutter manifest does not declare a package name.", "Add a valid top-level name field to pubspec.yaml.")
                    }
                    if (text.lineSequence().none { it.trimStart().startsWith("environment:") }) {
                        issues += Issue(Severity.WARNING, path, null, "Missing SDK constraints", "No Dart or Flutter environment constraint was detected.", "Declare compatible SDK constraints under environment.")
                    }
                }
                "gradlew", "gradlew.bat" -> if (file.name == "gradlew" && !file.canExecute()) {
                    issues += Issue(Severity.WARNING, path, null, "Gradle wrapper is not executable", "The Unix wrapper does not have its executable bit set in the extracted project.", "Run chmod +x gradlew before invoking the wrapper on Linux or macOS.")
                }
                "requirements.txt" -> {
                    file.readLines().forEachIndexed { index, raw ->
                        val value = raw.trim()
                        if (value.isNotEmpty() && !value.startsWith("#") && !value.startsWith("-") && VERSIONLESS_REQUIREMENT.matches(value)) {
                            issues += Issue(Severity.INFO, path, index + 1, "Unpinned Python dependency", "'$value' has no explicit version constraint.", "Pin a tested version when reproducible builds are required.")
                        }
                    }
                }
                "index.html" -> {
                    val text = file.readTextOrNull() ?: return@forEach
                    LOCAL_ASSET.findAll(text).forEach assetLoop@ { match ->
                        val raw = match.groupValues[1].trim()
                        if (raw.isEmpty() || raw.startsWith("#") || raw.startsWith("/") || raw.startsWith("//") || raw.startsWith("data:") || raw.startsWith("http:") || raw.startsWith("https:") || raw.startsWith("mailto:") || raw.startsWith("javascript:")) return@assetLoop
                        val target = File(file.parentFile, raw.substringBefore('?').substringBefore('#')).canonicalFile
                        if (!target.toPath().startsWith(root.canonicalFile.toPath())) return@assetLoop
                        if (!target.exists()) {
                            val line = text.substring(0, match.range.first).count { it == '\n' } + 1
                            issues += Issue(Severity.WARNING, path, line, "Missing local asset", "The referenced resource '$raw' was not found.", "Restore the referenced file or correct the src/href path.")
                        }
                    }
                }
            }
        }
        if (types.isEmpty()) {
            issues += Issue(Severity.INFO, "", null, "Project type not recognized", "No known project manifest or entry marker was detected.", "Check that the ZIP contains the project root and its manifest files.")
        }
        return Report(types, files.size, issues.distinctBy { listOf(it.severity, it.file, it.line, it.title, it.detail) })
    }

    private fun File.readTextOrNull(): String? = runCatching { readText(Charsets.UTF_8) }.getOrNull()

    private val LOCAL_ASSET = Regex("(?:src|href)\\s*=\\s*[\\\"']([^\\\"']+)[\\\"']", RegexOption.IGNORE_CASE)
    private val VERSIONLESS_REQUIREMENT = Regex("^[A-Za-z0-9_.-]+$")
    private val EXCLUDED_DIRS = setOf(".git", "node_modules", "build", ".gradle", ".dart_tool", "vendor", "__pycache__")
    private const val MAX_TEXT_FILE_BYTES = 2L * 1024 * 1024
}
