package com.github.gplassard.managedexcludes.settings

import com.intellij.openapi.application.PathManager
import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.util.JDOMUtil
import org.jdom.Element
import java.nio.file.Files
import java.nio.file.Path

/** Reads the excluded folders recorded in the IntelliJ project state of the main git checkout. */
object MainCheckoutExclusions {

    private const val IDEA_DIR_NAME = ".idea"
    private const val MODULES_FILE_NAME = "modules.xml"
    private const val MODULE_FILE_EXTENSION = ".iml"
    private const val EXTERNAL_MODULE_FILE_EXTENSION = ".xml"
    private const val EXTERNAL_STORAGE_DIR_NAME = "external_build_system"
    private const val EXTERNAL_STORAGE_MODULES_DIR = "modules"
    private const val EXTERNAL_STORAGE_PROJECT_DIR = "project"
    private const val PROJECTS_DIR_NAME = "projects"
    private const val DEFAULT_MODULE_DIR = "modules"
    private const val FILE_URL_PREFIX = "file://"
    private const val PROJECT_DIR_MACRO = "\$PROJECT_DIR\$"
    private const val MODULE_DIR_MACRO = "\$MODULE_DIR\$"
    private const val NEW_MODULE_ROOT_MANAGER_COMPONENT = "NewModuleRootManager"
    private const val MODULE_ELEMENT = "module"
    private const val COMPONENT_ELEMENT = "component"
    private const val CONTENT_ELEMENT = "content"
    private const val EXCLUDE_FOLDER_ELEMENT = "excludeFolder"
    private const val FILEPATH_ATTRIBUTE = "filepath"
    private const val URL_ATTRIBUTE = "url"


    fun loadExcludedFolders(baseDir: Path): Set<String>? {
        return diagnose(baseDir).excludedFolders
    }

    fun diagnose(baseDir: Path): MainCheckoutExclusionsDiagnosis {
        return diagnose(baseDir, externalStorageSystemDirCandidates())
    }

    fun diagnose(baseDir: Path, systemDirCandidates: List<Path>): MainCheckoutExclusionsDiagnosis {
        return try {
            val mainCheckoutDir = MainCheckoutSettings.findMainCheckoutDir(baseDir)
                ?: return MainCheckoutExclusionsDiagnosis(null, systemDirCandidates, emptyList(), emptyList())

            val localModuleFiles = findLocalModuleFiles(mainCheckoutDir)
            val localExcludedFolders = if (localModuleFiles.isEmpty()) null
            else localModuleFiles.flatMap { parseExcludedFolders(it, moduleDir = it.parent, mainCheckoutDir) }.toSet()

            val projectDirs = findExternalStorageProjectDirs(mainCheckoutDir, systemDirCandidates)
            val externalExcludedFolders = readExternalStorageExcludedFolders(mainCheckoutDir, projectDirs)
            thisLogger().info(
                "Main checkout $mainCheckoutDir: scanned system dirs=${systemDirCandidates.map { it.toString() }}," +
                        " local module files=${localModuleFiles.map { it.fileName.toString() }}," +
                        " external storage dirs=${projectDirs.map { it.toString() }}," +
                        " local excluded folders=${localExcludedFolders.orEmpty()}," +
                        " external excluded folders=${externalExcludedFolders.orEmpty()}"
            )

            val excludedFolders = when {
                localExcludedFolders == null && externalExcludedFolders == null -> null
                else -> (localExcludedFolders.orEmpty() + externalExcludedFolders.orEmpty()).toSortedSet()
            }
            thisLogger().info("Main checkout $mainCheckoutDir excludes ${excludedFolders?.size ?: 0} folder(s): $excludedFolders")
            MainCheckoutExclusionsDiagnosis(excludedFolders, systemDirCandidates, localModuleFiles, projectDirs)
        } catch (e: Exception) {
            thisLogger().warn("Failed to read the IntelliJ project state of the main git checkout for $baseDir", e)
            MainCheckoutExclusionsDiagnosis(null, systemDirCandidates, emptyList(), emptyList())
        }
    }

