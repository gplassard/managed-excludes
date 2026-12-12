package com.github.gplassard.managedexcludes.settings

import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.util.JDOMUtil
import com.intellij.util.xmlb.XmlSerializer
import org.jdom.Element
import java.nio.file.Files
import java.nio.file.Path

/**
 * Reads the tracked-files settings of the main git checkout when the current project is opened from a linked
 * git worktree; a worktree holds no settings of its own, and the excluded paths stay contextual to each checkout.
 */
object MainCheckoutSettings {

    const val SETTINGS_FILE_NAME = "managed-excludes.xml"

    private const val GIT_DIR_NAME = ".git"
    private const val IDEA_DIR_NAME = ".idea"
    private const val WORKTREES_DIR_NAME = "worktrees"
    private const val COMPONENT_NAME = "PluginSettings"
    private const val GITDIR_PREFIX = "gitdir:"

    /**
     * Returns the settings file of the main git checkout, or null when [baseDir] is not part of a linked worktree
     * or has no main checkout to read from (bare repositories, `--separate-git-dir` setups).
     */
    fun findSettingsFile(baseDir: Path): Path? {
        return try {
            val gitLink = findWorktreeGitLink(baseDir) ?: return null
            findMainCheckoutSettingsFile(gitLink)
        } catch (e: Exception) {
            thisLogger().warn("Failed to locate the managed-excludes settings of the main git checkout for $baseDir", e)
            null
        }
    }

    /** Returns the settings of the main git checkout, or null when there is nothing to read. */
    fun loadState(baseDir: Path): PluginSettingsState? {
        val settingsFile = findSettingsFile(baseDir) ?: return null
        try {
            val rootElement = JDOMUtil.load(settingsFile)
            val component = findComponentElement(rootElement) ?: return null
            val state = XmlSerializer.deserialize(component, PluginSettingsState::class.java)
            thisLogger().info("Loaded managed-excludes settings of the main git checkout from $settingsFile")
            return state
        } catch (e: Exception) {
            thisLogger().warn("Failed to load managed-excludes settings of the main git checkout from $settingsFile", e)
            return null
        }
    }

    private fun findComponentElement(rootElement: Element): Element? {
        if (COMPONENT_NAME == rootElement.getAttributeValue("name")) return rootElement
        return rootElement.getChildren("component").firstOrNull { COMPONENT_NAME == it.getAttributeValue("name") }
    }

    /**
     * Returns the `.git` file of the enclosing linked worktree, or null when [baseDir] is inside a main
     * checkout (`.git` is a directory) or outside any git repository.
     */
    private fun findWorktreeGitLink(baseDir: Path): Path? {
        var dir: Path? = baseDir
        while (dir != null) {
            val gitDir = dir.resolve(GIT_DIR_NAME)
            if (Files.exists(gitDir)) return gitDir.takeIf { Files.isRegularFile(gitDir) }
            dir = dir.parent
        }
        return null
    }

    private fun findMainCheckoutSettingsFile(gitLink: Path): Path? {
        val gitDir = resolveGitDir(gitLink) ?: return null
        if (gitDir.parent?.fileName?.toString() != WORKTREES_DIR_NAME) return null
        val mainGitDir = gitDir.parent?.parent ?: return null
        // bare repositories and --separate-git-dir checkouts have no `.git` directory, hence no main checkout
        if (mainGitDir.fileName?.toString() != GIT_DIR_NAME) return null
        val mainCheckoutDir = mainGitDir.parent ?: return null
        return mainCheckoutDir.resolve(IDEA_DIR_NAME).resolve(SETTINGS_FILE_NAME).takeIf { Files.isRegularFile(it) }
    }

    private fun resolveGitDir(gitLink: Path): Path? {
        val content = gitLink.toFile().readText().trim()
        if (!content.startsWith(GITDIR_PREFIX)) return null
        val gitDirPath = content.removePrefix(GITDIR_PREFIX).trim()
        if (gitDirPath.isEmpty()) return null
        val worktreeRoot = gitLink.parent ?: return null
        val gitDir = if (Path.of(gitDirPath).isAbsolute) Path.of(gitDirPath) else worktreeRoot.resolve(gitDirPath)
        return gitDir.normalize()
    }
}
