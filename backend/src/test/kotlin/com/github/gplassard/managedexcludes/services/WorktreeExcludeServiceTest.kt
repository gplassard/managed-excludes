package com.github.gplassard.managedexcludes.services

import com.github.gplassard.managedexcludes.settings.MainCheckoutSettings
import com.github.gplassard.managedexcludes.settings.PluginSettings
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.service
import com.intellij.openapi.roots.ModuleRootManager
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import org.assertj.core.api.Assertions.assertThat
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Callable
import kotlinx.coroutines.runBlocking

class WorktreeExcludeServiceTest : BasePlatformTestCase() {

    // Note: the light project (and its plugin state) is reused across tests, so each test uses unique
    // directory names and the state is reset in tearDown.

    private val tempDirs = mutableListOf<Path>()

    fun testRefreshInheritsExcludedFoldersFromMainCheckoutProject() {
        val mainCheckout = createMainCheckoutWithIjExclusions(setOf("inherited-dir"))
        linkProjectAsWorktree(mainCheckout)
        myFixture.addFileToProject("inherited-dir/placeholder", "")

        refresh()

        val info = runSuspending { service().getInfo() }
        assertThat(info.active).isTrue()
        assertThat(info.inheritedExcludedPathsCount).isEqualTo(1)
        assertThat(project.service<PluginSettings>().state.excludedPaths).contains("inherited-dir")
        assertThat(excludeFolderUrls()).anyMatch { it.endsWith("/inherited-dir") }
    }

    fun testRefreshReReadsMainCheckoutExclusions() {
        val mainCheckout = createMainCheckoutWithIjExclusions(setOf("first-refresh-dir"))
        linkProjectAsWorktree(mainCheckout)
        myFixture.addFileToProject("first-refresh-dir/placeholder", "")
        myFixture.addFileToProject("second-refresh-dir/placeholder", "")

        refresh()
        assertThat(project.service<PluginSettings>().state.excludedPaths).contains("first-refresh-dir")
        assertThat(excludeFolderUrls()).anyMatch { it.endsWith("/first-refresh-dir") }

        // the main checkout exclusions change; only a manual refresh (or a project reopen) re-checks them
        rewriteMainCheckoutExclusions(mainCheckout, setOf("second-refresh-dir"))
        refresh()

        assertThat(project.service<PluginSettings>().state.excludedPaths).containsOnly("second-refresh-dir")
        assertThat(excludeFolderUrls()).noneMatch { it.endsWith("/first-refresh-dir") }
        assertThat(excludeFolderUrls()).anyMatch { it.endsWith("/second-refresh-dir") }
    }

    fun testInheritanceInactiveWhenWorktreeHasManagedExcludesFile() {
        val mainCheckout = createMainCheckoutWithIjExclusions(setOf("own-config-dir"))
        linkProjectAsWorktree(mainCheckout)
        myFixture.addFileToProject(".managed-excludes", "# the worktree has its own exclusions\n")

        refresh()

        val info = runSuspending { service().getInfo() }
        assertThat(info.active).isFalse()
        assertThat(info.inheritedExcludedPathsCount).isEqualTo(0)
        assertThat(project.service<PluginSettings>().state.excludedPaths).doesNotContain("own-config-dir")
    }

    fun testInheritanceInactiveWhenDisabledForAllWorktrees() {
        val mainCheckout = createMainCheckoutWithIjExclusions(setOf("disabled-all-dir"))
        linkProjectAsWorktree(mainCheckout)
        myFixture.addFileToProject("disabled-all-dir/placeholder", "")
        assertThat(MainCheckoutSettings.setWorktreeExclusionInheritanceDisabledForAllWorktrees(projectBaseDir(), true)).isTrue()

        refresh()

        val info = runSuspending { service().getInfo() }
        assertThat(info.active).isFalse()
        assertThat(project.service<PluginSettings>().state.excludedPaths).doesNotContain("disabled-all-dir")
    }

    fun testDisableForWorktreeRemovesInheritedExclusions() {
        val mainCheckout = createMainCheckoutWithIjExclusions(setOf("worktree-disable-dir"))
        linkProjectAsWorktree(mainCheckout)
        myFixture.addFileToProject("worktree-disable-dir/placeholder", "")

        refresh()
        assertThat(project.service<PluginSettings>().state.excludedPaths).contains("worktree-disable-dir")

        runSuspending { service().disableForWorktree() }

        assertThat(project.service<PluginSettings>().state.worktreeExclusionInheritanceDisabled).isTrue()
        val info = runSuspending { service().getInfo() }
        assertThat(info.active).isFalse()
        assertThat(project.service<PluginSettings>().state.excludedPaths).doesNotContain("worktree-disable-dir")
        assertThat(excludeFolderUrls()).noneMatch { it.endsWith("/worktree-disable-dir") }
    }