    // Gradle-imported projects keep their module files in the IDE external storage instead of `.idea`:
    // `<system>/projects/<name>.<hash>/external_build_system`, where the hash is `Integer.toHexString` of the
    // project path hash code.
    private fun readExternalStorageExcludedFolders(mainCheckoutDir: Path, projectDirs: List<Path>): Set<String>? {
        if (projectDirs.isEmpty()) return null

        val excludedFolders = mutableSetOf<String>()
        var storageFound = false
        for (projectDir in projectDirs) {
            val modulesDir = projectDir.resolve(EXTERNAL_STORAGE_DIR_NAME).resolve(EXTERNAL_STORAGE_MODULES_DIR)
            if (!Files.isDirectory(modulesDir)) continue
            storageFound = true

            // the external module files are written as if they were the logical `.iml` files, so $MODULE_DIR$
            // resolves against the logical module file location listed in `project/modules.xml`
            val moduleDirs = loadExternalStorageModuleDirs(
                projectDir.resolve(EXTERNAL_STORAGE_DIR_NAME).resolve(EXTERNAL_STORAGE_PROJECT_DIR).resolve(MODULES_FILE_NAME),
                mainCheckoutDir,
            )
            val defaultModuleDir = mainCheckoutDir.resolve(IDEA_DIR_NAME).resolve(DEFAULT_MODULE_DIR)

            Files.list(modulesDir).use { stream ->
                stream.filter { it.fileName.toString().endsWith(EXTERNAL_MODULE_FILE_EXTENSION) }.forEach { moduleFile ->
                    val moduleDir = moduleDirs[moduleFile.fileName.toString().removeSuffix(EXTERNAL_MODULE_FILE_EXTENSION)] ?: defaultModuleDir
                    excludedFolders.addAll(parseExcludedFolders(moduleFile, moduleDir = moduleDir, mainCheckoutDir))
                }
            }
        }
        return if (storageFound) excludedFolders else null
    }

    private fun loadExternalStorageModuleDirs(modulesFile: Path, mainCheckoutDir: Path): Map<String, Path> {
        if (!Files.isRegularFile(modulesFile)) return emptyMap()
        return try {
            val rootElement = JDOMUtil.load(modulesFile)
            collectElements(rootElement, MODULE_ELEMENT)
                .mapNotNull { it.getAttributeValue(FILEPATH_ATTRIBUTE)?.takeIf { filepath -> filepath.isNotBlank() } }
                .associate { filepath ->
                    val moduleFile = expandMacros(filepath, mainCheckoutDir)
                    moduleFile.fileName.toString().removeSuffix(MODULE_FILE_EXTENSION) to moduleFile.parent
                }
        } catch (e: Exception) {
            thisLogger().warn("Failed to read the module locations of the external storage at $modulesFile", e)
            emptyMap()
        }
    }

    private fun findExternalStorageProjectDirs(mainCheckoutDir: Path, systemDirCandidates: List<Path>): List<Path> {
        val pathHash = Integer.toHexString(mainCheckoutDir.toString().hashCode())
        val result = mutableListOf<Path>()
        for (systemDir in systemDirCandidates) {
            val projectsDir = systemDir.resolve(PROJECTS_DIR_NAME)
            if (!Files.isDirectory(projectsDir)) continue
            try {
                Files.list(projectsDir).use { stream ->
                    stream.filter { Files.isDirectory(it) && it.fileName.toString().endsWith(".$pathHash") }
                        .forEach { result.add(it) }
                }
            } catch (e: Exception) {
                thisLogger().warn("Failed to look for the external storage of $mainCheckoutDir in $projectsDir", e)
            }
        }
        return result
    }

    // the external storage lives in the system dir of the IDE the main checkout was opened in
    private fun externalStorageSystemDirCandidates(): List<Path> {
        val candidates = mutableListOf(PathManager.getSystemDir())
        val userHome = System.getProperty("user.home")?.let { Path.of(it) } ?: return candidates
        val osName = System.getProperty("os.name")?.lowercase()
        val cacheRoot = when {
            osName == null -> null
            osName.startsWith("mac") || osName.contains("darwin") -> userHome.resolve("Library/Caches/JetBrains")
            osName.startsWith("windows") -> userHome.resolve("AppData/Local/JetBrains")
            else -> userHome.resolve(".cache/JetBrains")
        }
        if (Files.isDirectory(cacheRoot)) {
            try {
                Files.list(cacheRoot).use { stream ->
                    stream.filter { Files.isDirectory(it) }.forEach { candidates.add(it) }
                }
            } catch (e: Exception) {
                thisLogger().warn("Failed to list the JetBrains cache dirs at $cacheRoot", e)
            }
        }
        return candidates.distinct()
    }


