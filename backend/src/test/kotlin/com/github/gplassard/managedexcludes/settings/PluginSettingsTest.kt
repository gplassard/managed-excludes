package com.github.gplassard.managedexcludes.settings

import com.intellij.openapi.components.service
import com.intellij.openapi.util.JDOMUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import org.assertj.core.api.Assertions.assertThat
import org.jdom.Document
import org.jdom.Element
import java.nio.file.Files
import java.nio.file.Path

class PluginSettingsTest : BasePlatformTestCase() {

    // Note: the light project (and its PluginSettings state) is reused across tests, so each test
    // uses unique file names to stay independent from state changes made by other tests.

    fun testTrackedBazelProjectRoundTrip() {
        val state = project.service<PluginSettings>().state
        val file = myFixture.addFileToProject("settings-tracked.bazelproject", "").virtualFile

        assertThat(state.isTrackedBazelProject(project, file)).isFalse()

        state.addTrackedBazelProject(project, file)
        assertThat(state.isTrackedBazelProject(project, file)).isTrue()
        assertThat(state.trackedBazelProjects).contains("settings-tracked.bazelproject")
        assertThat(state.resolveTrackedBazelProjects(project).map { it.path }).contains(file.path)

        state.removeTrackedBazelProject(project, file)
        assertThat(state.isTrackedBazelProject(project, file)).isFalse()
        assertThat(state.resolveTrackedBazelProjects(project).map { it.path }).doesNotContain(file.path)
    }

    fun testExcludedBazelWorkspaceRoundTrip() {
        val state = project.service<PluginSettings>().state
        val workspace = myFixture.addFileToProject("settings-excluded-workspace", "").virtualFile

        assertThat(state.isExcludedBazelWorkspace(project, workspace)).isFalse()

        state.addExcludedBazelWorkspace(project, workspace)
        assertThat(state.isExcludedBazelWorkspace(project, workspace)).isTrue()
        assertThat(state.excludedBazelWorkspaces).contains("settings-excluded-workspace")
        assertThat(state.resolveExcludedBazelWorkspaces(project).map { it.path }).contains(workspace.path)

        state.removeExcludedBazelWorkspace(project, workspace)
        assertThat(state.isExcludedBazelWorkspace(project, workspace)).isFalse()
        assertThat(state.resolveExcludedBazelWorkspaces(project).map { it.path }).doesNotContain(workspace.path)
    }

    fun testExcludedPathsRoundTrip() {
        val state = project.service<PluginSettings>().state
        myFixture.addFileToProject("excluded/placeholder", "")
        val dir = myFixture.findFileInTempDir("excluded")

        state.updateExcludedPaths(project, setOf(dir))

        assertThat(state.excludedPaths).containsExactly("excluded")
        assertThat(state.resolveExcludedPaths(project).map { it.path }).containsExactly(dir.path)
    }

    fun testWorktreeReadsConfigFromMainCheckout() {
        val mainCheckout = createMainCheckout(
            trackedBazelProjects = setOf("my-project.bazelproject"),
            excludedBazelWorkspaces = setOf("WORKSPACE"),
            excludedPaths = setOf("main-only-path"),
        )
        createWorktreeGitLink(mainCheckout)

        val settings = PluginSettings(project)
        settings.noStateLoaded()

        assertThat(settings.state.trackedBazelProjects).containsExactly("my-project.bazelproject")
        assertThat(settings.state.excludedBazelWorkspaces).containsExactly("WORKSPACE")
        assertThat(settings.state.excludedPaths).isEmpty()
    }

    fun testWorktreeOverridesLocalTrackedConfig() {
        val mainCheckout = createMainCheckout(trackedBazelProjects = setOf("main-project.bazelproject"), excludedBazelWorkspaces = emptySet())
        createWorktreeGitLink(mainCheckout)

        val localState = PluginSettingsState().apply { trackedBazelProjects = mutableSetOf("worktree-project.bazelproject") }
        val settings = PluginSettings(project)
        settings.loadState(localState)

        assertThat(settings.state.trackedBazelProjects).containsExactly("main-project.bazelproject")
    }

    fun testMainCheckoutDoesNotReadOtherConfig() {
        resetProjectGitDir()
        Files.createDirectories(projectBaseDir().resolve(".git"))

        val settings = PluginSettings(project)
        settings.noStateLoaded()

        assertThat(settings.state.trackedBazelProjects).isEmpty()
    }

    fun testGitLinkOutsideWorktreesDirDoesNotReadOtherConfig() {
        val mainCheckout = createMainCheckout(trackedBazelProjects = setOf("my-project.bazelproject"), excludedBazelWorkspaces = emptySet())
        writeGitLink(mainCheckout.resolve(".git/modules/sub").normalize())

        val settings = PluginSettings(project)
        settings.noStateLoaded()

        assertThat(settings.state.trackedBazelProjects).isEmpty()
    }

