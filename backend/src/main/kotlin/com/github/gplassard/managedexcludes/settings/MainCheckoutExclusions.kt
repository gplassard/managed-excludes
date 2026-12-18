package com.github.gplassard.managedexcludes.settings

import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.util.JDOMUtil
import org.jdom.Element
import java.nio.file.Files
import java.nio.file.Path

/**
 * Reads the excluded folders recorded in the IntelliJ project state of the main git checkout when the current
 * project is opened from a linked worktree. The state is read from disk (`.idea/modules.xml` and the module
 * files it references): the main checkout does not use the managed-excludes plugin, does not need to be open,
 * and only its own IntelliJ project files tell which folders it excludes.
 */
object MainCheckoutExclusions {

    private const val IDEA_DIR_NAME = ".idea"
    private const val MODULES_FILE_NAME = "modules.xml"
    private const val MODULE_FILE_EXTENSION = ".iml"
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

    /**
     * Returns the excluded folders of the main git checkout as paths relative to the main checkout root, or
     * null when [baseDir] is not inside a linked worktree or the main checkout has no IntelliJ project state
     * to read.
     */
    fun loadExcludedFolders(baseDir: Path): Set<String>? {
        return try {
            val mainCheckoutDir = MainCheckoutSettings.findMainCheckoutDir(baseDir) ?: return null
            val moduleFiles = findModuleFiles(mainCheckoutDir)
            if (moduleFiles.isEmpty()) return null
            moduleFiles.asSequence()
                .flatMap { parseExcludedFolders(it, mainCheckoutDir).asSequence() }
                .toSortedSet()
                .also { thisLogger().info("Main checkout $mainCheckoutDir excludes ${it.size} folder(s): $it") }
        } catch (e: Exception) {
            thisLogger().warn("Failed to read the IntelliJ project state of the main git checkout for $baseDir", e)
            null
        }
    }

    /** Returns the module files of the main checkout IntelliJ project, from `modules.xml` or as a fallback from the `.iml` files on disk. */
    private fun findModuleFiles(mainCheckoutDir: Path): List<Path> {
        val modulesXml = mainCheckoutDir.resolve(IDEA_DIR_NAME).resolve(MODULES_FILE_NAME)
        if (Files.isRegularFile(modulesXml)) {
            val rootElement = JDOMUtil.load(modulesXml)
            val filepaths = collectElements(rootElement, MODULE_ELEMENT)
                .mapNotNull { it.getAttributeValue(FILEPATH_ATTRIBUTE)?.takeIf { filepath -> filepath.isNotBlank() } }
                .map { filepath -> expandMacros(filepath, mainCheckoutDir) }
            if (filepaths.isNotEmpty()) return filepaths.filter { Files.isRegularFile(it) }
        }
        return findModuleFilesFallback(mainCheckoutDir)
    }

    /** Projects may hold their module files outside `modules.xml`; look for `.iml` files next to the project and inside `.idea`. */
    private fun findModuleFilesFallback(mainCheckoutDir: Path): List<Path> {
        val candidates = listOf(mainCheckoutDir, mainCheckoutDir.resolve(IDEA_DIR_NAME))
        return candidates.flatMap { dir ->
            if (!Files.isDirectory(dir)) return@flatMap emptyList()
            Files.list(dir).use { stream ->
                stream.filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(MODULE_FILE_EXTENSION) }.toList()
            }
        }
    }

    /** Returns the excluded folders of one module file, as paths relative to the main checkout root. */
    private fun parseExcludedFolders(moduleFile: Path, mainCheckoutDir: Path): Set<String> {
        if (!Files.isRegularFile(moduleFile)) return emptySet()
        val rootElement = JDOMUtil.load(moduleFile)
        return rootElement.getChildren(COMPONENT_ELEMENT)
            .filter { NEW_MODULE_ROOT_MANAGER_COMPONENT == it.getAttributeValue("name") }
            .flatMap { it.getChildren(CONTENT_ELEMENT) }
            .flatMap { it.getChildren(EXCLUDE_FOLDER_ELEMENT) }
            .mapNotNull { it.getAttributeValue(URL_ATTRIBUTE) }
            .mapNotNull { url -> resolveUrlToRelativePath(url, moduleFile.parent, mainCheckoutDir) }
            .toSet()
    }

    /**
     * Resolves a `file://` url of a module file (possibly built on the `$MODULE_DIR$` or `$PROJECT_DIR$`
     * macros) to a path relative to the main checkout root; returns null for other protocols and for
     * folders located outside of the main checkout.
     */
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
