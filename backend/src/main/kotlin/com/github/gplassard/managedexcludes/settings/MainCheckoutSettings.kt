package com.github.gplassard.managedexcludes.settings

import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.util.JDOMUtil
import com.intellij.util.xmlb.XmlSerializer
import org.jdom.Document
import org.jdom.Element
import java.nio.file.Files
import java.nio.file.Path

/**
 * Reads (and stores) settings of the main git checkout when the current project is opened from a linked
 * git worktree; a worktree holds no settings of its own, and the excluded paths stay contextual to each checkout.
 */
object MainCheckoutSettings {

    const val SETTINGS_FILE_NAME = "managed-excludes.xml"

    /** Stores the plugin settings that apply to every worktree of the repository, in the main checkout. */
    const val WORKTREES_SETTINGS_FILE_NAME = "managed-excludes-worktrees.xml"

    private const val GIT_DIR_NAME = ".git"
    private const val IDEA_DIR_NAME = ".idea"
    private const val WORKTREES_DIR_NAME = "worktrees"
    private const val COMPONENT_NAME = "PluginSettings"
    private const val WORKTREE_INHERITANCE_COMPONENT_NAME = "WorktreeExclusionInheritance"
    private const val DISABLED_OPTION_NAME = "disabled"
    private const val GITDIR_PREFIX = "gitdir:"

    /**
     * Returns the root directory of the main git checkout when [baseDir] is inside a linked worktree, or null
     * when it is inside a main checkout (`.git` is a directory), outside any git repository, or in a setup with
     * no main checkout (bare repositories, `--separate-git-dir`).
     */
    fun findMainCheckoutDir(baseDir: Path): Path? {
        return try {
            val gitLink = findWorktreeGitLink(baseDir) ?: return null
            resolveMainCheckoutDir(gitLink)
        } catch (e: Exception) {
            thisLogger().warn("Failed to locate the main git checkout of $baseDir", e)
            null
        }
    }

    /**
     * Returns the settings file of the main git checkout, or null when [baseDir] is not part of a linked worktree
     * or has no main checkout to read from (bare repositories, `--separate-git-dir` setups).
     */
    fun findSettingsFile(baseDir: Path): Path? {
        val mainCheckoutDir = findMainCheckoutDir(baseDir) ?: return null
        return mainCheckoutDir.resolve(IDEA_DIR_NAME).resolve(SETTINGS_FILE_NAME).takeIf { Files.isRegularFile(it) }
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

    /** Returns whether the exclusion inheritance from the main checkout is disabled for every worktree of the repository. */
    fun isWorktreeExclusionInheritanceDisabledForAllWorktrees(baseDir: Path): Boolean {
        return try {
            val worktreesSettingsFile = findWorktreesSettingsFile(baseDir) ?: return false
            val rootElement = JDOMUtil.load(worktreesSettingsFile)
            val component = findComponentElement(rootElement, WORKTREE_INHERITANCE_COMPONENT_NAME) ?: return false
            val option = component.getChildren("option").firstOrNull { DISABLED_OPTION_NAME == it.getAttributeValue("name") }
            "true" == option?.getAttributeValue("value")
        } catch (e: Exception) {
            thisLogger().warn("Failed to read the worktree settings of the main git checkout for $baseDir", e)
            false
        }
    }

    /**
     * Persists whether the exclusion inheritance from the main checkout is disabled for every worktree of the
     * repository, in the settings of the main git checkout. Returns false when there is no main checkout with
     * an `.idea` directory to store the flag (the flag will not survive a project reopen).
     */
    fun setWorktreeExclusionInheritanceDisabledForAllWorktrees(baseDir: Path, disabled: Boolean): Boolean {
        return try {
            val mainCheckoutDir = findMainCheckoutDir(baseDir) ?: return false
            val ideaDir = mainCheckoutDir.resolve(IDEA_DIR_NAME)
            if (!Files.isDirectory(ideaDir)) return false
            val worktreesSettingsFile = ideaDir.resolve(WORKTREES_SETTINGS_FILE_NAME)

            val rootElement = if (Files.isRegularFile(worktreesSettingsFile)) {
                JDOMUtil.load(worktreesSettingsFile)
            } else {
                Element("project").setAttribute("version", "4")
            }
            val document = rootElement.document ?: Document(rootElement)
            val newComponent = Element("component")
                .setAttribute("name", WORKTREE_INHERITANCE_COMPONENT_NAME)
                .addContent(
                    Element("option")
                        .setAttribute("name", DISABLED_OPTION_NAME)
                        .setAttribute("value", disabled.toString())
                )
            val oldComponent = findComponentElement(rootElement, WORKTREE_INHERITANCE_COMPONENT_NAME)
            if (oldComponent == null) {
                rootElement.addContent(newComponent)
            } else {
                val index = rootElement.indexOf(oldComponent)
                rootElement.removeContent(oldComponent)
                rootElement.addContent(index, newComponent)
            }
            JDOMUtil.writeDocument(document, worktreesSettingsFile)
            thisLogger().info("Updated worktree settings of the main git checkout at $worktreesSettingsFile")
            true
        } catch (e: Exception) {
            thisLogger().warn("Failed to update the worktree settings of the main git checkout for $baseDir", e)
            false
        }
    }

    private fun findWorktreesSettingsFile(baseDir: Path): Path? {
        val mainCheckoutDir = findMainCheckoutDir(baseDir) ?: return null
        return mainCheckoutDir.resolve(IDEA_DIR_NAME).resolve(WORKTREES_SETTINGS_FILE_NAME).takeIf { Files.isRegularFile(it) }
    }

    private fun findComponentElement(rootElement: Element, componentName: String = COMPONENT_NAME): Element? {
        if (componentName == rootElement.getAttributeValue("name")) return rootElement
        return rootElement.getChildren("component").firstOrNull { componentName == it.getAttributeValue("name") }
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

    private fun resolveMainCheckoutDir(gitLink: Path): Path? {
        val gitDir = resolveGitDir(gitLink) ?: return null
        if (gitDir.parent?.fileName?.toString() != WORKTREES_DIR_NAME) return null
        val mainGitDir = gitDir.parent?.parent ?: return null
        // bare repositories and --separate-git-dir checkouts have no `.git` directory, hence no main checkout
        if (mainGitDir.fileName?.toString() != GIT_DIR_NAME) return null
        return mainGitDir.parent ?: return null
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
