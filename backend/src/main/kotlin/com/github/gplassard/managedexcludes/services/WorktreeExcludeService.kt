package com.github.gplassard.managedexcludes.services

import com.github.gplassard.managedexcludes.Constants
import com.github.gplassard.managedexcludes.MyBundle
import com.github.gplassard.managedexcludes.helpers.PluginNotifications
import com.github.gplassard.managedexcludes.rpc.WorktreeExclusionsDebugDto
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.nio.file.Path

/** Inherits the excluded folders of the main git checkout when opened from a linked worktree. */
@Service(Service.Level.PROJECT)
class WorktreeExcludeService(private val project: Project) {

    @Volatile
    private var inheritanceActive: Boolean = false

    @Volatile
    private var inheritedExcludedPaths: Set<VirtualFile> = emptySet()

    private val firstRefreshDone = CompletableDeferred<Unit>()
    private val refreshMutex = Mutex()

    suspend fun getInfo(): WorktreeExclusionsInfoDto {
        if (!firstRefreshDone.isCompleted) refresh()
        return WorktreeExclusionsInfoDto(
            active = inheritanceActive && inheritedExcludedPaths.isNotEmpty(),
            inheritedExcludedPathsCount = inheritedExcludedPaths.size,
        )
    }

    fun getInheritedExcludedPaths(): Set<VirtualFile> = inheritedExcludedPaths

    suspend fun refresh() {
        refreshMutex.withLock {
            try {
                doRefresh()
            } finally {
                firstRefreshDone.complete(Unit)
            }
        }
    }

    suspend fun disableForWorktree() {
        project.service<PluginSettings>().state.worktreeExclusionInheritanceDisabled = true
        inheritanceActive = false
        inheritedExcludedPaths = emptySet()
        syncExclusions()
    }

    suspend fun disableForAllWorktrees() {
        val basePath = project.basePath
        if (basePath != null && !MainCheckoutSettings.setWorktreeExclusionInheritanceDisabledForAllWorktrees(Path.of(basePath), true)) {
            PluginNotifications.notifyError(project, MyBundle.message("worktree.inheritance.disableall.failed"))
        }
        inheritanceActive = false
        inheritedExcludedPaths = emptySet()
        syncExclusions()
    }

    /** Recomputes the whole inheritance decision chain for the "Debug managed excludes" intention. */
    suspend fun collectDebugInfo(): WorktreeExclusionsDebugDto {
        val baseDir = project.basePath?.let { Path.of(it) }
        val mainCheckoutDir = baseDir?.let { MainCheckoutSettings.findMainCheckoutDir(it) }
        val diagnosis = baseDir?.let { MainCheckoutExclusions.diagnose(it) }
        return WorktreeExclusionsDebugDto(
            isWorktree = mainCheckoutDir != null,
            mainCheckoutDir = mainCheckoutDir?.toString(),
            active = inheritanceActive,
            disabledForWorktree = project.service<PluginSettings>().state.worktreeExclusionInheritanceDisabled,
            disabledForAllWorktrees = baseDir?.let { MainCheckoutSettings.isWorktreeExclusionInheritanceDisabledForAllWorktrees(it) } ?: false,
            usesManagedExcludesFiles = usesManagedExcludesFiles(),
            hasMainCheckoutProjectState = diagnosis?.excludedFolders != null,
            scannedSystemDirs = diagnosis?.scannedSystemDirs.orEmpty().map { it.toString() }.toSet(),
            externalStorageDirs = diagnosis?.externalStorageDirs.orEmpty().map { it.toString() }.toSet(),
            localModuleFiles = diagnosis?.localModuleFiles.orEmpty().map { it.toString() }.toSet(),
            mainCheckoutExcludedFolders = diagnosis?.excludedFolders.orEmpty(),
            inheritedExcludedPaths = inheritedExcludedPaths.map { it.path }.toSet(),
        )
    }

    private suspend fun doRefresh() {
        val basePath = project.basePath ?: return
        if (MainCheckoutSettings.findMainCheckoutDir(Path.of(basePath)) == null) {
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
        thisLogger().info(
            "Worktree exclusion inheritance is ${if (inheritanceActive) "active" else "inactive"}" +
                    " with ${inheritedExcludedPaths.size} inherited excluded path(s)" +
                    " (disabledForWorktree=$disabledForWorktree, disabledForAllWorktrees=$disabledForAllWorktrees)"
        )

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

    private suspend fun resolveInheritedExcludedPaths(excludedFolders: Set<String>): Set<VirtualFile> {
        return readAction {
            excludedFolders
                .flatMap { path -> project.getBaseDirectories().map { it.resolveFromRootOrRelative(path) } }
                .filterNotNull()
                .filter { it.exists() }
                .toSet()
        }
    }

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