    private fun findLocalModuleFiles(mainCheckoutDir: Path): List<Path> {
        val modulesXml = mainCheckoutDir.resolve(IDEA_DIR_NAME).resolve(MODULES_FILE_NAME)
        if (Files.isRegularFile(modulesXml)) {
            val rootElement = JDOMUtil.load(modulesXml)
            val filepaths = collectElements(rootElement, MODULE_ELEMENT)
                .mapNotNull { it.getAttributeValue(FILEPATH_ATTRIBUTE)?.takeIf { filepath -> filepath.isNotBlank() } }
                .map { filepath -> expandMacros(filepath, mainCheckoutDir) }
            if (filepaths.isNotEmpty()) return filepaths.filter { Files.isRegularFile(it) }
        }
        return findLocalModuleFilesFallback(mainCheckoutDir)
    }


    private fun findLocalModuleFilesFallback(mainCheckoutDir: Path): List<Path> {
        val candidates = listOf(mainCheckoutDir, mainCheckoutDir.resolve(IDEA_DIR_NAME))
        return candidates.flatMap { dir ->
            if (!Files.isDirectory(dir)) return@flatMap emptyList()
            Files.list(dir).use { stream ->
                stream.filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(MODULE_FILE_EXTENSION) }.toList()
            }
        }
    }


    private fun parseExcludedFolders(moduleFile: Path, moduleDir: Path, mainCheckoutDir: Path): Set<String> {
        if (!Files.isRegularFile(moduleFile)) return emptySet()
        val rootElement = JDOMUtil.load(moduleFile)
        return rootElement.getChildren(COMPONENT_ELEMENT)
            .filter { NEW_MODULE_ROOT_MANAGER_COMPONENT == it.getAttributeValue("name") }
            .flatMap { it.getChildren(CONTENT_ELEMENT) }
            .flatMap { it.getChildren(EXCLUDE_FOLDER_ELEMENT) }
            .mapNotNull { it.getAttributeValue(URL_ATTRIBUTE) }
            .mapNotNull { url -> resolveUrlToRelativePath(url, moduleDir, mainCheckoutDir) }
            .toSet()
    }


    private fun resolveUrlToRelativePath(url: String, moduleDir: Path, mainCheckoutDir: Path): String? {
        if (!url.startsWith(FILE_URL_PREFIX)) return null // skip jar:// and other protocols
        val rawPath = url.removePrefix(FILE_URL_PREFIX)
        val path = when {
            rawPath.startsWith(PROJECT_DIR_MACRO) ->
                mainCheckoutDir.resolve(rawPath.removePrefix(PROJECT_DIR_MACRO).removePrefix("/"))
            rawPath.startsWith(MODULE_DIR_MACRO) ->
                moduleDir.resolve(rawPath.removePrefix(MODULE_DIR_MACRO).removePrefix("/"))
            rawPath.startsWith("/") || (rawPath.length > 2 && rawPath[1] == ':') -> Path.of(rawPath) // absolute unix/windows path
            else -> return null
        }.normalize()
        if (!path.startsWith(mainCheckoutDir)) return null
        return mainCheckoutDir.relativize(path).toString().replace('\\', '/')
    }

    private fun expandMacros(filepath: String, mainCheckoutDir: Path): Path {
        val withoutFileUrl = filepath.removePrefix(FILE_URL_PREFIX)
        val expanded = withoutFileUrl
            .replace(PROJECT_DIR_MACRO, mainCheckoutDir.toString())
            .replace(MODULE_DIR_MACRO, mainCheckoutDir.toString())
        return Path.of(expanded).normalize()
    }

    private fun collectElements(element: Element, name: String): List<Element> {
        val result = mutableListOf<Element>()
        for (child in element.children) {
            if (name == child.name) result.add(child)
            result.addAll(collectElements(child, name))
        }
        return result
    }
}

class MainCheckoutExclusionsDiagnosis(
    /** Excluded folders relative to the main checkout root, or null when no IntelliJ project state was found. */
    val excludedFolders: Set<String>?,
    val scannedSystemDirs: List<Path>,
    val localModuleFiles: List<Path>,
    val externalStorageDirs: List<Path>,
)