    fun testWorktreeWithRelativeGitDirAndNestedProjectDirReadsMainCheckout() {
        val mainCheckout = createMainCheckout(trackedBazelProjects = setOf("my-project.bazelproject"), excludedBazelWorkspaces = emptySet())
        val worktree = createTempDir("worktree")
        val worktreeGitDir = mainCheckout.resolve(".git").resolve("worktrees").resolve("worktree")
        Files.createDirectories(worktreeGitDir)
        worktree.resolve(".git").toFile().writeText("gitdir: ${worktree.relativize(worktreeGitDir)}")

        val projectDir = Files.createDirectories(worktree.resolve("apps/go-app"))
        assertThat(MainCheckoutSettings.findSettingsFile(projectDir))
            .isEqualTo(mainCheckout.resolve(".idea").resolve(MainCheckoutSettings.SETTINGS_FILE_NAME))
    }

    fun testWorktreeInheritanceDisabledForAllWorktreesRoundTrip() {
        val mainCheckout = createMainCheckout(trackedBazelProjects = setOf("my-project.bazelproject"), excludedBazelWorkspaces = emptySet())
        createWorktreeGitLink(mainCheckout)

        assertThat(MainCheckoutSettings.isWorktreeExclusionInheritanceDisabledForAllWorktrees(projectBaseDir())).isFalse()
        assertThat(MainCheckoutSettings.setWorktreeExclusionInheritanceDisabledForAllWorktrees(projectBaseDir(), true)).isTrue()
        assertThat(MainCheckoutSettings.isWorktreeExclusionInheritanceDisabledForAllWorktrees(projectBaseDir())).isTrue()

        // the plugin settings of the main checkout are left untouched
        assertThat(MainCheckoutSettings.loadState(projectBaseDir())!!.trackedBazelProjects).containsExactly("my-project.bazelproject")

        assertThat(MainCheckoutSettings.setWorktreeExclusionInheritanceDisabledForAllWorktrees(projectBaseDir(), false)).isTrue()
        assertThat(MainCheckoutSettings.isWorktreeExclusionInheritanceDisabledForAllWorktrees(projectBaseDir())).isFalse()
    }

    fun testDisableForAllWorktreesFailsWithoutMainCheckoutIdeaDirectory() {
        val mainCheckout = createTempDir("main-checkout")
        createWorktreeGitLink(mainCheckout)

        assertThat(MainCheckoutSettings.setWorktreeExclusionInheritanceDisabledForAllWorktrees(projectBaseDir(), true)).isFalse()
    }

    fun testWorktreeOfRepositoryWithoutDotGitDirHasNoMainCheckout() {
        val bareRepository = createTempDir("repo.git")
        val worktreeGitDir = bareRepository.resolve("worktrees").resolve("worktree")
        Files.createDirectories(worktreeGitDir)
        val worktree = createTempDir("worktree")
        worktree.resolve(".git").toFile().writeText("gitdir: $worktreeGitDir")

        assertThat(MainCheckoutSettings.findSettingsFile(worktree)).isNull()
    }

    override fun tearDown() {
        // the light project is reused across tests, do not leak the .git entry created by a test
        resetProjectGitDir()
        tempDirs.forEach { it.toFile().deleteRecursively() }
        tempDirs.clear()
        super.tearDown()
    }

    private val tempDirs = mutableListOf<Path>()

    private fun createTempDir(prefix: String): Path = Files.createTempDirectory(prefix).also { tempDirs.add(it) }

    private fun projectBaseDir(): Path = Path.of(project.basePath!!)

    private fun resetProjectGitDir() {
        projectBaseDir().resolve(".git").toFile().deleteRecursively()
    }

    private fun createMainCheckout(trackedBazelProjects: Set<String>, excludedBazelWorkspaces: Set<String>, excludedPaths: Set<String> = emptySet()): Path {
        val mainCheckout = createTempDir("main-checkout")
        val settingsDir = Files.createDirectories(mainCheckout.resolve(".idea"))
        val component = Element("component").setAttribute("name", PluginSettings.COMPONENT_NAME)
        fun addSetOption(name: String, values: Set<String>) {
            val set = Element("set")
            values.forEach { set.addContent(Element("option").setAttribute("value", it)) }
            component.addContent(Element("option").setAttribute("name", name).addContent(set))
        }
        addSetOption("trackedBazelProjects", trackedBazelProjects)
        addSetOption("excludedBazelWorkspaces", excludedBazelWorkspaces)
        addSetOption("excludedPaths", excludedPaths)
        val document = Document(Element("project").setAttribute("version", "4").addContent(component))
        JDOMUtil.writeDocument(document, settingsDir.resolve(MainCheckoutSettings.SETTINGS_FILE_NAME))
        return mainCheckout
    }

    private fun createWorktreeGitLink(mainCheckout: Path) {
        val worktreeGitDir = mainCheckout.resolve(".git").resolve("worktrees").resolve("worktree")
        Files.createDirectories(worktreeGitDir)
        writeGitLink(worktreeGitDir)
    }

    private fun writeGitLink(gitDir: Path) {
        // recreate the base dir if a previous test deleted it, and drop any leftover .git entry
        Files.createDirectories(projectBaseDir())
        resetProjectGitDir()
        projectBaseDir().resolve(".git").toFile().writeText("gitdir: $gitDir")
    }
}
