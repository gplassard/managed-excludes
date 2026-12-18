package com.github.gplassard.managedexcludes.services

import com.github.gplassard.managedexcludes.Constants
import com.github.gplassard.managedexcludes.MyBundle
import com.github.gplassard.managedexcludes.helpers.PluginNotifications
import com.github.gplassard.managedexcludes.rpc.WorktreeExclusionsInfoDto
import com.github.gplassard.managedexcludes.services.config.ConfigService
import com.github.gplassard.managedexcludes.settings.MainCheckoutExclusions
import com.github.gplassard.managedexcludes.settings.MainCheckoutSettings
import com.github.gplassard.managedexcludes.settings.PluginSettings
import com.intellij.openapi.application.readAction
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.module.ModuleManager
import com.intellij.openapi.project.BaseProjectDirectories.Companion.getBaseDirectories
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.resolveFromRootOrRelative
import com.intellij.psi.search.FilenameIndex
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.ui.EditorNotifications
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import java.nio.file.Path

/**
 * In a linked git worktree that has no `.managed-excludes` files of its own, inherits the excluded folders
 * recorded in the IntelliJ project state of the main checkout (`.idea/modules.xml` and its module files; the
 * main checkout does not use the managed-excludes plugin). The excluded folders of the main checkout are read
 * on project opening and manual refresh only; they are then cached and merged into the regular exclusion flows.
 */
@Service(Service.Level.PROJECT)
class WorktreeExcludeService(private val project: Project) {

    @Volatile
    private var inheritanceActive: Boolean = false

    @Volatile
    private var inheritedExcludedPaths: Set<VirtualFile> = emptySet()

    private val firstRefreshDone = CompletableDeferred<Unit>()

    /**
     * Waits until the exclusions of the main checkout have been checked at least once (project opening or
     * manual refresh), then returns the current state of the inheritance.
     */
    suspend fun getInfo(): WorktreeExclusionsInfoDto {
        firstRefreshDone.await()
        return WorktreeExclusionsInfoDto(
            active = inheritanceActive && inheritedExcludedPaths.isNotEmpty(),
            inheritedExcludedPathsCount = inheritedExcludedPaths.size,
        )
    }

    /** Returns the cached inherited excluded paths; empty when the inheritance is inactive. */
    fun getInheritedExcludedPaths(): Set<VirtualFile> = inheritedExcludedPaths

    /** Re-reads the excluded folders of the main git checkout and applies the resulting delta. */
    suspend fun refresh() {
        try {
            doRefresh()
        } finally {
            firstRefreshDone.complete(Unit)
        }
    }

    /** Disables the inheritance for this worktree only, and stops applying the inherited excluded paths. */
    suspend fun disableForWorktree() {
        project.service<PluginSettings>().state.worktreeExclusionInheritanceDisabled = true
        inheritanceActive = false
        inheritedExcludedPaths = emptySet()
        syncExclusions()
    }

    /**
     * Disables the inheritance for all the worktrees of the repository by persisting the flag in the settings
     * of the main checkout, and stops applying the inherited excluded paths here.
     */
    suspend fun disableForAllWorktrees() {
        val basePath = project.basePath
        if (basePath != null && !MainCheckoutSettings.setWorktreeExclusionInheritanceDisabledForAllWorktrees(Path.of(basePath), true)) {
            PluginNotifications.notifyError(project, MyBundle.message("worktree.inheritance.disableall.failed"))
        }
        inheritanceActive = false
        inheritedExcludedPaths = emptySet()
        syncExclusions()
    }

    private suspend fun doRefresh() {
        val basePath = project.basePath ?: return
        if (MainCheckoutSettings.findMainCheckoutDir(Path.of(basePath)) == null) { // not a linked git worktree
            inheritanceActive = false
            inheritedExcludedPaths = emptySet()
            return
        }

        val disabledForWorktree = project.service<PluginSettings>().state.worktreeExclusionInheritanceDisabled
        val disabledForAllWorktrees = MainCheckoutSettings.isWorktreeExclusionInheritanceDisabledForAllWorktrees(Path.of(basePath))

        inheritanceActive = false
        inheritedExcludedPaths = emptySet()

        if (!disabledForWorktree && !disabledForAllWorktrees && !usesManagedExcludesFiles()) {
            val mainCheckoutExcludedFolders = MainCheckoutExclusions.loadExcludedFolders(Path.of(basePath))
            if (mainCheckoutExcludedFolders != null) {
                inheritanceActive = true
                inheritedExcludedPaths = resolveInheritedExcludedPaths(mainCheckoutExcludedFolders)
            }
        }
        thisLogger().info("Worktree exclusion inheritance is ${if (inheritanceActive) "active" else "inactive"}" +
                " with ${inheritedExcludedPaths.size} inherited excluded path(s)")

        syncExclusions()
    }

    private suspend fun usesManagedExcludesFiles(): Boolean {
        val dumbService = DumbService.getInstance(project)
        dumbService.state.first { !it.isDumb }
        return readAction {
            FilenameIndex.getVirtualFilesByName(
                Constants.EXCLUDE_FILE_NAME,
                true,
                GlobalSearchScope.projectScope(project),
            ).isNotEmpty()
        }
    }

    /** Resolves the relative excluded folders of the main checkout against the base directories of this worktree. */
    private suspend fun resolveInheritedExcludedPaths(excludedFolders: Set<String>): Set<VirtualFile> {
        return readAction {
            excludedFolders
                .flatMap { path -> project.getBaseDirectories().map { it.resolveFromRootOrRelative(path) } }
                .filterNotNull()
                .filter { it.exists() }
                .toSet()
        }
    }

    /**
     * Applies the difference between the excluded paths derived from the configuration (which includes the
     * cached inherited paths) and the persisted state, the same way the config file listener does.
     */
    private suspend fun syncExclusions() {
        val settings = project.service<PluginSettings>()
        val configService = project.service<ConfigService>()
        val excludeService = project.service<ExcludeService>()

        val fromState = settings.state.resolveExcludedPaths(project)
        val fromConfig = configService.loadExcludeConfig(project)
        val toExclude = fromConfig.minus(fromState)
        val toCancelExclude = fromState.minus(fromConfig)
        if (toExclude.isEmpty() && toCancelExclude.isEmpty()) return

        val modules = ModuleManager.getInstance(project).modules
        for (module in modules) {
            if (toExclude.isNotEmpty()) excludeService.excludePaths(module, toExclude)
            if (toCancelExclude.isNotEmpty()) excludeService.cancelExcludePaths(module, toCancelExclude)
        }
        settings.state.updateExcludedPaths(project, fromConfig)

        EditorNotifications.getInstance(project).updateAllNotifications()
        PluginNotifications.info(
            MyBundle.message("notification.exclusions.update.title"),
            MyBundle.message("notification.exclusions.update.content", toExclude.size, toCancelExclude.size),
        )
    }
}
