package com.github.gplassard.managedexcludes.settings

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import org.assertj.core.api.Assertions.assertThat
import java.nio.file.Files
import java.nio.file.Path

class MainCheckoutExclusionsTest : BasePlatformTestCase() {

    private val tempDirs = mutableListOf<Path>()

    fun testReadsExcludedFoldersFromModulesFileOfMainCheckout() {
        val mainCheckout = createMainCheckoutWithIjExclusions(setOf("bazel-out", "build-output"))
        linkProjectAsWorktree(mainCheckout)

        assertThat(MainCheckoutExclusions.loadExcludedFolders(projectBaseDir()))
            .containsExactlyInAnyOrder("bazel-out", "build-output")
    }

    fun testReadsExcludedFoldersWithoutModulesFile() {
        val mainCheckout = createMainCheckout()
        val ideaDir = mainCheckout.resolve(".idea")
        writeModuleFile(ideaDir.resolve("main.iml"), setOf("bazel-out"))
        writeModuleFile(ideaDir.resolve("other.iml"), setOf("build-output"))
        linkProjectAsWorktree(mainCheckout)

        assertThat(MainCheckoutExclusions.loadExcludedFolders(projectBaseDir()))
            .containsExactlyInAnyOrder("bazel-out", "build-output")
    }

    fun testSkipsFoldersOutsideMainCheckoutAndNonFileUrls() {
        val mainCheckout = createMainCheckoutWithIjExclusions(emptySet())
        val moduleFile = mainCheckout.resolve(".idea").resolve("main.iml")
        Files.writeString(
            moduleFile,
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <module type="WEB_MODULE" version="4">
              <component name="NewModuleRootManager">
                <content url="file://${'$'}MODULE_DIR${'$'}">
                  <excludeFolder url="file://${'$'}PROJECT_DIR${'$'}/inside-dir" />
                  <excludeFolder url="file:///tmp/outside-dir" />
                  <excludeFolder url="jar://${'$'}PROJECT_DIR${'$'}/archived-dir.zip!/" />
                </content>
              </component>
            </module>
            """.trimIndent(),
        )
        linkProjectAsWorktree(mainCheckout)

        // the rewritten module file only contains inside-dir; the outside and non-file urls are skipped
        assertThat(MainCheckoutExclusions.loadExcludedFolders(projectBaseDir()))
            .containsExactly("inside-dir")
    }

    fun testResolvesModuleDirMacroRelativeToModuleFile() {
        val mainCheckout = createMainCheckoutWithIjExclusions(emptySet())
        val moduleFile = mainCheckout.resolve(".idea").resolve("main.iml")
        Files.writeString(
            moduleFile,
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <module type="WEB_MODULE" version="4">
              <component name="NewModuleRootManager">
                <content url="file://${'$'}MODULE_DIR${'$'}">
                  <excludeFolder url="file://${'$'}MODULE_DIR${'$'}/../module-dir" />
                </content>
              </component>
            </module>
            """.trimIndent(),
        )
        linkProjectAsWorktree(mainCheckout)

        // $MODULE_DIR$ is the .idea directory holding the module file, so ../module-dir resolves inside the main checkout
        assertThat(MainCheckoutExclusions.loadExcludedFolders(projectBaseDir()))
            .containsExactly("module-dir")
    }

    fun testReturnsNullWhenMainCheckoutHasNoIdeaDirectory() {
        val mainCheckout = createMainCheckout()
        Files.createDirectories(mainCheckout.resolve(".git").resolve("worktrees").resolve("worktree"))
        linkProjectAsWorktree(mainCheckout)

        assertThat(MainCheckoutExclusions.loadExcludedFolders(projectBaseDir())).isNull()
    }

    fun testReturnsNullWhenNotAWorktree() {
        resetProjectGitDir()

        assertThat(MainCheckoutExclusions.loadExcludedFolders(projectBaseDir())).isNull()
    }

    override fun tearDown() {
        resetProjectGitDir()
        tempDirs.forEach { it.toFile().deleteRecursively() }
        tempDirs.clear()
        super.tearDown()
    }

    private fun createTempDir(prefix: String): Path = Files.createTempDirectory(prefix).also { tempDirs.add(it) }

    private fun projectBaseDir(): Path = Path.of(project.basePath!!)

    private fun resetProjectGitDir() {
        projectBaseDir().resolve(".git").toFile().deleteRecursively()
    }

    private fun createMainCheckout(): Path {
        val mainCheckout = createTempDir("main-checkout")
        Files.createDirectories(mainCheckout.resolve(".git").resolve("worktrees").resolve("worktree"))
        Files.createDirectories(mainCheckout.resolve(".idea"))
        return mainCheckout
    }

    private fun createMainCheckoutWithIjExclusions(excludedFolders: Set<String>): Path {
        val mainCheckout = createMainCheckout()
        val ideaDir = mainCheckout.resolve(".idea")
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

    private fun linkProjectAsWorktree(mainCheckout: Path) {
        // recreate the base dir if a previous test deleted it
        Files.createDirectories(projectBaseDir())
        resetProjectGitDir()
        val worktreeGitDir = mainCheckout.resolve(".git").resolve("worktrees").resolve("worktree")
        Files.createDirectories(worktreeGitDir)
        projectBaseDir().resolve(".git").toFile().writeText("gitdir: $worktreeGitDir")
    }
}