    fun testDisableForAllWorktreesPersistsFlagAndRemovesInheritedExclusions() {
        val mainCheckout = createMainCheckoutWithIjExclusions(setOf("all-worktrees-disable-dir"))
        linkProjectAsWorktree(mainCheckout)
        myFixture.addFileToProject("all-worktrees-disable-dir/placeholder", "")

        refresh()
        assertThat(project.service<PluginSettings>().state.excludedPaths).contains("all-worktrees-disable-dir")

        runSuspending { service().disableForAllWorktrees() }

        assertThat(MainCheckoutSettings.isWorktreeExclusionInheritanceDisabledForAllWorktrees(projectBaseDir())).isTrue()
        val info = runSuspending { service().getInfo() }
        assertThat(info.active).isFalse()
        assertThat(project.service<PluginSettings>().state.excludedPaths).doesNotContain("all-worktrees-disable-dir")
        assertThat(excludeFolderUrls()).noneMatch { it.endsWith("/all-worktrees-disable-dir") }
    }

    fun testNonWorktreeProjectDoesNotInheritAnything() {
        resetProjectGitDir()
        myFixture.addFileToProject("plain-project-dir/placeholder", "")

        refresh()

        val info = runSuspending { service().getInfo() }
        assertThat(info.active).isFalse()
        assertThat(info.inheritedExcludedPathsCount).isEqualTo(0)
    }

    override fun tearDown() {
        runSuspending {
            val settings = project.service<PluginSettings>()
            val toCancel = settings.state.resolveExcludedPaths(project)
            if (toCancel.isNotEmpty()) {
                project.service<ExcludeService>().cancelExcludePaths(myFixture.module, toCancel)
            }
            settings.state.updateExcludedPaths(project, emptySet())
            settings.state.worktreeExclusionInheritanceDisabled = false
        }
        resetProjectGitDir()
        tempDirs.forEach { it.toFile().deleteRecursively() }
        tempDirs.clear()
        super.tearDown()
    }

    private fun service() = project.service<WorktreeExcludeService>()

    private fun refresh() {
        runSuspending { service().refresh() }
    }

    private fun <T> runSuspending(block: suspend () -> T): T {
        val future = ApplicationManager.getApplication().executeOnPooledThread(Callable { runBlocking { block() } })
        // waits while dispatching IDE events, so that the EDT coroutine steps of the service can complete
        return PlatformTestUtil.waitForFuture(future, 60_000)
    }

    private fun excludeFolderUrls(): List<String> =
        ModuleRootManager.getInstance(myFixture.module).contentEntries.flatMap { it.excludeFolderUrls.toList() }

    private fun createTempDir(prefix: String): Path = Files.createTempDirectory(prefix).also { tempDirs.add(it) }

    private fun projectBaseDir(): Path = Path.of(project.basePath!!)

    private fun resetProjectGitDir() {
        projectBaseDir().resolve(".git").toFile().deleteRecursively()
    }

    private fun linkProjectAsWorktree(mainCheckout: Path) {
        // recreate the base dir if a previous test deleted it
        Files.createDirectories(projectBaseDir())
        resetProjectGitDir()
        val worktreeGitDir = mainCheckout.resolve(".git").resolve("worktrees").resolve("worktree")
        Files.createDirectories(worktreeGitDir)
        projectBaseDir().resolve(".git").toFile().writeText("gitdir: $worktreeGitDir")
    }

    private fun createMainCheckoutWithIjExclusions(excludedFolders: Set<String>): Path {
        val mainCheckout = createTempDir("main-checkout")
        val ideaDir = Files.createDirectories(mainCheckout.resolve(".idea"))
        Files.createDirectories(mainCheckout.resolve(".git").resolve("worktrees").resolve("worktree"))
        writeModuleFile(ideaDir.resolve("main.iml"), excludedFolders)
        Files.writeString(
            ideaDir.resolve("modules.xml"),
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <project version="4">
              <component name="ProjectModuleManager">
                <modules>
                  <module fileurl="file://${'$'}PROJECT_DIR${'$'}/.idea/main.iml" filepath="${'$'}PROJECT_DIR${'$'}/.idea/main.iml" />
                </modules>
              </component>
            </project>
            """.trimIndent(),
        )
        return mainCheckout
    }

    private fun rewriteMainCheckoutExclusions(mainCheckout: Path, excludedFolders: Set<String>) {
        writeModuleFile(mainCheckout.resolve(".idea").resolve("main.iml"), excludedFolders)
    }

    private fun writeModuleFile(moduleFile: Path, excludedFolders: Set<String>) {
        val projectDirMacro = "file://" + '$' + "PROJECT_DIR" + '$'
        val moduleDirMacro = "file://" + '$' + "MODULE_DIR" + '$'
        val content = buildString {
            appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
            appendLine("""<module type="WEB_MODULE" version="4">""")
            appendLine("""  <component name="NewModuleRootManager">""")
            appendLine("""    <content url="$moduleDirMacro">""")
            for (folder in excludedFolders) {
                appendLine("""      <excludeFolder url="$projectDirMacro/$folder" />""")
            }
            appendLine("""    </content>""")
            appendLine("""  </component>""")
            appendLine("""</module>""")
        }
        Files.writeString(moduleFile, content)
    }
}
